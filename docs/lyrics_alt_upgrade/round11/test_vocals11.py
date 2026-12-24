"""仅用合成波形测试分离边界，不加载模型。"""
import json
from pathlib import Path
import unittest
from unittest.mock import patch

import numpy as np
import vocals11 as v


class PlanTests(unittest.TestCase):
    def test_budget(self):
        args = (1600000, 100001, 199999)
        exact = v.plan(*args, 132000)
        self.assertEqual((exact["begin"], exact["stop"], exact["charged"]), (84000, 216000, 132000))
        self.assertEqual(v.plan(*args, 131999)["charged"], 0)
        self.assertEqual(v.plan(500000, 100001, 199999, 500000)["charged"], 0)

    def test_bounds(self):
        for start, end, budget in [(-1, 100, 50000), (0, 0, 50000), (1, 0, 50000),
                                   (0, 500001, 50000), (True, 1, 50000), (0., 2, 50000),
                                   (0, 1, -1), (0, 1, np.inf)]:
            self.assertEqual(v.plan(500000, start, end, budget)["charged"], 0)

    def test_missing_home(self):
        with patch.dict(v.os.environ, TORCH_HOME=""):
            with self.assertRaisesRegex(RuntimeError, "TORCH_HOME"):
                v._checkpoint()

    def test_untrusted_weights(self):
        with patch.dict(v.os.environ, TORCH_HOME=str(Path.cwd())), \
                patch.object(Path, "is_file", return_value=True), \
                patch.object(Path, "stat") as stat, patch.object(Path, "open") as opened:
            stat.return_value.st_size = v.WEIGHT_SIZE
            opened.return_value.__enter__.return_value.read.return_value = b"bad"
            with self.assertRaisesRegex(RuntimeError, "摘要"):
                v._checkpoint()


class WaveTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        rng = np.random.default_rng(111)
        cls.wave = rng.standard_normal((2, 44100 * 24 + 77), dtype=np.float32) * 0.15
        cls.pcm = v._mono(cls.wave)
        cls.wave.flags.writeable = cls.pcm.flags.writeable = False

    def setUp(self):
        self.start, self.end = 90001, 110013
        mock = patch.object(v, "_infer", side_effect=lambda x, threads: x * 0.5)
        self.infer = mock.start()
        self.addCleanup(mock.stop)

    def run_clip(self, wave=None, pcm=None, budget=60000, threads=4):
        y, meta = v.separate(self.wave if wave is None else wave, self.pcm if pcm is None else pcm,
                             self.start, self.end, budget, threads=threads)
        json.dumps(meta, allow_nan=False)
        self.assertEqual(y is None, meta["status"] == "skipped")
        return y, meta

    def test_rms_edges_and_context(self):
        n = len(self.pcm)
        for self.start, self.end in [(0, 13001), (90001, 110013), (n - 10000, n)]:
            y, meta = self.run_clip()
            self.assertEqual(meta["status"], "ok")
            self.assertEqual(meta["lag"], 0)
            self.assertEqual(meta["gain"], 2.)
            np.testing.assert_array_equal(y, self.pcm[self.start:self.end])
            clip, threads = self.infer.call_args.args
            self.assertEqual(threads, 4)
            self.assertEqual((clip.shape[1] * 160 + 440) // 441, meta["charged"])
            expected = v.plan(n, self.start, self.end, 60000)
            self.assertEqual(meta["charged"], expected["charged"])

    def test_budget_no_load(self):
        self.assertEqual(self.run_clip(budget=20012)[1]["reason"], "budget")
        self.infer.assert_not_called()

    def test_bad_input_no_load(self):
        self.assertEqual(self.run_clip(wave=self.wave[0])[1]["reason"], "format")
        self.assertEqual(self.run_clip(pcm=self.pcm.astype(float))[1]["reason"], "format")
        self.assertEqual(self.run_clip(wave=self.wave[:, :-5])[1]["reason"], "length")
        self.assertEqual(self.run_clip(threads=7)[1]["reason"], "threads")
        self.assertEqual(self.run_clip(pcm=np.roll(self.pcm, 1))[1]["reason"], "phase")
        for bad in (np.inf, -np.inf, np.nan, 5.):
            wave = self.wave.copy()
            wave[0, 240000] = bad
            self.assertEqual(self.run_clip(wave=wave)[1]["reason"], "mix_range")
        self.infer.assert_not_called()

    def test_silence_dc_no_load(self):
        for pcm in (self.pcm * 1e-6, np.full_like(self.pcm, 0.04)):
            self.assertEqual(self.run_clip(pcm=pcm)[1]["reason"], "mix_quiet")
        self.infer.assert_not_called()

    def test_unsafe_stem(self):
        for reason, fake in [
            ("stem_format", lambda x, _: x[:, 1:]),
            ("stem_range", lambda x, _: x * np.nan),
            ("vocal_quiet", lambda x, _: x * 1e-5),
            ("lag", lambda x, _: np.roll(x, 441, axis=1)),
            ("gain", lambda x, _: x / 16),
        ]:
            self.infer.side_effect = fake
            _, meta = self.run_clip()
            self.assertEqual(meta["reason"], reason)
            self.assertTrue(meta["attempted"])
            self.assertGreater(meta["charged"], 0)

    def test_excess_peak(self):
        def spike(x, _):
            y = x / 6
            y[:, 60000:60004] = 2.
            return y

        self.infer.side_effect = spike
        self.assertEqual(self.run_clip()[1]["reason"], "matched_range")

    def test_oom_propagates_once(self):
        self.infer.side_effect = MemoryError
        with self.assertRaises(MemoryError):
            self.run_clip()
        self.infer.assert_called_once()


if __name__ == "__main__":
    unittest.main()
