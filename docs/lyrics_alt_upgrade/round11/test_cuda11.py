"""CPU-only fixtures. No network, device, weights or user data required."""
from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory
from types import SimpleNamespace
import sys
import unittest
from unittest.mock import Mock, patch

import numpy as np
import torch

import cuda11 as cu
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "round3"))
import engine


class FakeProcessor:
    tokenizer = SimpleNamespace(decode=lambda ids, skip_special_tokens: "language Chinese<asr_text>" + "啊" * len(ids))

    def apply_transcription_request(self, *, audio):
        return dict(input_ids=torch.tensor([[1] * 15 + [2] * 13]), attention_mask=torch.ones(1, 28),
                    input_features=torch.zeros(1, 128, 100), input_features_mask=torch.ones(1, 100))


class FakeModel:
    device = "cpu"
    config = SimpleNamespace(audio_token_id=2)

    def __init__(self, tokens):
        self.tokens = iter(tokens)
        self.calls = []

    def __call__(self, **kwargs):
        self.calls.append(kwargs)
        logits = torch.zeros(1, 1, 16)
        index = next(self.tokens)
        if isinstance(index, Exception):
            raise index
        logits[0, 0, index] = 1.
        return SimpleNamespace(logits=logits, past_key_values=len(self.calls))


class CudaTests(unittest.TestCase):
    def test_integrity(self):
        with TemporaryDirectory() as directory:
            p = Path(directory)
            with patch.object(cu, "FILES", {k: (len(k), sha256(k.encode()).hexdigest()) for k in cu.FILES}):
                with self.assertRaises(ValueError):
                    cu.fingerprint(p, "bf16")
                for k in cu.FILES:
                    (p / k).write_bytes(k.encode())
                self.assertEqual(3, len({cu.fingerprint(p, t) for t in ("nf4", "bf16", "fp16")}))
                with self.assertRaises(ValueError):
                    cu.fingerprint(p, "mlx4")
                for k in cu.FILES:
                    (p / k).write_bytes(b"x" * len(k))
                    with self.assertRaises(ValueError):
                        cu.fingerprint(p, "nf4")
                    (p / k).write_bytes(k.encode())
                (p / "adapter_config.json").touch()
                with self.assertRaises(ValueError):
                    cu.fingerprint(p, "nf4")

    def setUp(self):
        self.x = np.ones(16000, dtype=np.float32)
        self.enterContext(patch.object(cu, "EOS", (10, 11)))

    def adapter(self, tokens):
        return cu.Adapter(FakeModel(tokens), FakeProcessor(), torch.float32, "fixture")

    def test_both_eos_and_prompt_ownership(self):
        for eos in cu.EOS:
            a = self.adapter([3, 4, eos, 9])
            self.assertEqual(engine.decode(a, self.x, 128), ("啊啊", "Chinese", "ok", 2, 0))
            calls = a.model.calls
            self.assertEqual(len(calls), 3)
            self.assertIn("input_features", calls[0])
            self.assertNotIn("input_features", calls[1])
            self.assertEqual(calls[1]["past_key_values"], 1)
            self.assertEqual(calls[2]["input_ids"].item(), 4)

    def test_cycle_stops_work(self):
        a = self.adapter([3, 4] * 80)
        self.assertEqual(engine.decode(a, self.x, 128)[2:], ("cycle", 64, 2))
        self.assertEqual(len(a.model.calls), 64)

    def test_budget_is_not_eos(self):
        self.assertEqual(engine.decode(self.adapter([3, 4]), self.x, 2)[2:], ("budget", 2, 0))
        with self.assertRaisesRegex(RuntimeError, "budget"):
            list(self.adapter([3]).stream_generate(self.x, max_tokens=1))

    def test_close_no_extra_work(self):
        a = self.adapter([3, 4, 5])
        stream = a.stream_generate(self.x, max_tokens=3)
        self.assertEqual(next(stream), (3, None))
        self.assertFalse(torch.is_inference_mode_enabled())
        stream.close()
        self.assertEqual(len(a.model.calls), 1)

    def test_error_propagation_and_no_retry(self):
        a = self.adapter([torch.cuda.OutOfMemoryError("fixture"), 3])
        with self.assertRaises(torch.cuda.OutOfMemoryError):
            engine.decode(a, self.x, 128)
        self.assertEqual(len(a.model.calls), 1)

    def test_bad_audio_and_truncation(self):
        for x in [[], [np.nan], np.zeros((1, 2))]:
            with self.assertRaises(ValueError):
                engine.decode(self.adapter([]), x, 128)
        with self.assertRaisesRegex(RuntimeError, "truncation"):
            engine.decode(self.adapter([]), np.tile(self.x, 31), 128)

    def test_preserve_repetition(self):
        self.assertEqual(cu.Adapter.extract_language("language Chinese<asr_text>" + "唱" * 22),
                         ("Chinese", "唱" * 22))

    def test_cuda_load_options_and_allocator(self):
        import os
        processor, loader, options = Mock(), Mock(), Mock()
        hf = SimpleNamespace(Qwen3ASRProcessor=SimpleNamespace(from_pretrained=processor),
                             Qwen3ASRForConditionalGeneration=SimpleNamespace(from_pretrained=loader),
                             BitsAndBytesConfig=options)

        class Linear4bit:
            pass

        cuda = Mock()
        cuda.get_device_properties.return_value.total_memory = 8 * 2**30
        model = Mock()
        model.parameters.return_value = [SimpleNamespace(device=torch.device("cuda:0"))]
        model.named_modules.return_value = [(f"model.language_model.{i}", Linear4bit()) for i in range(196)]
        bnb = SimpleNamespace(nn=SimpleNamespace(Linear4bit=Linear4bit))
        with (patch.dict(os.environ), patch.object(cu, "fingerprint"),
              patch.object(torch, "cuda", cuda), patch.object(torch.version, "cuda", "fixture"),
              patch.dict(sys.modules, bitsandbytes=bnb, transformers=hf)):
            loader.return_value.eval.return_value = model
            for precision in ("bf16", "fp16", "nf4"):
                cu.load(Path.cwd(), precision)
                cuda.set_per_process_memory_fraction.assert_called_with(6.5 / 8, device=0)
                self.assertTrue(processor.call_args.kwargs["local_files_only"])
                kw = loader.call_args.kwargs
                self.assertTrue(kw["local_files_only"] and kw["use_safetensors"])
                self.assertEqual(kw["device_map"], {"": 0})
                self.assertEqual("quantization_config" in kw, precision == "nf4")
            self.assertEqual(options.call_args.kwargs["bnb_4bit_quant_type"], "nf4")
            cuda.is_available.return_value = False
            with self.assertRaisesRegex(RuntimeError, "CUDA unavailable"):
                cu.load(Path.cwd(), "fp16")

    def test_real_transformers_tiny_cpu(self):
        # Random tiny network, real mel frontend, causal decoder and KV cache.
        from transformers import Qwen3ASRConfig, Qwen3ASRForConditionalGeneration, Qwen3ASRFeatureExtractor
        config = Qwen3ASRConfig(
            audio_token_id=2, eos_token_id=[62, 63], pad_token_id=62,
            audio_config=dict(d_model=16, encoder_layers=1, encoder_attention_heads=2,
                              encoder_ffn_dim=32, downsample_hidden_size=4, output_dim=16),
            text_config=dict(vocab_size=64, hidden_size=16, intermediate_size=32, num_hidden_layers=1,
                             num_attention_heads=2, num_key_value_heads=1, head_dim=8,
                             max_position_embeddings=512, tie_word_embeddings=True))
        with torch.random.fork_rng(devices=[]):
            torch.manual_seed(123)
            model = Qwen3ASRForConditionalGeneration(config).eval()
        inputs = FakeProcessor().apply_transcription_request(audio=self.x)
        f = Qwen3ASRFeatureExtractor(feature_size=128)([self.x], padding=True, sampling_rate=16000,
                                                      return_attention_mask=True)
        inputs.update(input_features=f.input_features, input_features_mask=f.attention_mask)
        p = FakeProcessor()
        p.apply_transcription_request = lambda *, audio: inputs
        with patch.object(cu, "EOS", (62, 63)):
            a = cu.Adapter(model, p, torch.float32, "fixture")
            expected = model.generate(**inputs, max_new_tokens=3, do_sample=False,
                                      eos_token_id=list(cu.EOS), pad_token_id=62)[0, 28:].tolist()
            stream = a.stream_generate(self.x, max_tokens=4)
            try:
                self.assertEqual([next(stream)[0] for _ in range(3)], expected)
            finally:
                stream.close()


if __name__ == "__main__":
    unittest.main()
