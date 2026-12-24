"""One private clip, two identical requests. Print only timings, state and checksums."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import time

HERE=Path(__file__).resolve().parent

def run(a):
    root=a.root.resolve()
    if root.exists() or root.is_relative_to(HERE.parents[2]):
        raise ValueError('select a fresh private queue outside the project')
    base=[sys.executable,'-B',str(HERE/'jobs11.py'),'--root',str(root)]
    submit=['submit',str(a.audio),'--backend',a.backend,'--mode',a.mode,
            '--model-dir',str(a.model_dir),'--precision',a.precision]
    def command(cmd):
        p=subprocess.run(base+cmd,capture_output=True)
        if p.returncode:
            raise RuntimeError(f'queue {cmd[0]} failed (exit {p.returncode})')
        return json.loads(p.stdout) if p.stdout else None
    t=time.perf_counter()
    first=command(submit)
    t1=time.perf_counter()
    job=command(['worker','--once'])
    t2=time.perf_counter()
    if not job or job['state'] not in ('complete','needs_review','no_text') or job.get('error'):
        raise RuntimeError('job failed, inspect private status')
    path=root/job['id']/'result.json'
    raw=path.read_bytes()
    result=json.loads(raw)
    extra=result['recheck']
    t3=time.perf_counter()
    duplicate=command(submit)
    t4=time.perf_counter()
    if not (first['id']==job['id']==duplicate['id'] and first['state']=='queued'
            and duplicate['attempt']==1 and duplicate['cached']==(job['state']=='complete')
            and duplicate['state']==job['state'] and command(['worker','--once']) is None
            and raw==path.read_bytes()):
        raise ValueError('unexpected duplicate execution')
    return dict(state=job['state'],cached=duplicate['cached'],attempt=duplicate['attempt'],
                duplicate_runs=0,mono=result['mono'],output=hashlib.sha256(result['pred']['text'].encode()).hexdigest(),
                identity=result['identity'],profile=result['profile'],peak_rss_mib=job['peak_rss_mib'],
                mode=a.mode,review_s=extra['elapsed_s'],extra_calls=extra['calls'],asr=extra['asr'],
                separation=extra['separation'],submit_s=t1-t,worker_s=t2-t1,second_submit_s=t4-t3)

if __name__=='__main__':
    os.umask(0o077)
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('audio',type=Path)
    p.add_argument('--root',type=Path,required=True)
    p.add_argument('--model-dir',type=Path,required=True)
    p.add_argument('--backend',choices=('mlx','cuda'),required=True)
    p.add_argument('--precision',choices=('mlx4','nf4','bf16','fp16'),required=True)
    p.add_argument('--mode',choices=('off','auto'),default='off')
    print(json.dumps(run(p.parse_args()),indent=2,allow_nan=False))
