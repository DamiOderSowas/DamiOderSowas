"""generate_effects.py - 70 FX samples (risers, impacts, downlifters, noise sweeps,
formant-synthesized vocal shots, experimental).

The "vocal shots" are NOT recordings of a person: they are produced with a
source/filter formant synthesizer (glottal pulse train + parallel formant
resonators), so no voice is cloned or sampled.
"""
from __future__ import annotations

import numpy as np

import synthlib as S

# Formant table (F1, F2, F3 Hz, bandwidths) for a neutral synthetic voice.
VOWELS = {
    "a": (800, 1150, 2900), "e": (400, 1700, 2600), "i": (300, 2200, 3000),
    "o": (450, 800, 2830), "u": (325, 700, 2530), "ae": (650, 1700, 2500),
}


def riser(rng):
    length = rng.uniform(2.0, 4.0)
    n = S.n_samples(length)
    ramp = np.linspace(0, 1, n) ** rng.uniform(1.5, 3)
    noise = S.white_noise(n, rng)
    cut = 200 + 12000 * ramp
    x = S.svf(noise, cut, res=rng.uniform(0.3, 0.7), mode="bp") * 1.5
    tone = S.supersaw(S.midi_to_hz(rng.integers(40, 52)) * 2 ** (rng.uniform(12, 36) * ramp / 12), n, voices=5, rng=rng)
    x = x + rng.uniform(0.2, 0.6) * tone
    x = x * (0.05 + ramp)
    return S.stereo_widen(x, rng, width=0.5)


def impact(rng):
    length = rng.uniform(1.5, 3.0)
    n = S.n_samples(length)
    boom = S.sine(S.pitch_sweep(n, rng.uniform(120, 300), rng.uniform(28, 45), 0.15), n) * S.exp_env(n, length * 0.3)
    crash = S.highpass(S.white_noise(n, rng), 2000) * S.exp_env(n, rng.uniform(0.2, 0.6))
    x = boom + rng.uniform(0.2, 0.6) * crash
    x = S.soft_clip(x, rng.uniform(1.5, 4))
    return S.simple_reverb(x, rng, decay_s=rng.uniform(1.5, 3.0), mix=0.35)


def downlifter(rng):
    length = rng.uniform(1.5, 3.0)
    n = S.n_samples(length)
    ramp = np.linspace(1, 0, n) ** rng.uniform(1.5, 3)
    x = S.svf(S.white_noise(n, rng), 200 + 10000 * ramp, res=0.5, mode="bp")
    x += 0.4 * S.saw(S.midi_to_hz(rng.integers(52, 64)) * 2 ** (-24 * (1 - ramp) / 12), n)
    x = x * (ramp + 0.02)
    return S.stereo_widen(x, rng, width=0.6)


def noise_sweep(rng):
    length = rng.uniform(1.0, 2.5)
    n = S.n_samples(length)
    phase = np.linspace(0, 1, n)
    shape = np.sin(np.pi * phase) ** 2
    cut = 300 + 9000 * (shape if rng.random() < 0.5 else phase)
    mode = "hp" if rng.random() < 0.5 else "lp"
    x = S.svf(S.pink_noise(n, rng) if rng.random() < 0.5 else S.white_noise(n, rng), cut, res=0.6, mode=mode)
    return S.stereo_widen(x * shape, rng, width=0.7)


def formant_voice(rng, seq, f0_contour, length):
    """seq: list of (vowel, portion) ; f0_contour: callable(t)->Hz."""
    n = S.n_samples(length)
    t = np.arange(n) / S.SR
    f0 = f0_contour(t)
    src = S.saw(f0, n) * 0.6 + 0.1 * S.white_noise(n, rng)
    src = S.lowpass(src, 5000)
    # interpolate formants along the sequence
    marks = np.cumsum([0] + [p for _, p in seq])
    marks = marks / marks[-1] * length
    fs = np.zeros((3, n))
    for k in range(3):
        pts = [VOWELS[v][k] for v, _ in seq]
        centres = [(marks[i] + marks[i + 1]) / 2 for i in range(len(seq))]
        fs[k] = np.interp(t, centres, pts)
    out = np.zeros(n)
    for k, (gain, q) in enumerate([(1.0, 0.85), (0.6, 0.9), (0.3, 0.9)]):
        out += gain * S.svf(src, fs[k], res=q, mode="bp")
    env = S.adsr(n, a=0.02, d=0.1, s=0.9, r=0.08)
    return out * env


