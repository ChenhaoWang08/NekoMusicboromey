"""Audio-only review policy. No score, song, title, or reference argument."""
from hashlib import sha256
import math
from pathlib import Path
import sys
import time

import numpy as np
import psutil
import vocals11

ROOT=Path(__file__).resolve().parent.parent
sys.path.insert(0,str(ROOT/'round8'))
from risk8 import _inspect_leaves, profile, repeat_risk, SR, tokens, engine, MIN_ACTIVITY
from reviewer import deadline

RSS_LIMIT=12*2**30
HARD={'cycle','budget','empty','no_units'}

def plan(x,items,limit):
    """Only an actual leaf owns a local failure. A full-pass probe has no word times."""
    queue=[]
    for row in items:
        a,b=row['start'],row['end']
        hard=bool(HARD.intersection(row['signals']))
        kind=None
        if row['localized']:
            if hard:
                kind='gap'
            elif row['category']=='local_drop':
                kind='drop'
        elif 'sparse' in row['signals'] and row['units']>1:
            kind='tail_sample'
        if kind:
            queue.append((not hard,a,b,kind,row))
    windows=[]
    for _,a,b,kind,row in sorted(queue):
        if len(windows)==4:
            break
        f=row['features']
        if limit < 2*SR or b-a<2*SR or f['pitched']<MIN_ACTIVITY or f['active']<.6:
            continue
        # Sample only a small area in a long weak region. For a non-localised alert
        # choose the last active interval. Never treat it as the decoded word position.
        size=min(12*SR,limit,b-a)
        if kind=='tail_sample':
            choices=[(max(a,e-size),e) for e in range(b,a+size-1,-size)]
            for left,right in choices:
                p=profile(x[left:right])
                if p['pitched']>=MIN_ACTIVITY and p['active']>=.6:
                    a,b=left,right
                    break
            else:
                continue
        elif b-a>size:
            mid=(a+b)//2
            a,b=mid-size//2,mid-size//2+size
        elif kind=='drop':
            # Change a boundary to avoid decoding the exact same recording twice.
            b=engine.quiet_cut(x,a+(b-a)//2,a+3*(b-a)//4)
        if b-a<2*SR or np.std(x[a:b])<1e-4:
            continue
        windows.append(dict(index=row['index'],start=a,end=b,kind=kind,
                            same_input=(a,b)==(row['start'],row['end'])))
    return windows

def listen(model,y):
    cap=max(128,64+math.ceil(16*len(y)/SR))
    text,lang,reason,count,period=engine.decode(model,y,cap)
    if reason=='ok':
        units=tokens(text)
        if not units:
            reason='empty'
        elif repeat_risk(units):
            reason='repeat_check'
    return dict(text=text if reason=='ok' else '',language=lang,reason=reason,
                count=count,cap=cap,period=period)

def evaluate(model,wave,x,d,*,mode='auto',seconds=30.,cancelled=lambda:False):
    """Leave d untouched, retaining actual charges even for failures and cancellation."""
    start=time.perf_counter()
    if mode not in ('off','auto') or not 0<=seconds<=30 or x.dtype!=np.float32 or x.ndim!=1 or not len(x):
        raise ValueError('invalid options or PCM')
    trace=d['trace']
    if (not np.isfinite(x).all() or d['mono']!=sha256(x.tobytes()).hexdigest()
            or len(x)!=trace['samples'] or trace['sample_rate']!=SR):
        raise ValueError('wrong audio')
    limit=len(x)*15//100
    out=dict(applied=False,mode=mode,limit=limit,stop=None,calls=0,asr=0,separation=0,
             windows=[],asr_s=0.,separation_s=0.,primary=sha256(d['pred']['text'].encode()).hexdigest())
    audit=dict(status='needs_review' if trace['pending'] or trace['empty'] else 'unflagged',
               items=[],screened=False)
    def check():
        if cancelled():
            raise InterruptedError()
        if time.perf_counter()-start>=seconds:
            raise TimeoutError()
        if psutil.Process().memory_info().rss>RSS_LIMIT:
            raise MemoryError()
    def attempt(w,y,source):
        if len(y)!=w['end']-w['start'] or len(w['reads'])>=2 or out['asr']+len(y)>limit:
            raise ValueError('unexpected ASR span')
        check()
        out['asr']+=len(y)
        out['calls']+=1
        tick=time.perf_counter()
        rec=dict(source=source,reason='interrupted')
        w['reads'].append(rec)
        try:
            rec.update(listen(model,y))
        finally:
            out['asr_s']+=time.perf_counter()-tick
        check()
        return rec['reason']
    def run():
        check()
        rows=_inspect_leaves(x,d)
        audit.update(items=rows,screened=True)
        if any(r['category']!='watch' for r in rows):
            audit['status']='needs_review'
        elif rows and audit['status']=='unflagged':
            audit['status']='watch'
        for w in plan(x,rows,limit):
            check()
            a,b=w['start'],w['end']
            out['windows'].append(w)
            w['reads']=[]
            if out['asr']+b-a>limit:
                w['skip']='asr_budget'
                continue
            if not w['same_input']:
                result=attempt(w,x[a:b],'mix')
                if result=='ok' or w['kind']!='gap':
                    continue
            if out['asr']+b-a>limit:
                w['skip']='asr_budget'
                continue
            left=limit-out['separation']
            meta=vocals11.plan(len(x),a,b,left)
            w['stem']=meta
            if not meta['charged']:
                w['skip']=meta['reason']
                continue
            check()
            out['separation']+=meta['charged']
            tick=time.perf_counter()
            try:
                stem,report=vocals11.separate(wave,x,a,b,left,threads=4)
            finally:
                out['separation_s']+=time.perf_counter()-tick
            check()
            if report['charged']!=meta['charged']:
                raise ValueError('separation preflight drift')
            w['stem']=report
            if stem is None:
                w['skip']=report['reason']
                continue
            if stem.shape!=(b-a,) or not np.isfinite(stem).all():
                raise ValueError('bad stem')
            attempt(w,stem,'vocals')
        check()
    try:
        if mode=='auto':
            with deadline(seconds-(time.perf_counter()-start)):
                run()
    except (Exception,KeyboardInterrupt) as exc:
        out['stop']=('timeout' if isinstance(exc,TimeoutError) else
                     'cancelled' if isinstance(exc,(InterruptedError,KeyboardInterrupt)) else
                     'memory' if isinstance(exc,MemoryError) or 'out of memory' in str(exc).lower()
                     else 'backend_error')
        out['error']=type(exc).__name__
        audit['status']='needs_review'
        for w in out['windows']:
            for rec in w['reads']:
                rec.pop('text',None)
    out['elapsed_s']=time.perf_counter()-start
    return audit,out
