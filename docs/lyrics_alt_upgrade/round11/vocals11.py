"""短窗离线人声分离。调用方负责整首歌累计预扣、超时和进程内存限制。"""
import hashlib
import io
import os
from pathlib import Path
import random
from time import perf_counter

import numpy as np

SR = 16000
GRID = 160               # 10 毫秒，等于 44.1 kHz 下的 441 个样点
MARGIN = SR
MIN_LEVEL = 1e-4
MAX_GAIN = 8.0
MAX_PEAK = 4.0           # 仅给浮点识别器，不直接播放
SEED = 20261224
CHECKPOINT = "955717e8-8726e21a.th"
SHA256 = "8726e21a993978c7ba086d3872e7608d7d5bfca646ca4aca459ffda844faa8b4"
WEIGHT_SIZE = 84141911


def _integer(value):
    return isinstance(value, (int, np.integer)) and not isinstance(value, bool)


def plan(n: int, start: int, end: int, budget: int) -> dict:
    """在 16 kHz 网格上预扣 [start, end) 连同两侧上下文的分离输入。"""
    refused = dict(charged=0, status="skipped", reason="invalid_bounds")
    if not all(_integer(i) for i in (n, start, end, budget)):
        return refused
    n, start, end, budget = map(int, (n, start, end, budget))
    if not 0 <= start < end <= n or budget < 0:
        return refused
    begin = max(0, (start - MARGIN) // GRID * GRID)
    stop = min(n, (end + MARGIN + GRID - 1) // GRID * GRID)
    needed = stop - begin
    meta = dict(begin=begin, stop=stop, needed=needed)
    if needed > min(budget, n * 15 // 100):
        return dict(meta, charged=0, status="skipped", reason="budget")
    return dict(meta, charged=needed, status="ready", reason="")


def _checkpoint() -> bytes:
    home = os.environ.get("TORCH_HOME")
    if not home or not Path(home).is_absolute():
        raise RuntimeError("分离需显式指定本机 TORCH_HOME 绝对路径")
    path = Path(home) / "hub" / "checkpoints" / CHECKPOINT
    if not path.is_file() or path.stat().st_size != WEIGHT_SIZE:
        raise RuntimeError("本地 HTDemucs 权重缺失或长度有误")
    with path.open("rb") as source:
        data = source.read(WEIGHT_SIZE + 1)
    if hashlib.sha256(data).hexdigest() != SHA256:
        raise RuntimeError("本地 HTDemucs 权重摘要不符")
    return data


def _infer(clip, threads):
    data = _checkpoint()
    import torch
    from demucs.apply import apply_model
    from demucs.states import load_model

    # 单任务串行调用，只设置 CPU 随机数，离开时恢复调用方状态。
    rng = random.getstate()
    previous_threads = torch.get_num_threads()
    try:
        torch.set_num_threads(threads)
        with torch.random.fork_rng(devices=[]), torch.device("cpu"):
            torch.random.default_generator.manual_seed(SEED)
            # 仅反序列化上面核验过的同一份字节，不解析目录内的其他文件。
            package = torch.load(io.BytesIO(data), map_location="cpu", weights_only=False)
            del data
            model = load_model(package).cpu().eval()
            del package
            if model.samplerate != 44100 or model.audio_channels != 2 or "vocals" not in model.sources:
                raise RuntimeError("HTDemucs 输入或声部定义有误")
            x = torch.from_numpy(clip)
            ref = x.mean(0)
            center, scale = ref.mean(), ref.std().clamp_min(1e-7)
            random.seed(SEED)
            with torch.inference_mode():
                stems = apply_model(model, ((x - center) / scale)[None], shifts=1, split=True,
                                    overlap=0.25, progress=False, device="cpu", num_workers=0)
                return (stems[0, model.sources.index("vocals")] * scale + center).numpy()
    finally:
        random.setstate(rng)
        torch.set_num_threads(previous_threads)


def _mono(wave):
    from scipy.signal import resample_poly
    return resample_poly(wave.mean(axis=0), GRID, 441).astype(np.float32)


def _valid(a):
    return np.isfinite(a).all() and np.max(np.abs(a)) <= MAX_PEAK


def _rms(a):
    return float(np.sqrt(np.mean(np.square(a, dtype=np.float64))))


def _quiet(a):
    return np.std(a, dtype=np.float64) < MIN_LEVEL


def separate(wave: np.ndarray, pcm: np.ndarray, start: int, end: int, budget: int,
             *, threads=4) -> tuple[np.ndarray | None, dict]:
    """按原预算再次预检。拒绝返回 None 和原因，加载、推理及内存故障向上抛出。"""
    n = pcm.size if isinstance(pcm, np.ndarray) and pcm.ndim == 1 else 0
    meta = plan(n, start, end, budget)
    if not meta["charged"]:
        return None, meta

    def skip(reason):
        return None, dict(meta, status="skipped", reason=reason)

    meta.update(attempted=False)
    if not _integer(threads) or not 1 <= threads <= 6:
        return skip("threads")
    if (not isinstance(wave, np.ndarray) or wave.ndim != 2 or wave.shape[0] != 2
            or wave.dtype != np.float32 or pcm.dtype != np.float32):
        return skip("format")
    if (wave.shape[1] * GRID + 440) // 441 != n:
        return skip("length")

    start, end = int(start), int(end)
    begin, stop = meta["begin"], meta["stop"]
    lo = begin // GRID * 441
    hi = wave.shape[1] if stop == n else stop // GRID * 441
    clip = wave[:, lo:hi].copy()
    x = pcm[start:end]
    if not _valid(clip) or not _valid(x):
        return skip("mix_range")
    if _quiet(x):
        return skip("mix_quiet")
    target = slice(start - begin, end - begin)
    # 原曲和上下文截取版在目标范围必须逐样点相同。
    if not np.array_equal(x, _mono(clip)[target]):
        return skip("phase")

    meta.update(attempted=True, begin_44k=lo, end_44k=hi, threads=int(threads),
                mix_rms=_rms(x), device="cpu", sha256=SHA256)
    before = perf_counter()
    stem = _infer(clip, int(threads))
    meta["infer_s"] = perf_counter() - before
    if stem.shape != clip.shape or stem.dtype != np.float32:
        return skip("stem_format")
    if not _valid(stem):
        return skip("stem_range")
    y = _mono(stem)[target]
    if y.shape != x.shape or not _valid(y):
        return skip("vocal_range")
    if _quiet(y):
        return skip("vocal_quiet")

    from scipy.signal import correlate
    width = min(len(x) - 1, SR // 5)
    center = len(x) - 1
    peaks = correlate(y, x, method="fft")[center - width:center + width + 1]
    meta.update(vocal_rms=_rms(y), lag=int(np.argmax(peaks)) - width)
    if meta["lag"] or peaks[width] <= 0:
        return skip("lag")
    gain = meta["mix_rms"] / meta["vocal_rms"]
    meta.update(gain=gain)
    if gain > MAX_GAIN:
        return skip("gain")
    matched = (y * gain).astype(np.float32, copy=False)
    meta.update(peak=float(np.max(np.abs(matched))))
    if not _valid(matched) or not np.isclose(_rms(matched), meta["mix_rms"], rtol=1e-6, atol=0):
        return skip("matched_range")
    return matched, dict(meta, status="ok")
