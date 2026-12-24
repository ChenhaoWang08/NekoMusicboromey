"""Attach text to its actual decoder call. Never infer boundaries from line counts."""
from pathlib import Path
import sys
import hashlib

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT/'round3'))
import auto
import engine


class Capture:
    def __init__(self, model):
        self.model = model
        self._tokenizer = model._tokenizer
        self.sample_rate = model.sample_rate
        self.calls = []

    def stream_generate(self, *args, **kwargs):
        self.calls.append(None)
        return self.model.stream_generate(*args, **kwargs)

    def extract_language(self, raw):
        lang, text = self.model.extract_language(raw)
        header = raw.startswith('language ') and '<asr_text>' in raw
        self.calls[-1] = dict(text=text.strip(), header=lang if header else None)
        return lang, text


def capture(model, x):
    proxy = Capture(model)
    pred, trace = auto.transcribe(proxy, x)
    it = iter(proxy.calls)
    records = []
    if 'probe' in trace:
        next(it)
    for a in trace['attempts']:
        r = next(it) if a['reason'] != 'silence' else None
        if (a['reason'] == 'ok') != (r is not None):
            raise ValueError('attempt ownership mismatch')
        records.append(r or dict(text='', header=None))
    if list(it) or '\n'.join(records[i]['text'] for i in trace['leaves']
                             if records[i]['text']) != pred['text']:
        raise ValueError('decoder output mismatch')
    return dict(pred=pred, trace=trace, records=records,mono=hashlib.sha256(x.tobytes()).hexdigest())
