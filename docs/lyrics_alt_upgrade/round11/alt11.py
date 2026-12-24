"""Opt-in single-file experiment. stdout contains private text, never write it into Git."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import time
from importlib import metadata

HERE=Path(__file__).resolve().parent
ROOT=HERE.parent
COMMON=('bench/metrics.py','round3/engine.py','round3/auto.py','round6/guard.py',
        'round6/capture.py','round6/reviewer.py','round6/triage.py','round8/risk8.py',
        'round11/alt11.py','round11/policy11.py','round11/vocals11.py')
MLX='round7/weights/pair.json'

def configure():
    os.umask(0o077)
    os.environ.update(HF_HUB_OFFLINE='1',TRANSFORMERS_OFFLINE='1',HF_HUB_DISABLE_TELEMETRY='1',
                      TOKENIZERS_PARALLELISM='false',OMP_NUM_THREADS='4',MKL_NUM_THREADS='4',
                      OPENBLAS_NUM_THREADS='4',VECLIB_MAXIMUM_THREADS='4',NUMEXPR_NUM_THREADS='4')

def sha(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f,'sha256').hexdigest()

def mlx_manifest(folder):
    meta=json.loads((ROOT/MLX).read_text())['large']
    expected={**meta['file_sha256'],'model.safetensors':meta['model_sha256']}
    if not folder.is_dir() or {p.name for p in folder.iterdir() if not p.name.startswith('.')}!=set(expected):
        raise ValueError('use a clean MLX model directory')
    if not all(sha(folder/k)==h for k,h in expected.items()):
        raise ValueError('unexpected MLX model bytes')
    return meta['model_sha256']

def identity(args):
    if args.backend=='mlx':
        if args.precision!='mlx4':
            raise ValueError('MLX requires mlx4')
        files=COMMON+(MLX,)
        weight=mlx_manifest(args.model_dir)
        packages=['mlx','mlx-audio','mlx-lm']
    else:
        if args.precision=='mlx4':
            raise ValueError('CUDA requires HF weights')
        import cuda11
        files=COMMON+('round11/cuda11.py',)
        weight=cuda11.fingerprint(args.model_dir,args.precision)
        packages=['bitsandbytes','accelerate']
    versions={}
    for name in packages+['numpy','scipy','psutil','rapidfuzz','regex','torch','torchaudio',
                          'transformers','tokenizers','demucs','safetensors']:
        try:
            versions[name]=metadata.version(name)
        except metadata.PackageNotFoundError:
            versions[name]=None
    ffmpeg=subprocess.check_output(['ffmpeg','-version'],timeout=10).decode().splitlines()[0]
    info=dict(weights=weight,backend=args.backend,precision=args.precision,mode=args.mode,
              versions=versions,ffmpeg=ffmpeg,python=sys.version,files={p:sha(ROOT/p) for p in files})
    return hashlib.sha256(json.dumps(info,sort_keys=True).encode()).hexdigest()

def load_model(args):
    if args.backend=='cuda':
        import cuda11
        return cuda11.load(args.model_dir,args.precision)
    from mlx_audio.stt.utils import load
    import mlx.core as mx
    mx.reset_peak_memory()
    m=load(str(args.model_dir.resolve()),strict=True)
    mx.eval(m.parameters())
    mx.synchronize()
    if m.sample_rate!=16000 or m._eos_token_ids()!={151643,151645}:
        raise ValueError('model interface')
    return m

def audio(path):
    import numpy as np
    from scipy.signal import resample_poly
    if not path.is_file():
        raise ValueError('local file required')
    b=subprocess.check_output(['ffmpeg','-loglevel','error','-xerror','-nostdin',
        '-protocol_whitelist','file,pipe','-format_whitelist',
        'wav,mp3,flac,ogg,mov,mp4,m4a,3gp,3g2,mj2,matroska,webm,aac,aiff,ape,wv,asf',
        '-threads','4','-filter_threads','4',
        '-ss','0.000000','-i',str(path.resolve(strict=True)),'-vn','-ac','2','-ar','44100',
        '-f','f32le','-'],timeout=60,stderr=subprocess.DEVNULL)
    wave=np.frombuffer(b,dtype='<f4').reshape(-1,2).T.copy()
    if not wave.size or not np.isfinite(wave).all():
        raise ValueError('invalid recording')
    pcm=resample_poly(wave.mean(axis=0),160,441).astype(np.float32)
    if not np.isfinite(pcm).all():
        raise ValueError('invalid waveform')
    return wave,pcm

def code(out):
    if out['recheck']['stop']:
        return 2
    if out['trace']['status']=='no_text' or not out['pred']['text'].strip() and not out['trace']['pending']:
        out['trace']['status']='no_text'
        return 3
    if out['trace']['pending'] or out['audit']['status']!='unflagged':
        return 2
    return 0

def run(args,stamp,begin):
    from policy11 import evaluate,deadline
    from capture import capture
    import psutil
    t=time.perf_counter()
    wave,pcm=audio(args.audio)
    read_s=time.perf_counter()-t
    t=time.perf_counter()
    with deadline(180):
        model=load_model(args)
    load_s=time.perf_counter()-t
    t=time.perf_counter()
    with deadline(420):
        d=capture(model,pcm)
    model_s=time.perf_counter()-t
    audit,extra=evaluate(model,wave,pcm,d,mode=args.mode)
    if args.backend=='cuda':
        metrics=model.metrics()
    else:
        import mlx.core as mx
        metrics=dict(mlx_peak_bytes=mx.get_peak_memory())
    t=d['trace']
    calls=int('probe' in t)+sum(a['reason']!='silence' for a in t['attempts'])
    info=dict(backend=args.backend,precision=args.precision,read_s=read_s,load_s=load_s,main_s=model_s,
              main_calls=calls,elapsed_s=time.perf_counter()-begin,rss_end=psutil.Process().memory_info().rss,
              **metrics)
    return dict(identity=stamp,pred=d['pred'],trace=t,mono=d['mono'],audit=audit,recheck=extra,profile=info)

def main():
    configure()
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('audio',nargs='?',type=Path)
    parser.add_argument('--identity',action='store_true')
    parser.add_argument('--model-dir',type=Path,required=True)
    parser.add_argument('--mode',choices=('off','auto'),default='off')
    parser.add_argument('--backend',choices=('cuda','mlx'),required=True)
    parser.add_argument('--precision',choices=('nf4','bf16','fp16','mlx4'),required=True)
    args=parser.parse_args()
    if (args.audio is None)!=args.identity or not __debug__:
        parser.error('provide a local recording or --identity and use normal Python')
    begin=time.perf_counter()
    try:
        stamp=identity(args)
        out={'identity':stamp} if args.identity else run(args,stamp,begin)
        rc=0 if args.identity else code(out)
        print(json.dumps(out,ensure_ascii=False,allow_nan=False))
        return rc
    except Exception as exc:
        print(json.dumps(dict(fault=type(exc).__name__,oom=isinstance(exc,MemoryError)
                              or 'out of memory' in str(exc).lower())))
        return 4

if __name__=='__main__':
    sys.exit(main())
