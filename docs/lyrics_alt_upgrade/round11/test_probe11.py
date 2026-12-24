from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import numpy as np
from scipy.io import wavfile
import alt11
import probe4060 as p

class TestProbe(unittest.TestCase):
    def test_na(self):
        samples=p.parse('1432,8192,N/A,[N/A]\nnoise\nnan,0,18,3\n')
        self.assertEqual(p.summary(samples),dict(measured=True,samples=1,total_mib=8192,
            peak_mib=1432,mean_gpu_percent=None,mean_board_w=None))
        self.assertFalse(p.summary([])['measured'])

    def test_stats(self):
        data=p.parse('256,8188,4,3.2\n512,8188,40,10.5\n')
        self.assertEqual((p.summary(data)['peak_mib'],p.summary(data)['mean_gpu_percent']),(512,22))

    def test_ref(self):
        r=p.score('我唱 hello world','我唱 hello word','mix')
        self.assertEqual((r['s'],r['d'],r['i'],r['n']),(1,0,0,4))
        with self.assertRaises(ValueError):
            p.score('','','en')

    def test_self_contained_audio(self):
        with tempfile.TemporaryDirectory() as directory:
            path=Path(directory)/'private.wav'
            wavfile.write(path,16000,np.zeros(16000,dtype=np.int16))
            self.assertEqual(alt11.audio(path)[1].size,16000)
            manifest=path.with_suffix('.ffconcat')
            manifest.write_text('ffconcat version 1.0\nfile private.wav\n')
            with self.assertRaises(subprocess.CalledProcessError):
                alt11.audio(manifest)

    def test_private_error(self):
        with tempfile.TemporaryDirectory() as directory:
            a=type('Args',(),dict(audio='private-input',root=Path(directory)/'new',
                    model_dir='private-model',precision='mlx4',mode='off',backend='mlx'))()
            with patch.object(subprocess,'run',return_value=subprocess.CompletedProcess([],4)):
                with self.assertRaises(RuntimeError) as e:
                    p.smoke11.run(a)
            self.assertNotIn('private',str(e.exception))

if __name__=='__main__':
    unittest.main()
