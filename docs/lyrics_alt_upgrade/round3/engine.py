"""Offline Qwen3-ASR (mlx-audio 0.5.4). Boundaries are audio spans, never word times."""
import argparse
import json
import math
import os
from pathlib import Path
import sys

import numpy as np

SR = 16000
TARGET = 24 * SR
MARGIN = 4 * SR
MIN_TAIL = 6 * SR
MAX_DEPTH = 2
MIN_RETRY = 2 * SR


def quiet_cut(x, left, right):
    """Choose the center of a low-energy 100 ms window. Prefer the middle on ties."""
    radius = SR // 20
    if not radius <= left <= right <= len(x) - radius:
        raise ValueError("invalid cut search")
    frame = x[left - radius:right + radius].astype(np.float64)
    cumulative = np.cumsum(np.r_[0., frame * frame])
    power = cumulative[2 * radius:] - cumulative[:-2 * radius]
    choices = np.flatnonzero(power == power.min())
    return left + int(choices[np.argmin(abs(choices - (right - left) // 2))])


def windows(x):
    """Half-open, contiguous sample intervals. No duplicated overlap or padded tail."""
    start = 0
    while len(x) - start > TARGET + MARGIN:
        center = start + TARGET
        end = quiet_cut(x, center - MARGIN, min(center + MARGIN, len(x) - MIN_TAIL))
        yield start, end
        start = end
    yield start, len(x)


def cycle(ids):
    """A suffix is suspect only after >=8 cycles spanning >=64 generated tokens."""
    for period in range(1, min(48, len(ids) // 8) + 1):
        span = max(8, math.ceil(64 / period)) * period
        if len(ids) >= span and ids[-span:-period] == ids[-span+period:]:
            return period
    return 0


def decode(model, audio, budget):
    """Use the model's own greedy stream / EOS handling, with no inherited prompt."""
    ids = []
    stream = model.stream_generate(audio, max_tokens=budget, language=None, verbose=False)
    try:
        for token, _ in stream:
            ids.append(int(token))
            if len(ids) >= 64 and (period := cycle(ids)):
                return '', None, 'cycle', len(ids), period
            if len(ids) >= budget:
                return '', None, 'budget', len(ids), 0
    finally:
        stream.close()
    raw = model._tokenizer.decode(ids, skip_special_tokens=True)
    language, text = model.extract_language(raw)
    return text.strip(), language, 'ok', len(ids), 0


def transcribe(model, audio):
    """16 kHz mono floats -> legacy prediction plus separate private diagnostics."""
    x = np.asarray(audio, dtype=np.float32)
    if x.ndim != 1 or not x.size or not np.isfinite(x).all():
        raise ValueError("expected nonempty finite 16 kHz mono audio")
    if model.sample_rate != SR:
        raise ValueError("unexpected model sample rate")
    attempts, leaves, texts = [], [], []

    def visit(a, b, depth):
        segment = x[a:b]
        budget = max(128, 64 + math.ceil(16 * (b - a) / SR))
        if not np.any(segment):
            text, lang, reason, count, period = '', None, 'silence', 0, 0
        else:
            if len(segment) < SR:
                segment = np.pad(segment, (0, SR - len(segment)))
            text, lang, reason, count, period = decode(model, segment, budget)
        event = dict(start=a, end=b, depth=depth, budget=budget, tokens=count,
                     reason=reason, period=period, language=lang)
        attempts.append(event)
        failed = reason in ('cycle', 'budget')
        if failed and depth < MAX_DEPTH and b - a >= 2 * MIN_RETRY:
            mid = (a + b) // 2
            radius = min(SR, (b - a) // 2 - MIN_RETRY)
            cut = quiet_cut(x, mid - radius, mid + radius)
            visit(a, cut, depth + 1)
            visit(cut, b, depth + 1)
            return
        # A failed parent's output is never spliced into its children's transcripts.
        leaves.append(len(attempts) - 1)
        if text:
            texts.append(text)

    for start, stop in windows(x):
        visit(start, stop, 0)
    pending = [i for i in leaves if attempts[i]['reason'] in ('cycle', 'budget')]
    languages = [attempts[i]['language'] for i in leaves]
    prediction = dict(text='\n'.join(texts), words=[], language=str(languages))
    trace = dict(status='needs_review' if pending else 'complete', sample_rate=SR,
                 samples=len(x), attempts=attempts, leaves=leaves, pending=pending)
    return prediction, trace


def load_model():
    os.environ.update(HF_HUB_OFFLINE='1', HF_HUB_DISABLE_TELEMETRY='1')
    sys.path.insert(0, str(Path(__file__).resolve().parents[1]/'round2'))
    from qwen_ready import ready
    ready()
    from mlx_audio.stt.utils import load
    import mlx.core as mx
    model = load(str(Path('qwen').resolve()), strict=True)
    mx.eval(model.parameters())
    mx.synchronize()
    return model


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('audio', type=Path)
    parser.add_argument('--mode', choices=('guarded','legacy'), default='guarded')
    args = parser.parse_args()
    if not args.audio.is_file():
        parser.error('local file required')
    model = load_model()
    import experiment as ex
    import scipy.signal
    ex.signalproc, ex.np = scipy.signal, np
    y = ex.mono(ex.audio(dict(start=0, end=None, path=str(args.audio.resolve()))))
    if args.mode == 'legacy':
        ex.model = model
        pred, trace = ex.decode(y, 'qwen'), dict(status='legacy')
    else:
        pred, trace = transcribe(model, y)
    print(json.dumps(dict(pred=pred, diagnostics=trace), ensure_ascii=False))
    return 2 if trace['status']=='needs_review' else 0


if __name__=='__main__':
    sys.exit(main())
