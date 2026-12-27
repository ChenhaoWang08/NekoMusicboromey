import unittest
from unittest.mock import patch

import numpy as np

import harmony_v4 as v4
from models import RATE as R


class HarmonyV4Test(unittest.TestCase):
    def test_short_phrase_protected(self):
        v = np.full((20*R, 2), .2, 'f')
        d = np.zeros_like(v)
        self.assertEqual(v4.candidates(v, d, 0, 0, len(v)), [12*R, 16*R, 20*R])
        d[14*R:15*R] = .1
        self.assertFalse(v4.candidates(v, d, 0, 0, len(v)))

    def test_long_phrase_local_protection_and_global_grid(self):
        v = np.full((49*R, 2), .1, 'f')
        d = np.zeros_like(v)
        d[24*R:25*R] = .05
        ends = v4.candidates(v, d, 43*R, 5*R//2, 47*R)
        self.assertTrue(ends)
        for end in ends:
            self.assertEqual((43*R + end) % v4.STEP, 0)
            self.assertTrue(end <= 16*R or end >= 37*R)
            self.assertLessEqual(end, 47*R)

    def test_no_antiphase_or_dropout(self):
        x = np.full((v4.STEP, 2), .2, 'f')
        for alt in [-x, x*0., x*3.]:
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
        x = np.full((20*R, 2), .2, 'f')
        with patch.object(v4.v3.models, 'separate', return_value=x), \
             patch.object(v4.v3.models, 'selective', return_value=(x, None)), \
             patch.object(v4.v3, 'recover', return_value=x), \
             patch.object(v4, 'separate', return_value=np.full((v4.CONTEXT, 2), np.nan)) as retry:
            y = engine.process_block(x, 0, 0, len(x), 0)
            retry.assert_not_called()
            np.testing.assert_array_equal(y, x)
            y = engine.process_block(x, 0, 0, len(x) - 2*R, 0)
            self.assertEqual(retry.call_count, 1)
            self.assertTrue(engine.degraded)
            engine.process_block(x, 0, 0, len(x), 0)
            self.assertFalse(engine.degraded)
            np.testing.assert_array_equal(y, x)

    def test_streaming_context_and_budget_reset(self):
        engine = v4.AdaptiveEngine(None)
        engine.mel = object()
        x = np.full((49*R, 2), .2, 'f')
        # 同一进程复用两次，末片不应更改前面已发布的分片。
        with patch.object(v4.v3.models, 'separate', side_effect=lambda z, net: z), \
             patch.object(v4.v3.models, 'selective', side_effect=lambda z, *args: (z, None)), \
             patch.object(v4.v3, 'recover', side_effect=lambda z, *args: z), \
             patch.object(v4.v3, 'restore_chorus', side_effect=lambda z, *args: z.copy()), \
             patch.object(v4, 'separate', side_effect=lambda z, net: z * .9):
            first = engine.process_block(x[:47*R], 0, 0, 45*R, R//2)
            self.assertEqual(engine.used, 2)
            self.assertTrue(np.any(first[:45*R] != x[:45*R]))
            np.testing.assert_array_equal(first[45*R:], x[45*R:47*R])
            second = engine.process_block(x, 45*R, 2*R, 45*R, R//2)
            self.assertEqual(engine.used, 3)
            np.testing.assert_array_equal(second[:5*R//2], x[:5*R//2])
            np.testing.assert_array_equal(second[47*R:], x[47*R:])
            again = engine.process_block(x[:47*R], 0, 0, 45*R, R//2)
            np.testing.assert_array_equal(first, again)
            self.assertEqual(engine.used, 2)

    def test_v4_protocol_and_partial_tail(self):
        import tempfile
        from pathlib import Path
        import soundfile as sf

        with tempfile.TemporaryDirectory() as folder:
            src = Path(folder) / 'input.wav'
            sf.write(src, np.zeros((10*R + 37, 2), 'f'), R, subtype='FLOAT')
            engine = v4.AdaptiveEngine(None)
            with patch.object(v4.v3, 'emit') as send:
                v4.v3.run(dict(input=src, outputDir=folder, chunkSeconds=10), engine)
            events = [call.kwargs for call in send.call_args_list]
            self.assertEqual(events[0]['revision'], 'harmony-v4-r2')
            self.assertEqual(events[-1], dict(event='done', totalChunks=2, degraded=False))
            self.assertEqual(sf.info(Path(folder) / 'vocals-001.wav').frames, 37)
            self.assertIsNone(engine.mel)

    def test_skip_ranking_under_budget(self):
        engine = v4.AdaptiveEngine(None)
        engine.mel = object()
        x = np.full((15*R, 2), .2, 'f')
        with patch.object(v4.v3.models, 'separate', return_value=x), \
             patch.object(v4.v3.models, 'selective', return_value=(x, None)), \
             patch.object(v4.v3, 'recover', return_value=x), \
             patch.object(v4, 'score') as rank, \
             patch.object(v4, 'separate', side_effect=lambda z, net: z):
            y = engine.process_block(x, 0, 0, 13*R, 0)
            rank.assert_not_called()
            self.assertEqual(engine.used, 1)
            np.testing.assert_array_equal(y, x)
