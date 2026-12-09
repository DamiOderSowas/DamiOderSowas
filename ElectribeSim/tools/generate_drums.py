"""generate_drums.py - 90 drum & percussion samples (hats, claps, snares, rides, perc, toms)."""
from __future__ import annotations

import numpy as np

import synthlib as S

# inharmonic ratios of a classic six-oscillator metal voice
METAL_RATIOS = [1.0, 1.4471, 1.6170, 1.9265, 2.5028, 2.6637]


def metal(rng, n, base):
    x = np.zeros(n)
    for r in METAL_RATIOS:
        x += S.square(base * r * rng.uniform(0.98, 1.02), n, phase0=rng.random())
    return x / len(METAL_RATIOS)


def closed_hat(rng):
    length = rng.uniform(0.05, 0.12)
    n = S.n_samples(length + 0.02)
    m = metal(rng, n, rng.uniform(280, 420))
    noise = S.white_noise(n, rng)
    x = rng.uniform(0.3, 0.8) * m + rng.uniform(0.3, 0.8) * noise
    x = S.highpass(S.bandpass(x, 6000, 16000), rng.uniform(6000, 9000))
    x = x * S.exp_env(n, length * 0.3)
    if rng.random() < 0.4:
        x = S.soft_clip(x / (np.max(np.abs(x)) + 1e-9), 3.0)
    return x


def open_hat(rng):
    length = rng.uniform(0.25, 0.6)
    n = S.n_samples(length)
    m = metal(rng, n, rng.uniform(280, 420))
    x = 0.6 * m + 0.5 * S.white_noise(n, rng)
    x = S.highpass(S.bandpass(x, 5000, 16000), 6500)
    return x * S.adsr(n, a=0.001, d=length * 0.5, s=0.3, r=length * 0.4, gate_s=length * 0.4)


def clap(rng):
    n = S.n_samples(rng.uniform(0.3, 0.5))
    x = np.zeros(n)
    noise = S.bandpass(S.white_noise(n, rng), rng.uniform(800, 1200), rng.uniform(2200, 3500))
    offs = 0
    for _ in range(int(rng.integers(3, 5))):
        seg = S.n_samples(0.012)
        x[offs:offs + seg] += noise[offs:offs + seg] * S.exp_env(seg, 0.004)
        offs += S.n_samples(rng.uniform(0.007, 0.013))
    tail = noise[offs:] * S.exp_env(n - offs, rng.uniform(0.06, 0.14))
    x[offs:] += tail
    if rng.random() < 0.5:
        x = S.simple_reverb(x, rng, decay_s=rng.uniform(0.4, 0.9), mix=0.25)[:, 0]
    if rng.random() < 0.5:
        x = S.soft_clip(x / (np.max(np.abs(x)) + 1e-9), rng.uniform(2, 5))
    return x


def snare(rng):
    length = rng.uniform(0.2, 0.4)
    n = S.n_samples(length)
    f0 = rng.uniform(170, 260)
    tone = S.sine(S.pitch_sweep(n, f0 * 1.8, f0, 0.02), n) * S.exp_env(n, rng.uniform(0.04, 0.09))
    tone += 0.5 * S.sine(f0 * 1.6, n) * S.exp_env(n, 0.03)
    noise = S.highpass(S.white_noise(n, rng), rng.uniform(1500, 3000)) * S.exp_env(n, rng.uniform(0.06, 0.15))
    x = rng.uniform(0.6, 1.0) * tone + rng.uniform(0.6, 1.0) * noise
    if rng.random() < 0.5:
        x = S.hard_clip(x / (np.max(np.abs(x)) + 1e-9), rng.uniform(1.5, 3))
    return x


def ride(rng):
    length = rng.uniform(0.8, 1.6)
    n = S.n_samples(length)
    m = metal(rng, n, rng.uniform(380, 520))
    bell = S.fm(rng.uniform(2800, 3800), rng.uniform(4000, 6000), 2.0 * S.exp_env(n, 0.2), n)
    x = 0.6 * m + 0.4 * bell + 0.25 * S.white_noise(n, rng)
    x = S.highpass(x, 3500)
    return x * S.exp_env(n, length * 0.35)


