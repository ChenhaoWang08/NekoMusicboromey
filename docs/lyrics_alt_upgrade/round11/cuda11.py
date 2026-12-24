"""Round 11 offline adapter for native Transformers Qwen3-ASR. No background decoding."""
from hashlib import sha256
from importlib import metadata
import os
from pathlib import Path

import numpy as np

REVISION = "bcd2b5b7f32b480ab5790554cfa8347f246a14f3"
# Qwen/Qwen3-ASR-1.7B-hf, byte counts and SHA-256 at REVISION. Check small files first.
FILES = {
    "config.json": (2399, "117ac8e63e2af7cae3665e5a632d6eb03f5f384915519ceb6403c15ec6533f63"),
    "generation_config.json": (165, "9939fc9388b79bd70757f938b87381e817173d6a6158f5af6506c0b73e775c3c"),
    "processor_config.json": (487, "bc0b230081b44e629dd5b9045b78495615c1831b4b9f4cffe97bd37e82a6156a"),
    "chat_template.jinja": (1434, "f50e6b694fbf4a683206e37869990d68333fe95d285730f084c838a34b0d98c2"),
    "tokenizer_config.json": (998, "945e980986de2ca7768f3326bfdbb4fbea3406f972b8ae0be233089f2b253c11"),
    "tokenizer.json": (11429653, "fe1fad59be22a41ee293363fcf95fdedbc7c93f3b49270b1d2e18bd1399a7a05"),
    "model.safetensors": (4076193080, "2db53c7d81bd9b8cbc6a074e89be2c968a0d373fb4ee68bb1b1e14f7042dfee1"),
}
LIMIT = 13 * 2**29   # 6.5 GiB
EOS = (151643, 151645)


def fingerprint(model_dir: Path, precision: str) -> str:
    if precision not in ("nf4", "bf16", "fp16"):
        raise ValueError("unsupported CUDA precision")
    root = Path(model_dir)
    if not root.is_dir():
        raise ValueError("local Qwen3-ASR-1.7B-hf directory required")
    extra = {p.name for p in root.iterdir()} - FILES.keys() - {"README.md", ".gitattributes", ".cache"}
    if extra:
        raise ValueError("unexpected files alongside pinned HF model")
    h = sha256(f"cuda11-v1/{REVISION}/{precision}".encode())
    for name, (size, expected) in FILES.items():
        path = root / name
        if not path.is_file() or path.stat().st_size != size:
            raise ValueError(f"missing or incomplete HF file: {name}")
        digest = sha256()
        with path.open("rb") as stream:
            while block := stream.read(4 * 1024 * 1024):
                digest.update(block)
        if digest.hexdigest() != expected:
            raise ValueError(f"HF content mismatch: {name}")
        h.update(name.encode() + digest.digest())
    for package in ("torch", "transformers", "tokenizers", "accelerate", "numpy", "safetensors",
                    *(("bitsandbytes",) if precision == "nf4" else ())):
        try:
            version = metadata.version(package)
        except metadata.PackageNotFoundError:
            version = "absent"
        h.update(f"/{package}={version}".encode())
    return h.hexdigest()


