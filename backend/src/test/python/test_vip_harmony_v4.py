import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import numpy as np
import soundfile as sf
import torch

import engine as worker
import gpu_budget
import harmony_v4 as v4
from fusion import recover, restore_chorus
from models import RATE as R, selective, separate


class HarmonyV4BaseTest(unittest.TestCase):
    def test_standalone_chorus(self):
        x = np.full((2 * R, 2), .25, 'f')
        silent = np.zeros_like(x)
        np.testing.assert_array_equal(restore_chorus(x, silent, x), x)
        np.testing.assert_array_equal(restore_chorus(x, x, silent), x)
        np.testing.assert_array_equal(restore_chorus(x, silent, x * .01), silent)

    def test_skip_and_boundaries(self):
        x = np.zeros((700000, 2), 'f')
        x[344000] = .1
        y, stats = selective(x, x, lambda z: z)
        self.assertEqual(stats, [2, 3])
        np.testing.assert_array_equal(y, x)
        np.testing.assert_allclose(separate(x, lambda z: z), x)
        np.testing.assert_array_equal(recover(x, x, x), x)

    def test_errors(self):
        x = np.zeros((8000, 2), 'f')
        with self.assertRaises(ValueError):
            recover(x, x[:-1], x)
        x[0] = np.nan
        with self.assertRaises(ValueError):
            worker.Engine(None)(x)

    def test_float_chunks_match_complete_tracks(self):
        with tempfile.TemporaryDirectory() as root:
            p = Path(root)
            x = np.random.default_rng(0).normal(size=(R * 20 + 5, 2)).astype('f')
            sf.write(p / 'input.wav', x, R, subtype='FLOAT')
            job = dict(input=p / 'input.wav', outputDir=p, chunkSeconds=10)
            with patch.object(worker, 'emit') as send:
                worker.run(job, lambda a: a * .75)
                self.assertEqual([c.kwargs['event'] for c in send.call_args_list],
                                 ['start', 'chunk', 'chunk', 'chunk', 'done'])
            for stem, scale in [('vocals', .75), ('accompaniment', .25)]:
                full, rate = sf.read(p / (stem + '.wav'), dtype='float32')
                self.assertEqual(rate, R)
                parts = [sf.read(f, dtype='float32')[0] for f in sorted(p.glob(stem + '-*.wav'))]
                np.testing.assert_array_equal(full, np.concatenate(parts))
                np.testing.assert_allclose(full, x * scale, atol=5e-7)


