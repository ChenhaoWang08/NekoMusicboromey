"""Harmony V4 的常驻推理进程与分片协议。"""
import argparse
import json
import os
import sys
from pathlib import Path

import numpy as np
import soundfile as sf
import torch
from demucs.pretrained import get_model

import models
from models import RATE
from fusion import recover, restore_chorus

AUX_SHA = '8726e21a993978c7ba086d3872e7608d7d5bfca646ca4aca459ffda844faa8b4'


class Engine:
    def __init__(self, directory, device='cpu'):
        self.directory = directory
        self.device = torch.device(device)
        self.mel = self.aux = None

    def predict(self, block):
        if self.aux is None:
            path = Path(torch.hub.get_dir()) / 'checkpoints' / '955717e8-8726e21a.th'
            if models.digest(path) != AUX_SHA:
                raise ValueError('unexpected auxiliary model')
            self.aux = get_model('htdemucs').eval().to(self.device)
        return models.predict(self.aux, block)

    def __call__(self, x):
        try:
            return self._call(x)
        except RuntimeError as error:
            if self.device.type != 'cuda' or 'out of memory' not in str(error).lower():
                raise
            self._fallback_to_cpu()
            return self._call(x)

    def prepare(self):
        if self.directory is None:
            return
        try:
            self._prepare()
        except RuntimeError as error:
            if self.device.type != 'cuda' or 'out of memory' not in str(error).lower():
                raise
            self._fallback_to_cpu()
            self._prepare()

    def _prepare(self):
        if self.mel is None:
            self.mel = models.load_model(self.directory, self.device)
        if self.aux is None:
            path = Path(torch.hub.get_dir()) / 'checkpoints' / '955717e8-8726e21a.th'
            if models.digest(path) != AUX_SHA:
                raise ValueError('unexpected auxiliary model')
            self.aux = get_model('htdemucs').eval().to(self.device)

    def _call(self, x):
        if not np.isfinite(x).all():
            raise ValueError('non-finite input')
        if not np.any(x):
            return np.zeros_like(x)
        if self.mel is None:
            self.mel = models.load_model(self.directory, self.device)
        lead = models.separate(x, self.mel)
        aux, _ = models.selective(x, lead, self.predict)
        return self.combine(x, lead, aux)

    def _fallback_to_cpu(self):
        print('CUDA 显存不足，Harmony V4 回退 CPU', file=sys.stderr, flush=True)
        self.device = torch.device('cpu')
        if self.mel is not None:
            self.mel = self.mel.to('cpu')
        if self.aux is not None:
            self.aux = self.aux.to('cpu')
        try:
            torch.cuda.empty_cache()
        except Exception:
            pass
        try:
            import gpu_budget
            gpu_budget.release()
        except Exception:
            pass

    def combine(self, x, lead, aux):
        baseline = recover(x, lead, aux)
        return restore_chorus(x, baseline, aux)


def emit(**data):
    print(json.dumps(data), flush=True)


def windows(source, engine, size):
    # 长曲按块限制内存，仅在两次估计的人声之间交叉淡化。
    fade = min(RATE // 2, size // 4)
    context = min(RATE * 2, size // 3)
    previous = None
    for start in range(0, len(source), size):
        end = min(start + size, len(source))
        lo = max(0, start - context)
        hi = min(len(source), end + context)
        source.seek(lo)
        x = source.read(hi - lo, dtype='float32', always_2d=True)
        if len(x) != hi - lo:
            raise IOError('truncated source')
        offset = start - lo
        if hasattr(engine, "process_block"):
            y = engine.process_block(x, start, offset, end - start, fade)
        else:
            y = engine(x)
        if y.shape != x.shape or not np.isfinite(y).all():
            raise ValueError('invalid vocals')
        voice = y[offset:offset + end - start]
        if previous is not None:
            n = min(len(previous), len(voice))
            w = np.linspace(0, 1, n, dtype='f')[:, None]
            voice[:n] = previous[:n] * (1 - w) + voice[:n] * w
        previous = y[end-lo:end-lo+fade].copy()
        yield start, voice, x[offset:offset + len(voice)] - voice


def run(job, engine):
    folder = Path(job['outputDir'])
    size = round(float(job['chunkSeconds']) * RATE)
    if not 10 * RATE <= size <= 45 * RATE:
        raise ValueError('invalid chunk size')
    opts = dict(mode='w', samplerate=RATE, channels=2, subtype='FLOAT')
    with sf.SoundFile(job['input']) as src:
        count = (len(src) + size - 1) // size
        if not 1 <= count <= 1000 or src.channels != 2 or src.samplerate != RATE:
            raise ValueError('invalid audio')
        revision = getattr(engine, 'revision', None)
        meta = {'revision': revision} if revision else {}
        prepare = getattr(engine, 'prepare', None)
        if prepare is not None:
            prepare()
        device = getattr(engine, 'device', None)
        device_name = str(device).split(':', 1)[0] if device is not None else 'cpu'
        if device_name not in ('cpu', 'cuda'):
            device_name = 'cpu'
        emit(event='start', totalChunks=count, sampleRate=RATE, device=device_name, **meta,
             chunkSeconds=size/RATE)
        with sf.SoundFile(folder/'vocals.wav', **opts) as v, sf.SoundFile(folder/'accompaniment.wav', **opts) as a:
            for index, (start, voice, other) in enumerate(windows(src, engine, size)):
                names = {}
                for name, data, sink in [('vocals', voice, v), ('accompaniment', other, a)]:
                    names[name] = f'{name}-{index:03d}.wav'
                    if not np.isfinite(data).all():
                        raise ValueError('invalid stem')
                    sink.write(data)
                    sf.write(folder/names[name], data, RATE, subtype='FLOAT')
                emit(event='chunk', index=index, totalChunks=count, startSec=start/RATE,
                     endSec=(start+len(voice))/RATE, **names)
        for name in ('vocals.wav', 'accompaniment.wav'):
            if sf.info(folder/name).frames != len(src):
                raise IOError('incomplete output')
    status = {'degraded': engine.degraded} if revision else {}
    emit(event='done', totalChunks=count, **status)


def main(engine_class=Engine, weights_dir=None):
    parser = argparse.ArgumentParser()
    parser.add_argument('--daemon', action='store_true', required=True)
    parser.add_argument('--model')
    parser.add_argument('--weights-dir')
    parser.add_argument('--device', choices=('auto', 'cpu', 'cuda'), default='auto')
    args = parser.parse_args()
    os.umask(0o077)
    threads = max(1, int(os.environ.get('NEKO_HARMONY_V4_THREADS', '8')))
    torch.set_num_threads(threads)
    torch.set_num_interop_threads(1)
    from gpu_budget import select_device
    device = select_device(args.device)
    directory = (Path(weights_dir or args.weights_dir).resolve()
                 if (weights_dir or args.weights_dir)
                 else Path(__file__).resolve().parent/'weights')
    engine = engine_class(directory, device=device)
    for line in sys.stdin:
        try:
            job = json.loads(line)
            if job.get('action') == 'shutdown':
                return
            if job.get('action') != 'separate':
                raise ValueError('unsupported action')
            run(job, engine)
        except Exception as error:
            print(type(error).__name__, file=sys.stderr, flush=True)
            emit(event='error', message='separation job failed')
            return


if __name__ == '__main__':
    main()