class Adapter:
    sample_rate = 16000

    def __init__(self, model, processor, dtype, precision):
        self.model, self.processor = model, processor
        self.dtype, self.precision = dtype, precision
        self._tokenizer = processor.tokenizer

    @staticmethod
    def extract_language(raw):
        # Match the existing MLX header parser. No repetition cleanup or inferred timestamps.
        prefix, marker, body = raw.partition("<asr_text>")
        if marker and prefix.startswith("language "):
            return prefix[9:].strip(), body
        return "English", raw

    def metrics(self):
        import torch
        torch.cuda.synchronize(0)
        return dict(cuda_device=torch.cuda.get_device_name(0),
                    cuda_peak_reserved_bytes=torch.cuda.max_memory_reserved(0),
                    cuda_peak_allocated_bytes=torch.cuda.max_memory_allocated(0),
                    cuda_allocator_limit_bytes=LIMIT, cuda_runtime=torch.version.cuda)

    def stream_generate(self, audio: np.ndarray, *, max_tokens: int, language=None, verbose=False):
        import torch
        if language is not None or verbose or type(max_tokens) is not int or not 1 <= max_tokens <= 2048:
            raise ValueError("expected automatic language and 1..2048 tokens")
        x = np.asarray(audio, dtype=np.float32)
        if x.ndim != 1 or not 0 < x.size <= 420 * self.sample_rate or not np.isfinite(x).all():
            raise ValueError("expected finite mono 16 kHz, up to 420 seconds")
        # Decorating the generator scopes inference_mode to each next()/close(), including retries.
        yield from torch.inference_mode()(self._greedy)(np.ascontiguousarray(x), max_tokens)

    def _greedy(self, x, limit):
        import torch
        features = self.processor.apply_transcription_request(audio=x)
        frames = max(8000, len(x)) // 160
        slots = (frames // 100) * 13 + (frames % 100 + 7) // 8
        ids = features["input_ids"]
        if (ids.shape != (1, slots + 15) or int((ids == self.model.config.audio_token_id).sum()) != slots
                or int(features["input_features_mask"].sum()) != frames
                or not features["attention_mask"].all()):
            raise RuntimeError("unexpected audio truncation, padding or prompt")
        # Single unpadded text sequence. The cache provides position offsets for all later steps.
        inputs = dict(input_ids=ids.to(self.model.device),
                      input_features=features["input_features"].to(self.model.device, self.dtype),
                      input_features_mask=features["input_features_mask"].to(self.model.device))
        del features
        for _ in range(limit):
            output = self.model(**inputs, use_cache=True, logits_to_keep=1, return_dict=True)
            values, indices = torch.max(output.logits[:, -1, :], dim=-1, keepdim=True)
            # One host synchronization. Reject non-finite scores before exposing a token.
            token = int(indices.masked_fill(~values.isfinite(), -1).item())
            if token < 0 or output.past_key_values is None:
                raise RuntimeError("invalid CUDA logits or missing KV cache")
            if token in EOS:
                return
            inputs = dict(input_ids=indices, past_key_values=output.past_key_values)
            del output
            yield token, None
        # The caller rejects the final token at its budget. Never turn exhaustion into EOS.
        raise RuntimeError("CUDA token budget exhausted without EOS")


def load(model_dir, precision):
    os.environ.update(HF_HUB_OFFLINE="1", HF_HUB_DISABLE_TELEMETRY="1", TOKENIZERS_PARALLELISM="false")
    root = Path(model_dir).resolve()
    fingerprint(root, precision)
    import torch
    if not torch.cuda.is_available() or not torch.version.cuda:
        raise RuntimeError("CUDA unavailable")
    torch.cuda.set_device(0)
    total = torch.cuda.get_device_properties(0).total_memory
    torch.cuda.set_per_process_memory_fraction(min(1., LIMIT / total), device=0)
    torch.cuda.reset_peak_memory_stats(0)
    if precision != "fp16" and not torch.cuda.is_bf16_supported(including_emulation=False):
        raise RuntimeError("native CUDA BF16 required for this precision")
    from transformers import Qwen3ASRForConditionalGeneration, Qwen3ASRProcessor
    dtype = torch.float16 if precision == "fp16" else torch.bfloat16
    options = {}
    if precision == "nf4":
        import bitsandbytes as bnb
        from transformers import BitsAndBytesConfig
        options["quantization_config"] = BitsAndBytesConfig(
            load_in_4bit=True, bnb_4bit_quant_type="nf4", bnb_4bit_compute_dtype=dtype,
            bnb_4bit_use_double_quant=True,
            llm_int8_skip_modules=["model.audio_tower", "model.multi_modal_projector", "lm_head"])
    processor = Qwen3ASRProcessor.from_pretrained(str(root), local_files_only=True)
    model = Qwen3ASRForConditionalGeneration.from_pretrained(
        str(root), local_files_only=True, use_safetensors=True, dtype=dtype,
        device_map={"": 0}, attn_implementation="sdpa", **options).eval()
    if any(p.device != torch.device("cuda:0") for p in model.parameters()):
        raise RuntimeError("CUDA offload prohibited")
    if precision == "nf4":
        names = [k for k, m in model.named_modules() if isinstance(m, bnb.nn.Linear4bit)]
        if len(names) != 28 * 7 or not all(k.startswith("model.language_model.") for k in names):
            raise RuntimeError("unexpected NF4 layout")
    torch.cuda.synchronize(0)
    return Adapter(model, processor, dtype, precision)