def perc(rng, i):
    kinds = ["rim", "cowbell", "fmblip", "shaker", "clave", "metalhit", "zap", "conga", "tick", "block"]
    k = kinds[i % len(kinds)]
    if k == "rim":
        n = S.n_samples(0.08)
        x = S.bandpass(S.white_noise(n, rng), 1500, 5000) * S.exp_env(n, 0.006) + \
            S.sine(1700, n) * S.exp_env(n, 0.01)
    elif k == "cowbell":
        n = S.n_samples(0.35)
        x = S.bandpass(S.square(540, n) + S.square(800, n), 500, 3000) * S.exp_env(n, 0.09)
    elif k == "fmblip":
        n = S.n_samples(0.15)
        x = S.fm(rng.uniform(600, 1800), rng.uniform(200, 900), 6 * S.exp_env(n, 0.03), n) * S.exp_env(n, 0.04)
    elif k == "shaker":
        n = S.n_samples(0.18)
        x = S.highpass(S.white_noise(n, rng), 5000) * S.adsr(n, a=0.03, d=0.05, s=0.2, r=0.08)
    elif k == "clave":
        n = S.n_samples(0.1)
        x = S.sine(2500, n) * S.exp_env(n, 0.02)
    elif k == "metalhit":
        n = S.n_samples(0.5)
        x = S.fm(rng.uniform(300, 700), rng.uniform(450, 1500), 8 * S.exp_env(n, 0.1), n) * S.exp_env(n, 0.12)
        x = S.soft_clip(x, 3)
    elif k == "zap":
        n = S.n_samples(0.2)
        x = S.sine(S.pitch_sweep(n, 4000, 100, 0.03), n) * S.exp_env(n, 0.06)
    elif k == "conga":
        n = S.n_samples(0.3)
        x = S.sine(S.pitch_sweep(n, 420, 300, 0.02), n) * S.exp_env(n, 0.08)
    elif k == "tick":
        n = S.n_samples(0.05)
        x = S.highpass(S.white_noise(n, rng), 8000) * S.exp_env(n, 0.004)
    else:
        n = S.n_samples(0.12)
        x = S.bandpass(S.white_noise(n, rng), 700, 1300) * S.exp_env(n, 0.012) + \
            S.sine(900, n) * S.exp_env(n, 0.02)
    return x, k


def tom(rng, i):
    f0 = [80, 105, 135, 170, 220][i % 5] * rng.uniform(0.95, 1.05)
    length = rng.uniform(0.35, 0.6)
    n = S.n_samples(length)
    x = S.sine(S.pitch_sweep(n, f0 * 2.2, f0, 0.04), n) * S.exp_env(n, length * 0.3)
    x += 0.2 * S.bandpass(S.white_noise(n, rng), 1000, 6000) * S.exp_env(n, 0.01)
    return S.soft_clip(x, 1.6), f0


def generate(col):
    plan = [("closed_hat", 20, closed_hat), ("open_hat", 15, open_hat), ("clap", 15, clap),
            ("snare", 15, snare), ("ride", 10, ride)]
    for sub, count, fn in plan:
        label = sub.replace("_", " ").title()
        for i in range(count):
            rng, seed = col.rng(f"{sub}:{i}")
            col.add(sub, f"{label} {i + 1:02d}", fn(rng), seed, tags=["drum", sub], peak_db=-1.5)
    for i in range(10):
        rng, seed = col.rng(f"perc:{i}")
        a, k = perc(rng, i)
        col.add("perc", f"Perc {k.title()} {i + 1:02d}", a, seed, tags=["drum", "perc", k], peak_db=-1.5)
    for i in range(5):
        rng, seed = col.rng(f"tom:{i}")
        a, f0 = tom(rng, i)
        col.add("tom", f"Tom {i + 1:02d}", a, seed, root_note=int(round(S.hz_to_midi(f0))), pitched=True,
                tags=["drum", "tom"], peak_db=-1.5)
