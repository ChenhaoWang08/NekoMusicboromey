"""离线校验 V4 双轨、分片顺序与可选的人声参考。仅输出数值。"""
import argparse
import hashlib
import json
from contextlib import ExitStack
from pathlib import Path

import numpy as np
import soundfile as sf


def require(condition, message):
    if not condition:
        raise ValueError(message)


def verify(source, folder, reference=None):
    def load(path):
        handle = stack.enter_context(sf.SoundFile(path))
        require(handle.samplerate == 44100 and handle.channels == 2 and handle.subtype == 'FLOAT',
                '需要 44.1 kHz 双声道浮点 WAV')
        require(len(handle) == frames, '总帧数不一致')
        return handle

    stems = ('vocals', 'accompaniment')
    frames = sf.info(source).frames
    require(frames > 0, '空输入')
    size = 45 * 44100
    count = (frames + size - 1) // size
    hashes = [hashlib.sha256(), hashlib.sha256()]
    chunk_hashes = []
    error = 0.
    with ExitStack() as stack:
        original = load(source)
        tracks = [load(folder / (s + '-v4.wav')) for s in stems]
        ref = load(reference) if reference else None
        for stem in stems:
            require(len(list(folder.glob(stem + '-v4-*.wav'))) == count, '分片数不符')
        for i in range(count):
            x = original.read(size, dtype='float32')
            voice, other = [f.read(size, dtype='float32') for f in tracks]
            for stem, pcm in zip(stems, (voice, other)):
                path = folder / f'{stem}-v4-{i:03d}.wav'
                with sf.SoundFile(path) as chunk:
                    require(chunk.samplerate == 44100 and chunk.channels == 2 and
                            chunk.subtype == 'FLOAT' and len(chunk) == len(x), '分片格式错误')
                    require(np.array_equal(pcm, chunk.read(dtype='float32')), '分片内容不符')
            for digest, pcm in zip(hashes, (x, voice)):
                digest.update(pcm.astype('<f4', copy=False).tobytes())
            chunk_hashes.append(hashlib.sha256(voice.astype("<f4", copy=False).tobytes()).hexdigest())
            delta = float(np.max(np.abs(voice + other - x)))
            require(delta < 3e-7, '重混误差超限或存在无效数值')
            error = max(error, delta)
            if ref is not None:
                require(np.array_equal(voice, ref.read(size, dtype='float32')), '与人声参考不一致')
    return dict(chunk_sha256=chunk_hashes, frames=frames, chunks=count, max_error=error,
                source_sha256=hashes[0].hexdigest(), vocals_sha256=hashes[1].hexdigest())


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path)
    parser.add_argument('folder', type=Path)
    parser.add_argument('--reference', type=Path)
    parser.add_argument('--mac', choices=['party', 'serenade', 'queen'],
                        help='严格核对同一份 Mac 试听输入和人声，不传音频')
    args = parser.parse_args()
    result = verify(args.source, args.folder, args.reference)
    print(json.dumps(result), flush=True)
    if args.mac:
        expected = json.loads(Path(__file__).with_name('mac-v4.json').read_text())[args.mac]
        if result['source_sha256'] != expected['source_sha256']:
            parser.exit(2, '输入与 Mac 不同，请核对音源、截取范围、解码和重采样。\n')
        if result['vocals_sha256'] != expected['vocals_sha256']:
            changed = [i for i, (a, b) in enumerate(zip(result['chunk_sha256'], expected['chunks']))
                       if a != b]
            parser.exit(3, f'人声未逐采样复现，分片索引 {changed} 需要复听。\n')
        print('MAC_PCM_MATCH')