VOCAL_SHOTS = [
    ("Hey", [("ae", 1), ("e", 1), ("i", 1)], 0.45, 210, 1.15),
    ("Oh", [("o", 2), ("u", 1)], 0.5, 180, 0.95),
    ("Ah", [("a", 3)], 0.55, 200, 1.0),
    ("Yeah", [("i", 1), ("e", 1), ("ae", 2)], 0.5, 190, 0.9),
    ("Uh", [("u", 1), ("a", 1)], 0.35, 150, 1.0),
    ("Ey", [("e", 1), ("i", 1)], 0.35, 230, 1.1),
    ("Oi", [("o", 1), ("i", 1)], 0.4, 170, 1.2),
    ("Aaah Long", [("a", 4), ("o", 1)], 1.1, 220, 0.85),
    ("Hu", [("u", 2)], 0.3, 160, 1.05),
    ("Wo", [("u", 1), ("o", 2)], 0.45, 175, 0.9),
]


def vocal(rng, spec):
    name, seq, length, f0, glide = spec
    contour = lambda t: f0 * (1 + (glide - 1) * t / length) * (1 + 0.01 * np.sin(2 * np.pi * 5.5 * t))
    x = formant_voice(rng, seq, contour, length)
    # consonant onset (aspiration) for some shots
    if name[0] in "HhY":
        k = S.n_samples(0.05)
        x[:k] += 0.3 * S.highpass(S.white_noise(k, rng), 2000) * np.linspace(1, 0.3, k)
    x = S.soft_clip(x / (np.max(np.abs(x)) + 1e-9), 1.5)
    return S.simple_reverb(x, rng, decay_s=0.8, mix=0.2), name


def experimental(rng, i):
    length = rng.uniform(0.8, 2.5)
    n = S.n_samples(length)
    kind = i % 5
    if kind == 0:   # granular stutter of an FM tone
        base = S.fm(rng.uniform(200, 800), rng.uniform(100, 900), 5, n)
        gate = (np.mod(np.arange(n), S.n_samples(rng.uniform(0.02, 0.08))) < S.n_samples(0.015)).astype(float)
        x = base * gate
    elif kind == 1:  # tape stop on a saw chord
        speed = np.linspace(1, 0, n) ** 0.7
        x = S.saw(220 * speed + 1, n) + S.saw(330 * speed + 1, n)
    elif kind == 2:  # bitcrushed noise burst sequence
        x = S.bitcrush(S.white_noise(n, rng), 3, int(rng.integers(5, 30))) * S.exp_env(n, length * 0.4)
    elif kind == 3:  # metallic resonator ping
        x = S.svf(S.white_noise(n, rng) * S.exp_env(n, 0.01), rng.uniform(300, 2000), res=0.97, mode="bp") * 20
    else:            # laser zap sequence
        x = S.sine(S.pitch_sweep(n, 6000, 80, rng.uniform(0.05, 0.3)), n) * S.exp_env(n, length * 0.3)
    x = S.soft_clip(x / (np.max(np.abs(x)) + 1e-9), 2)
    return S.stereo_widen(x, rng, width=0.5), ["stutter", "tapestop", "crush", "resonator", "zap"][kind]


def generate(col):
    for sub, count, fn in [("riser", 15, riser), ("impact", 15, impact), ("downlifter", 10, downlifter),
                           ("noise_sweep", 10, noise_sweep)]:
        label = sub.replace("_", " ").title()
        for i in range(count):
            rng, seed = col.rng(f"{sub}:{i}")
            col.add(sub, f"{label} {i + 1:02d}", fn(rng), seed, tags=["fx", sub], peak_db=-2.0, fade_out_s=0.05)
    for i, spec in enumerate(VOCAL_SHOTS):
        rng, seed = col.rng(f"vocal:{i}")
        a, name = vocal(rng, spec)
        col.add("vocal", f"Vox {name}", a, seed, tags=["fx", "vocal", "formant-synth"], peak_db=-2.0, fade_out_s=0.03)
    for i in range(10):
        rng, seed = col.rng(f"exp:{i}")
        a, k = experimental(rng, i)
        col.add("experimental", f"Exp {k.title()} {i + 1:02d}", a, seed, tags=["fx", "experimental", k],
                peak_db=-2.0, fade_out_s=0.03)