class HarmonyV4Test(unittest.TestCase):
    def test_short_phrase_protected(self):
        v = np.full((20 * R, 2), .2, 'f')
        d = np.zeros_like(v)
        self.assertEqual(v4.candidates(v, d, 0, 0, len(v)), [12 * R, 16 * R, 20 * R])
        d[14 * R:15 * R] = .1
        self.assertFalse(v4.candidates(v, d, 0, 0, len(v)))

    def test_long_phrase_local_protection_and_global_grid(self):
        v = np.full((49 * R, 2), .1, 'f')
        d = np.zeros_like(v)
        d[24 * R:25 * R] = .05
        ends = v4.candidates(v, d, 43 * R, 5 * R // 2, 47 * R)
        self.assertTrue(ends)
        for end in ends:
            self.assertEqual((43 * R + end) % v4.STEP, 0)
            self.assertTrue(end <= 16 * R or end >= 37 * R)
            self.assertLessEqual(end, 47 * R)

    def test_no_antiphase_or_dropout(self):
        x = np.full((v4.STEP, 2), .2, 'f')
        for alt in [-x, x * 0., x * 3.]:
            np.testing.assert_array_equal(v4.correction(x, alt), 0.)

    def test_silent_tail_and_reset(self):
        engine = v4.AdaptiveEngine(None)
        x = np.zeros((531, 2), 'f')
        engine.used = 4
        np.testing.assert_array_equal(engine.process_block(x, 0, 0, len(x), 0), x)
        self.assertEqual(engine.used, 0)
        self.assertIsNone(engine.mel)

    def test_budget_and_invalid_retry(self):
        engine = v4.AdaptiveEngine(None)
        engine.mel = object()
        x = np.full((20 * R, 2), .2, 'f')
        with patch.object(v4.base.models, 'separate', return_value=x), \
             patch.object(v4.base.models, 'selective', return_value=(x, None)), \
             patch.object(v4.base, 'recover', return_value=x), \
             patch.object(v4, 'separate', return_value=np.full((v4.CONTEXT, 2), np.nan)) as retry:
            y = engine.process_block(x, 0, 0, len(x), 0)
            retry.assert_not_called()
            np.testing.assert_array_equal(y, x)
            y = engine.process_block(x, 0, 0, len(x) - 2 * R, 0)
            self.assertEqual(retry.call_count, 1)
            self.assertTrue(engine.degraded)
            engine.process_block(x, 0, 0, len(x), 0)
            self.assertFalse(engine.degraded)
            np.testing.assert_array_equal(y, x)

    def test_streaming_context_and_budget_reset(self):
        engine = v4.AdaptiveEngine(None)
        engine.mel = object()
        x = np.full((49 * R, 2), .2, 'f')
        # 同一进程复用两次，末片不应更改前面已发布的分片。
        with patch.object(v4.base.models, 'separate', side_effect=lambda z, net: z), \
             patch.object(v4.base.models, 'selective', side_effect=lambda z, *args: (z, None)), \
             patch.object(v4.base, 'recover', side_effect=lambda z, *args: z), \
             patch.object(v4.base, 'restore_chorus', side_effect=lambda z, *args: z.copy()), \
             patch.object(v4, 'separate', side_effect=lambda z, net: z * .9):
            first = engine.process_block(x[:47 * R], 0, 0, 45 * R, R // 2)
            self.assertEqual(engine.used, 2)
            self.assertTrue(np.any(first[:45 * R] != x[:45 * R]))
            np.testing.assert_array_equal(first[45 * R:], x[45 * R:47 * R])
            second = engine.process_block(x, 45 * R, 2 * R, 45 * R, R // 2)
            self.assertEqual(engine.used, 3)
            np.testing.assert_array_equal(second[:5 * R // 2], x[:5 * R // 2])
            np.testing.assert_array_equal(second[47 * R:], x[47 * R:])
            again = engine.process_block(x[:47 * R], 0, 0, 45 * R, R // 2)
            np.testing.assert_array_equal(first, again)
            self.assertEqual(engine.used, 2)

    def test_v4_protocol_and_partial_tail(self):
        with tempfile.TemporaryDirectory() as folder:
            src = Path(folder) / 'input.wav'
            sf.write(src, np.zeros((10 * R + 37, 2), 'f'), R, subtype='FLOAT')
            engine = v4.AdaptiveEngine(None)
            with patch.object(v4.base, 'emit') as send:
                v4.base.run(dict(input=src, outputDir=folder, chunkSeconds=10), engine)
            events = [call.kwargs for call in send.call_args_list]
            self.assertEqual(events[0]['revision'], 'harmony-v4-r2')
            self.assertEqual(events[0]['device'], 'cpu')
            self.assertEqual(events[-1], dict(event='done', totalChunks=2, degraded=False))
            self.assertEqual(sf.info(Path(folder) / 'vocals-001.wav').frames, 37)
            self.assertIsNone(engine.mel)

    def test_skip_ranking_under_budget(self):
        engine = v4.AdaptiveEngine(None)
        engine.mel = object()
        x = np.full((15 * R, 2), .2, 'f')
        with patch.object(v4.base.models, 'separate', return_value=x), \
             patch.object(v4.base.models, 'selective', return_value=(x, None)), \
             patch.object(v4.base, 'recover', return_value=x), \
             patch.object(v4, 'score') as rank, \
             patch.object(v4, 'separate', side_effect=lambda z, net: z):
            y = engine.process_block(x, 0, 0, 13 * R, 0)
            rank.assert_not_called()
            self.assertEqual(engine.used, 1)
            np.testing.assert_array_equal(y, x)


class GpuBudgetTest(unittest.TestCase):
    def test_explicit_cpu(self):
        self.assertEqual(gpu_budget.select_device('cpu'), 'cpu')

    def test_gpu_reservation_and_fallback(self):
        with tempfile.TemporaryDirectory() as folder:
            with patch.object(gpu_budget, 'GPU_DIR', Path(folder)), \
                 patch.object(gpu_budget, 'GPU_MAX_WORKERS', 1), \
                 patch.object(gpu_budget, 'GPU_WAIT_SECONDS', 0), \
                 patch.object(gpu_budget, '_free_vram_mib', return_value=6000), \
                 patch.object(torch.version, 'cuda', '13.0'), \
                 patch.object(torch.cuda, 'is_available', return_value=True):
                self.assertEqual(gpu_budget.select_device('auto'), 'cuda')
                self.assertTrue(list(Path(folder).glob('*.resv')))
                self.assertEqual(gpu_budget.select_device('auto'), 'cpu')
                gpu_budget.release()
                self.assertFalse(list(Path(folder).glob('*.resv')))

    def test_insufficient_vram_falls_back_to_cpu(self):
        with tempfile.TemporaryDirectory() as folder:
            with patch.object(gpu_budget, 'GPU_DIR', Path(folder)), \
                 patch.object(gpu_budget, '_free_vram_mib', return_value=1024), \
                 patch.object(torch.version, 'cuda', '13.0'):
                self.assertEqual(gpu_budget.select_device('auto'), 'cpu')
