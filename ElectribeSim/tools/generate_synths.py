"""generate_synths.py - 100 synth samples (screech, acid, stab, industrial, lead, atmosphere)."""
from __future__ import annotations

import numpy as np

import synthlib as S
from generate_basses import note_name

MINOR_CHORDS = [[0, 3, 7], [0, 3, 7, 10], [0, 3, 7, 12], [0, 5, 7], [0, 3, 7, 14]]


def screech(rng, root):
    """Hardtekk screech: high-index FM + fast pitch LFO + bandpass + distortion."""
    length = rng.uniform(0.5, 1.2)
    n = S.n_samples(length)
    f = S.midi_to_hz(root)
    lfo = np.sin(2 * np.pi * rng.uniform(5, 14) * np.arange(n) / S.SR)
    bend = 2 ** ((rng.uniform(0, 12) * S.exp_env(n, rng.uniform(0.05, 0.3)) + 0.4 * lfo) / 12)
    idx = rng.uniform(3, 10) * (0.6 + 0.4 * lfo)
    x = S.fm(f * bend, f * rng.choice([1.0, 1.5, 2.0, 3.01]) * bend, idx, n, feedback=rng.uniform(0, 1.2))
    x += 0.5 * S.saw(f * bend * 1.005, n)
    x = S.bandpass(x, rng.uniform(600, 1500), rng.uniform(4000, 9000))
    x = S.hard_clip(S.soft_clip(x, rng.uniform(3, 7)), 1.3)
    return x * S.adsr(n, a=0.005, d=0.2, s=0.8, r=0.1)


def acid(rng, root):
    length = rng.uniform(0.25, 0.6)
    n = S.n_samples(length)
    f = S.midi_to_hz(root)
    slide = 2 ** (rng.choice([0, 0, 12, -12, 7]) * (1 - S.exp_env(n, 0.05)) / 12) if rng.random() < 0.3 else 1.0
    osc = S.saw(f * slide, n) if rng.random() < 0.6 else S.square(f * slide, n)
    accent = rng.random() < 0.5
    cutoff = rng.uniform(250, 600) + rng.uniform(2000, 6000 if accent else 3500) * S.exp_env(n, rng.uniform(0.05, 0.2))
    x = S.moog_ladder(osc * 0.8, cutoff, res=rng.uniform(0.7, 0.93), drive=rng.uniform(1.5, 3))
    x = S.soft_clip(x / (np.max(np.abs(x)) + 1e-9), rng.uniform(1.5, 4))
    return x * S.adsr(n, a=0.002, d=0.12, s=0.75, r=0.05)


def stab(rng, root):
    length = rng.uniform(0.25, 0.6)
    n = S.n_samples(length)
    chord = MINOR_CHORDS[int(rng.integers(len(MINOR_CHORDS)))]
    x = np.zeros(n)
    for iv in chord:
        x += S.supersaw(S.midi_to_hz(root + iv), n, voices=5, detune=rng.uniform(0.15, 0.4), rng=rng)
    cutoff = 800 + rng.uniform(3000, 9000) * S.exp_env(n, rng.uniform(0.05, 0.2))
    x = S.svf(x / len(chord), cutoff, res=rng.uniform(0.1, 0.5))
    x = S.soft_clip(x, rng.uniform(1.5, 3))
    x = x * S.adsr(n, a=0.002, d=0.1, s=0.5, r=0.12)
    return S.stereo_widen(x, rng, width=0.5)


def industrial(rng, root):
    length = rng.uniform(0.4, 1.0)
    n = S.n_samples(length)
    f = S.midi_to_hz(root)
    x = S.fm(f, f * rng.uniform(1.3, 4.7), rng.uniform(4, 14) * S.exp_env(n, rng.uniform(0.1, 0.5)), n,
             feedback=rng.uniform(0.5, 2.0))
    x = S.bitcrush(x, bits=int(rng.integers(4, 9)), downsample=int(rng.integers(1, 6)))
    x = S.foldback(x, rng.uniform(1.5, 3.0), 0.6)
    x = S.biquad_peak(x, rng.uniform(400, 2500), 8, 2)
    x = S.lowpass(x, 9000)
    return x * S.adsr(n, a=0.002, d=0.2, s=0.6, r=0.1)


def lead(rng, root):
    length = rng.uniform(0.6, 1.2)
    n = S.n_samples(length)
    f = S.midi_to_hz(root)
    vib = 2 ** (0.15 * np.sin(2 * np.pi * 5.5 * np.arange(n) / S.SR) * np.clip(np.arange(n) / S.SR - 0.15, 0, 1) / 12)
    x = S.square(f * vib, n, pw=rng.uniform(0.25, 0.5)) + S.saw(f * vib * 1.004, n)
    x = S.svf(x * 0.5, rng.uniform(2500, 6000), res=0.3)
    x = S.soft_clip(x, 2)
    x = x * S.adsr(n, a=0.008, d=0.2, s=0.8, r=0.15)
    return S.stereo_widen(x, rng, width=0.4)


def atmosphere(rng, root):
    length = rng.uniform(3.0, 4.5)
    n = S.n_samples(length)
    x = np.zeros(n)
    for iv in MINOR_CHORDS[int(rng.integers(len(MINOR_CHORDS)))]:
        x += S.supersaw(S.midi_to_hz(root + iv), n, voices=5, detune=0.3, rng=rng)
    x += 0.3 * S.pink_noise(n, rng)
    lfo = 0.5 + 0.5 * np.sin(2 * np.pi * rng.uniform(0.1, 0.4) * np.arange(n) / S.SR)
    x = S.svf(x * 0.3, 400 + 2500 * lfo, res=0.4)
    x = x * S.adsr(n, a=length * 0.3, d=0.5, s=0.8, r=length * 0.3, gate_s=length * 0.65)
    return S.simple_reverb(x, rng, decay_s=2.5, mix=0.45)[: n + S.n_samples(1.0)]


def generate(col):
    plan = [("screech", 25, screech, (64, 80)), ("acid", 20, acid, (36, 52)), ("stab", 20, stab, (55, 67)),
            ("industrial", 15, industrial, (36, 60)), ("lead", 10, lead, (60, 76)),
            ("atmosphere", 10, atmosphere, (48, 60))]
    for sub, count, fn, (lo, hi) in plan:
        for i in range(count):
            rng, seed = col.rng(f"{sub}:{i}")
            root = int(rng.integers(lo, hi))
            a = fn(rng, root)
            col.add(sub, f"{sub.title()} {note_name(root)} {i + 1:02d}", a, seed, root_note=root, pitched=True,
                    tags=["synth", sub], peak_db=-1.5, fade_out_s=0.05 if sub == "atmosphere" else 0.01)
