"""跨平台分片探针。仅在此独立脚本中替代神经网络和融合估计，无需权重或歌曲。"""
import sys
import tempfile
from pathlib import Path
from unittest.mock import MagicMock, patch

import numpy as np
import soundfile as sf

from verify_v4 import verify, require


def main():
    sys.path.insert(0, str(Path(__file__).resolve().parents[2] /
                           'backend/src/main/resources/python/harmony_v4'))
    import scipy.signal
    import scipy.ndimage
    # 不导入线上模型，也不允许回退到网络下载。
    with patch.dict(sys.modules, {k: MagicMock() for k in
                                  ('torch', 'demucs', 'demucs.apply', 'demucs.pretrained')}):
        import harmony_v4 as v4
    rate = v4.RATE
    engine = v4.AdaptiveEngine(None)
    engine.mel = object()
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        src = root / 'input.wav'
        t = np.arange(90 * rate + 37, dtype=np.int32)
        pcm = np.column_stack((t % 997 - 498, t % 733 - 366)).astype('f') / 2048
        sf.write(src, pcm, rate, subtype='FLOAT')
        with patch.object(v4.base.models, 'separate', side_effect=lambda x, net: x * .75), \
             patch.object(v4.base.models, 'selective', side_effect=lambda x, *args: (x, None)), \
             patch.object(v4.base, 'recover', side_effect=lambda x, lead, aux: lead), \
             patch.object(v4.base, 'restore_chorus', side_effect=lambda x, lead, aux: lead.copy()), \
             patch.object(v4, 'separate', side_effect=lambda x, net: x * .625), \
             patch.object(v4.base, 'emit') as events:
            v4.base.run(dict(input=src, outputDir=tmp, chunkSeconds=45), engine)
        require(engine.used == 3 and events.call_args.kwargs ==
                dict(event='done', totalChunks=3, degraded=False), '复算次数或状态错误')
        for stem in ('vocals', 'accompaniment'):
            for path in list(root.glob(stem + '*.wav')):
                path.rename(root / path.name.replace(stem, stem + '-v4', 1))
        result = verify(src, root)
        print(result)
        require(result['vocals_sha256'] == '83b375d2a023d9298de0cfc6a32bc438fdc6fc171141d9192bbe4fc2df5c4deb', '分片探针与 Mac 不同')


if __name__ == '__main__':
    main()
