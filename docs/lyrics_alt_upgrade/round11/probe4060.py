"""Single-song CUDA trial. Collect card-wide samples, elapsed time and optional reference errors."""
import argparse
from collections import Counter
import json
import math
import os
from pathlib import Path
import statistics
import subprocess
import sys
import tempfile

import smoke11

SMI=['nvidia-smi','-i','0','--query-gpu=memory.used,memory.total,utilization.gpu,power.draw',
     '--format=csv,noheader,nounits']

def parse(raw):
    samples=[]
    for line in raw.splitlines():
        cells=line.split(',')
        if len(cells)!=4:
            continue
        def val(v):
            try:
                x=float(v.strip())
                return x if math.isfinite(x) and x>=0 else None
            except ValueError:
                return None
        used,total,util,power=map(val,cells)
        if used is not None and total and used<=total:
            samples.append((used,total,util,power))
    return samples

def summary(data):
    if not data:
        return dict(measured=False)
    def avg(index):
        values=[s[index] for s in data if s[index] is not None]
        return statistics.mean(values) if values else None
    return dict(measured=True,samples=len(data),total_mib=data[0][1],
                peak_mib=max(s[0] for s in data),mean_gpu_percent=avg(2),mean_board_w=avg(3))

def score(ref,text,lang):
    from rapidfuzz.distance import Levenshtein
    sys.path.insert(0,str(smoke11.HERE.parent/'bench'))
    from metrics import units
    target,got=units(ref,lang),units(text,lang)
    if not target:
        raise ValueError('no reference units')
    counts=Counter(op.tag for op in Levenshtein.editops(target,got))
    return dict(lang=lang,n=len(target),s=counts['replace'],d=counts['delete'],i=counts['insert'],
                rate=sum(counts.values())/len(target))

def probe(a):
    if os.environ.get('CUDA_VISIBLE_DEVICES','0')!='0':
        raise RuntimeError('single card 0 required')
    os.environ.update(CUDA_VISIBLE_DEVICES='0')
    baseline=parse(subprocess.check_output(SMI,text=True,timeout=12,stderr=subprocess.DEVNULL))
    if len(baseline)!=1:
        raise RuntimeError('device counters unavailable')
    with tempfile.TemporaryFile(mode='w+t') as f:
        proc=subprocess.Popen(SMI+['-lms','200'],stdout=f,stderr=subprocess.DEVNULL)
        try:
            result=smoke11.run(a)
        finally:
            running=proc.poll() is None
            if running:
                proc.terminate()
            try:
                proc.wait(timeout=4)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait()
        f.seek(0)
        result['card']=dict(summary(parse(f.read())),idle_mib=baseline[0][0],early_exit=not running)
    paths=list(a.root.glob('*/result.json'))
    if len(paths)!=1:
        raise ValueError('ambiguous output')
    data=json.loads(paths[0].read_bytes())
    result['audio_s']=data['trace']['samples']/16000
    result['cold_rtf']=(result['submit_s']+result['worker_s'])/result['audio_s']
    if a.ref:
        result['score']=score(a.ref.read_text(encoding='utf-8-sig'),data['pred']['text'],a.lang)
    return result

if __name__=='__main__':
    os.umask(0o077)
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('audio',type=Path)
    p.add_argument('--model-dir',type=Path,required=True)
    p.add_argument('--root',type=Path,required=True)
    p.add_argument('--mode',choices=('off','auto'),default='off')
    p.add_argument('--precision',choices=('nf4','bf16','fp16'),default='nf4')
    p.add_argument('--ref',type=Path)
    p.add_argument('--lang',choices=('zh','en','mix'))
    a=p.parse_args()
    a.backend='cuda'
    if bool(a.ref)!=bool(a.lang):
        p.error('provide both --ref and --lang or neither')
    try:
        out=probe(a)
    except Exception as exc:
        print(json.dumps(dict(status='blocked',error=type(exc).__name__)))
        sys.exit(4)
    print(json.dumps(out,indent=2,allow_nan=False))
