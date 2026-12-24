"""Advisory only. There is no forced alignment or automatic text substitution here."""
from pathlib import Path
import sys

import numpy as np
from rapidfuzz.distance import LCSseq
from scipy.fft import rfft, irfft
from capture import ROOT, engine
sys.path.insert(0, str(ROOT/'bench'))
from metrics import tokens, han, en

SR = engine.SR
VERSION = 'alt6-a1'
# Provisional screening thresholds, not fitted confidence or vocal probabilities.
FRAME = 640
MIN_ACTIVITY = 0.35
SPARSE = 0.8


def profile(x):
    """Periodic energy in 80-500 Hz pitch range. Instruments can also trigger this."""
    width = len(x)//FRAME
    if width == 0:
        return dict(active=0., pitched=0., seconds=0.)
    w = x[:width*FRAME].reshape(width,FRAME)
    power = np.mean(w*w, axis=1)
    strong = power > max(1e-9, float(np.percentile(power,90))*0.003)
    count = 0
    for k in range(0,width,256):
        a = w[k:k+256]
        s = rfft(a - a.mean(axis=1,keepdims=True),1280)
        s[:,:6] = 0
        s[:,321:] = 0
        corr = irfft(s.real**2+s.imag**2)
        pitch = corr[:,32:201].max(axis=1) > 0.32*np.maximum(corr[:,0],1e-9)
        count += int((pitch & strong[k:k+256]).sum())
    return dict(active=round(float(strong.mean()),4), pitched=round(count/width,4),
                seconds=round(count*FRAME/SR,3))


def repeat_risk(seq):
    """Check internal, long and slightly imperfect motifs. Do not trim choruses."""
    size = len(seq)
    for period in range(1,min(96,size//3)+1):
        copies = max(3, (12+period-1)//period)
        if period*copies > size:
            continue
        n = period*(copies-1)
        mismatch = np.cumsum([0]+[int(a!=b) for a,b in zip(seq,seq[period:])])
        if int(np.min(mismatch[n:]-mismatch[:-n])) <= n//10:
            return period
    return 0


def hint(data, index):
    """Only two concordant native neighbours may suggest a prompt for weak headers."""
    leaves = data['trace']['leaves']
    pos = leaves.index(index)
    if pos==0 or pos==len(leaves)-1:
        return None
    left,mid,right = (data['records'][k] for k in leaves[pos-1:pos+2])
    label = left['header']
    if label not in ('Chinese','English','French','Spanish','German') or label!=right['header']:
        return None
    if mid['header'] or min(len(tokens(s['text'])) for s in [left,right])<8:
        return None
    for r in (left,mid,right):
        if (label=='Chinese' and en(r['text'])) or (label!='Chinese' and han(r['text'])):
            return None
    return label


def inspect(x, data):
    trace, recs = data['trace'], data['records']
    if trace['samples']!=len(x) or trace['sample_rate']!=SR:
        raise ValueError('wrong PCM grid')
    reviews = []
    pos = 0
    for i in trace['leaves']:
        a = trace['attempts'][i]
        start,end = a['start'],a['end']
        if start!=pos or not start<end<=len(x):
            raise ValueError('incomplete sample ownership')
        pos = end
        rec = recs[i]
        seq = tokens(rec['text'])
        seconds = (end-start)/SR
        features = profile(x[start:end])
        reasons = []
        if i in trace['pending']:
            reasons.append(a['reason'])
        elif a['reason']=='silence':
            continue
        elif not seq:
            reasons.append('empty' if i in trace['empty'] else 'no_units')
        else:
            if seconds>=4 and features['active']>=0.6 and features['pitched']>=MIN_ACTIVITY:
                if len(seq)/seconds<SPARSE:
                    reasons.append('sparse')
            if repeat_risk(seq):
                reasons.append('repeat_check')
        if reasons:
            # An accepted full pass has no word timestamps. Never invent a gap
            # location by dividing the text or by marking the whole song missing.
            localized = seconds<=28
            reviews.append(dict(index=i,start=start,end=end,signals=reasons,
                                features=features,units=len(seq),localized=localized,
                                prompt=hint(data,i),header=rec['header']))
    if pos!=len(x):
        raise ValueError('missing tail')
    return dict(version=VERSION,decode_status=trace['status'],
                review='pending' if reviews else 'unflagged',items=reviews)


def compare(before, candidate):
    src, dst = tokens(before),tokens(candidate)
    kept = LCSseq.similarity(src,dst)
    return dict(common=kept,extra=len(dst)-kept,missing=len(src)-kept,
                repeat_period=repeat_risk(dst))
