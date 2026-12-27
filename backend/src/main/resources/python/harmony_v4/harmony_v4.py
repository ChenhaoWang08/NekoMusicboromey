"""Harmony V4：按片选择短上下文重估主唱，复用常驻推理与分轨协议。"""
import sys

import numpy as np
from scipy.ndimage import maximum_filter1d, uniform_filter1d

import engine as base
from models import RATE, separate

STEP = 4 * RATE
# 额外 941 帧保留试听基准的窗口对齐。
CONTEXT = 10 * RATE + 941
HOP = RATE // 5


def energy(x):
    frames = len(x) // HOP
    return np.sqrt(np.mean(x[:frames * HOP].reshape(frames, HOP * 2) ** 2, axis=1))


def candidates(voice, delta, origin, left, right):
    level = energy(voice)
    active = level > 10 ** (-52 / 20)
    indices = np.flatnonzero(active)
    if not len(indices):
        return []
    added = active & (energy(delta) > np.maximum(.004, .04 * level))
    protected = maximum_filter1d(added.astype('u1'), 81) > 0
    # 间隔至少 1.2 秒才分句。短句整句保护，长句只保护恢复点附近。
    for group in np.split(indices, np.where(np.diff(indices) > 6)[0] + 1):
        if group[-1] - group[0] < 160 and added[group].any():
            protected[group[0]:group[-1] + 1] = True
    ends = []
    first = max(CONTEXT, left + STEP)
    first += -(origin + first) % STEP
    for end in range(first, right + 1, STEP):
        region = slice((end - STEP) // HOP, end // HOP)
        if active[region].mean() >= .85 and not protected[region].any():
            ends.append(end)
    return ends


def score(x, lead, aux):
    # 40 ms 帧的正向频谱变化、归一化熵及两模型分歧。
    frames = x.mean(axis=1).reshape(-1, RATE // 25)
    spectrum = np.abs(np.fft.rfft(frames * np.hanning(frames.shape[1])))[:, 2:360]
    p = spectrum / (spectrum.sum(1, keepdims=True) + 1e-8)
    flux = np.maximum(0, np.diff(p, axis=0)).sum(1).mean()
    entropy = -(p * np.log(p + 1e-12)).sum(1).mean() / np.log(p.shape[1])
    diff = 0.
    if aux.any():
        diff = np.sqrt(np.mean((lead - aux)**2) / (np.mean(lead*lead + aux*aux) + 1e-9))
    return float(flux + .35 * entropy + .45 * min(1, diff))


def ramp(x, lo, hi):
    t = np.clip((x - lo) / (hi - lo), 0., 1.)
    return t*t*(3 - 2*t)


def power(x):
    return uniform_filter1d(np.mean(x.astype('d')**2, axis=1), RATE // 10).clip(0)


def correction(old, alt):
    # 双声道共用同一权重。相位不一致、能量骤降或异常增益时回退。
    po, pa = power(old), power(alt)
    rho = (power(old + alt) - po - pa) / (2 * np.sqrt(po*pa + 1e-22))
    ratio = pa / (po + 1e-12)
    w = ramp(rho, .65, .92) * ramp(ratio, .21, .60) * (1 - ramp(ratio, 1.03, 1.5))
    w = uniform_filter1d(w, RATE // 20)
    blended = old + (alt - old) * w.astype('f')[:, None]
    fade = np.ones(STEP, 'f')
    n = round(.035 * RATE)
    fade[:n] = np.sin(np.linspace(0, np.pi/2, n))**2
    fade[-n:] = np.cos(np.linspace(0, np.pi/2, n))**2
    return fade[:, None] * (blended - old)


class AdaptiveEngine(base.Engine):
    revision = 'harmony-v4-r2'
    degraded = False
    limit = 0

    def process_block(self, x, start, offset, length, fade):
        if start == 0:
            self.used = 0
            self.degraded = False
        self.origin = start - offset
        self.left = offset + (fade if start else 0)
        self.right = offset + length
        self.limit = min(3, int(np.ceil((start + length) / (32 * RATE))) - self.used)
        # 单片已具备完整上下文，保留原试听结果，避免无谓复算。
        if start == 0 and length == len(x):
            self.limit = 0
        return self(x)

    def combine(self, x, lead, aux):
        if not self.limit:
            return super().combine(x, lead, aux)
        baseline = base.recover(x, lead, aux)
        voice = base.restore_chorus(x, baseline, aux)
        ends = candidates(voice, voice - baseline, self.origin, self.left, self.right)

        def rank(end):
            s = slice(end - STEP, end)
            return score(x[s], lead[s], aux[s])

        # 预算充足时排序不影响互不相交的窗口，跳过 FFT 和模型分歧计算。
        if len(ends) > self.limit:
            ends = sorted(ends, key=rank, reverse=True)[:self.limit]
        for end in ends:
            self.used += 1
            try:
                alt = separate(x[end - CONTEXT:end], self.mel)
                if alt.shape != (CONTEXT, 2) or not np.isfinite(alt).all():
                    raise ValueError('invalid estimate')
                region = slice(end - STEP, end)
                change = correction(lead[region], alt[-STEP:])
                if not np.isfinite(change).all():
                    raise ValueError('invalid correction')
                voice[region] += change
            except (ValueError, RuntimeError, FloatingPointError) as error:
                self.degraded = True
                print('短窗口复算失败，保留原结果', type(error).__name__, file=sys.stderr)
        return voice


if __name__ == '__main__':
    base.main(AdaptiveEngine)
