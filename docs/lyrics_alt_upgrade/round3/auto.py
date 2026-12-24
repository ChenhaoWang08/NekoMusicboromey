"""Conservative offline entry point. Never concatenate a failed full pass with its retry."""
import argparse
import json
from pathlib import Path
import signal
import sys

import numpy as np
import engine

# Maximum length close to the longest waveform checked on this device (419.15 s).
MAX_FULL = 420 * engine.SR


class RecordingDecoder:
    """Record empty attempts separately from confirmed digital silence."""
    def __init__(self, model):
        self.model = model
        self.sample_rate = model.sample_rate
        self._tokenizer = model._tokenizer
        self.empty = []
        self.calls = 0

    def stream_generate(self, *args, **kwargs):
        self.calls += 1
        return self.model.stream_generate(*args, **kwargs)

    def extract_language(self, raw):
        language, text = self.model.extract_language(raw)
        if not text.strip():
            self.empty.append(self.calls)
            return None, ''
        return language, text


def transcribe(model, audio):
    x = np.asarray(audio, dtype=np.float32)
    if x.ndim != 1 or not x.size or not np.isfinite(x).all() or model.sample_rate!=engine.SR:
        raise ValueError('expected finite, nonempty mono waveform at 16 kHz')
    probe = None
    if engine.TARGET+engine.MARGIN < len(x) <= MAX_FULL and np.any(x):
        text, lang, reason, count, period = engine.decode(model,x,2048)
        if reason=='ok' and not text:
            reason='no_text'
        probe=dict(start=0,end=len(x),reason=reason,tokens=count,period=period,budget=2048,
                   language=lang if text else None,depth=0)
        if reason=='ok':
            pred=dict(text=text,words=[],language=str([lang]))
            trace=dict(status='complete',route='full',attempts=[probe],leaves=[0],
                       pending=[],empty=[],samples=len(x),sample_rate=engine.SR)
            return pred, trace
    decoder = RecordingDecoder(model)
    pred, trace = engine.transcribe(decoder,x)
    trace['route']='retry' if probe else 'bounded'
    if probe:
        trace['probe']=probe
    calls = [i for i,event in enumerate(trace['attempts']) if event['reason']!='silence']
    trace['empty']=[calls[i-1] for i in decoder.empty]
    if not pred['text'] and not trace['pending'] and trace['empty']:
        trace['status']='no_text'
    return pred, trace


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('audio',type=Path)
    parser.add_argument('--timeout',type=int,default=420)
    args=parser.parse_args()
    if not args.audio.is_file() or args.timeout<=0:
        parser.error('a local file and positive timeout are required')
    model=engine.load_model()
    import experiment as ex
    import scipy.signal
    ex.np,ex.signalproc=np,scipy.signal
    signal.signal(signal.SIGALRM,ex.alarm)
    signal.alarm(args.timeout)
    try:
        y=ex.mono(ex.audio(dict(start=0,end=None,path=str(args.audio.resolve()))))
        pred, trace=transcribe(model,y)
    finally:
        signal.alarm(0)
    print(json.dumps(dict(pred=pred,diagnostics=trace),ensure_ascii=False))
    return {'complete':0,'needs_review':2,'no_text':3}[trace['status']]


if __name__=='__main__':
    sys.exit(main())
