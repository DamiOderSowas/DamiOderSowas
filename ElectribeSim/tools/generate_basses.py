"""generate_basses.py - 80 bass samples (reverse, rumble, distorted, sub, acid)."""
from __future__ import annotations

import numpy as np

import synthlib as S
from generate_kicks import render_kick

ROOTS = [33, 34, 35, 36, 37, 38, 39, 40, 41, 42, 43, 44]  # A1..G#2 MIDI notes
NOTE_NAMES = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]


def note_name(m):
    return f"{NOTE_NAMES[m % 12]}{m // 12 - 1}"


def reverse_bass(rng, root, bpm):
    """Classic hard-dance off-beat 'reverse bass': a distorted decaying tone, reversed."""
    length = 60.0 / bpm / 2.0  # one 1/8 note
    n = S.n_samples(length)
    f = S.midi_to_hz(root)
    tone = S.sine(f, n) + 0.3 * S.sine(2 * f, n) + 0.15 * S.saw(f, n)
    env = S.exp_env(n, length * rng.uniform(0.25, 0.45))
    x = S.soft_clip(tone * env, rng.uniform(2, 6))
    x = S.lowpass(x, rng.uniform(900, 2500))
    x = x[::-1].copy()
    x = S.fade(x, 0.002, 0.004)
    return x


def rumble_bass(rng, root, bpm):
    """Kick tail through reverb + distortion + lowpass -> rolling rumble, one beat long."""
    length = 60.0 / bpm
    k = render_kick(dict(length=length, start_freq=300, end_freq=S.midi_to_hz(root), tail=0.8,
                         tail_pitch=S.midi_to_hz(root), tail_length=length * 0.6, distortion=0.4,
                         click=0.0, punch=0.2, drive=3.0), rng)
    w = S.simple_reverb(k, rng, decay_s=rng.uniform(0.6, 1.2), mix=0.6)[:, 0]
    w = S.soft_clip(w / (np.max(np.abs(w)) + 1e-9), rng.uniform(3, 8))
    w = S.lowpass(w, rng.uniform(180, 320), order=4)
    w = S.highpass(w, 30)
    n = S.n_samples(length)
    w = w[:n]
    # duck the first part (sidechain feel)
    duck = np.clip(np.linspace(0, 1.6, n), 0, 1) ** 2
    return w * duck


def distorted_bass(rng, root):
    length = rng.uniform(0.35, 0.7)
    n = S.n_samples(length)
    f = S.midi_to_hz(root)
    osc = 0.6 * S.saw(f * 2 ** (rng.uniform(-8, 8) / 1200), n) + 0.6 * S.square(f, n, pw=rng.uniform(0.3, 0.5))
    osc += 0.5 * S.sine(f / 2, n)
    cutoff = S.pitch_sweep(n, rng.uniform(2500, 6000), rng.uniform(250, 700), rng.uniform(0.05, 0.2))
    x = S.svf(osc, cutoff, res=rng.uniform(0.2, 0.6), mode="lp")
    x = S.foldback(x / (np.max(np.abs(x)) + 1e-9), rng.uniform(1.5, 3.5), 0.7)
    x = S.soft_clip(x, rng.uniform(2, 5))
    x = x * S.adsr(n, a=0.002, d=0.15, s=0.6, r=0.08)
    return S.highpass(x, 35)


def sub_bass(rng, root):
    length = rng.uniform(0.6, 1.2)
    n = S.n_samples(length)
    f = S.midi_to_hz(root)
    x = S.sine(f, n) + rng.uniform(0.0, 0.2) * S.triangle(f, n)
    x = S.soft_clip(x, rng.uniform(1.0, 1.8))
    return x * S.adsr(n, a=0.004, d=0.2, s=0.85, r=0.12)


def acid_bass(rng, root):
    length = rng.uniform(0.25, 0.5)
    n = S.n_samples(length)
    f = S.midi_to_hz(root + 12)
    osc = S.saw(f, n) if rng.random() < 0.6 else S.square(f, n)
    env_amt = rng.uniform(1500, 5000)
    cutoff = 200 + env_amt * S.exp_env(n, rng.uniform(0.06, 0.18))
    x = S.moog_ladder(osc * 0.8, cutoff, res=rng.uniform(0.6, 0.9), drive=rng.uniform(1.2, 2.5))
    x = S.soft_clip(x / (np.max(np.abs(x)) + 1e-9), rng.uniform(1.5, 4))
    return x * S.adsr(n, a=0.002, d=0.1, s=0.7, r=0.05)


def generate(col):
    bpms = [150, 160, 170, 175, 180, 190]
    plan = [("reverse", 20), ("rumble", 20), ("distorted", 20), ("sub", 10), ("acid", 10)]
    for sub, count in plan:
        for i in range(count):
            rng, seed = col.rng(f"{sub}:{i}")
            root = ROOTS[(i * 5) % len(ROOTS)]
            bpm = None
            if sub == "reverse":
                bpm = float(bpms[i % len(bpms)])
                a = reverse_bass(rng, root, bpm)
                name = f"Reverse Bass {note_name(root)} {int(bpm)}"
            elif sub == "rumble":
                bpm = float(bpms[i % len(bpms)])
                a = rumble_bass(rng, root, bpm)
                name = f"Rumble Bass {note_name(root)} {int(bpm)}"
            elif sub == "distorted":
                a = distorted_bass(rng, root)
                name = f"Distorted Bass {note_name(root)} {i + 1:02d}"
            elif sub == "sub":
                a = sub_bass(rng, root)
                name = f"Sub Bass {note_name(root)}"
            else:
                a = acid_bass(rng, root)
                name = f"Acid Bass {note_name(root + 12)} {i + 1:02d}"
                root = root + 12
            col.add(sub, name, a, seed, root_note=root, pitched=True, bpm=bpm, tags=["bass", sub],
                    fade_out_s=0.004 if sub == "reverse" else 0.01)
