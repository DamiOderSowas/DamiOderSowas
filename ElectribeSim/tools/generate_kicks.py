"""
generate_kicks.py - layered kick synthesis (160 kicks).

The parameter model of `render_kick` is identical to the one used by the app's
Kick Designer (audio-engine/src/kick/KickDesigner.cpp) so that factory kicks and
Kick Designer presets share one vocabulary.

Layers: transient (click) | punch | body | distortion | tail.
"""
from __future__ import annotations

import numpy as np

import synthlib as S

DEFAULT_KICK = {
    "length": 0.6,          # s
    "start_freq": 600.0,    # Hz, pitch envelope start
    "end_freq": 52.0,       # Hz, pitch envelope end
    "pitch_decay": 0.035,   # s
    "pitch_curve": 1.0,     # >1 = faster initial drop
    "attack": 0.5,          # ms
    "click": 0.4,           # 0..1 transient layer
    "click_tone": 3500.0,   # Hz, transient band centre
    "punch": 0.6,           # 0..1 punch layer (2nd harmonic burst)
    "body": 1.0,            # 0..1 body layer level
    "body_decay": 0.25,     # s
    "tail": 0.0,            # 0..1 tail layer level
    "tail_pitch": 50.0,     # Hz
    "tail_length": 0.35,    # s
    "tail_delay": 0.04,     # s
    "distortion": 0.0,      # 0..1 distortion layer amount
    "saturation": 0.2,      # 0..1 harmonic saturation
    "drive": 2.0,           # input gain into clipper
    "hard_clip": 0.0,       # 0..1 hard clip mix
    "soft_clip": 0.5,       # 0..1 soft clip mix
    "fold": 0.0,            # 0..1 wave folder mix
    "compression": 0.3,     # 0..1
    "eq_low": 0.0,          # dB @ 80 Hz peak
    "eq_mid": 0.0,          # dB @ 900 Hz peak
    "eq_high": 0.0,         # dB @ 4 kHz peak
    "bass_boost": 0.0,      # dB low shelf @ 60 Hz
    "lowpass": 16000.0,     # Hz final tone
    "stereo_width": 0.0,    # 0..1
    "volume": 0.0,          # dB
}


def render_kick(p: dict, rng: np.random.Generator) -> np.ndarray:
    q = dict(DEFAULT_KICK)
    q.update(p)
    p = q
    n = S.n_samples(p["length"])
    t = np.arange(n) / S.SR
    f = S.pitch_sweep(n, p["start_freq"], p["end_freq"], p["pitch_decay"], p["pitch_curve"])

    # body: pitch-swept sine
    body = S.sine(f, n) * S.exp_env(n, p["body_decay"])
    # punch: short burst one octave up, gives the "tok"
    punch = S.triangle(f * 2.0, n) * S.exp_env(n, 0.018)
    # transient: band-passed noise + tiny square blip
    click_len = S.n_samples(0.006)
    noise = S.white_noise(n, rng) * S.exp_env(n, 0.0025)
    click = S.bandpass(noise, p["click_tone"] * 0.5, min(p["click_tone"] * 2.5, 18000.0))
    blip = np.zeros(n)
    blip[:click_len] = S.square(p["start_freq"] * 2.0, click_len)[:click_len] * np.linspace(1, 0, click_len)
    click = click * 3.0 + 0.5 * blip
    # tail: separate low tone that blooms after the hit (hardtekk "rumble" tail)
    tail = np.zeros(n)
    td = min(S.n_samples(p["tail_delay"]), n - 1)
    tn = n - td
    if p["tail"] > 0 and tn > 1:
        tf = S.pitch_sweep(tn, p["tail_pitch"] * 1.25, p["tail_pitch"], 0.05)
        tenv = S.adsr(tn, a=0.012, d=p["tail_length"] * 0.5, s=0.7, r=p["tail_length"] * 0.5,
                      gate_s=p["tail_length"] * 0.6)
        tl = (S.sine(tf, tn) + 0.25 * S.triangle(tf, tn)) * tenv
        tail[td:] = tl
    # distortion layer: body+tail pushed through a folder/clipper chain
    dist_src = body + tail
    dist = S.foldback(S.soft_clip(dist_src, 3.0 + 6.0 * p["drive"] / 10.0), 1.0, 0.7)
    dist = S.lowpass(dist, 7000)

    mix = (p["body"] * body + p["punch"] * punch * 0.8 + p["click"] * click * 0.35 +
           p["tail"] * tail + p["distortion"] * dist * 0.8)
    # attack ramp (de-click / soft attack)
    an = S.n_samples(p["attack"] / 1000.0)
    if an > 1:
        mix[:an] *= np.linspace(0.0, 1.0, an)

    # saturation + clipping stage.  Gain staging is referenced to the body/tail
    # (everything after the first 25 ms) so the transient is driven into the
    # clipper and the tail stays loud - the typical "fat" hardtekk kick.
    ref_start = min(S.n_samples(0.025), n - 1)
    ref = np.max(np.abs(mix[ref_start:])) + 1e-9
    mix = np.clip(mix / ref, -3.0, 3.0)
    if p["saturation"] > 0:
        mix = (1 - p["saturation"]) * mix + p["saturation"] * S.waveshape_cheby(np.tanh(mix), 0.6)
    driven = mix * p["drive"]
    stage = (1 - p["soft_clip"] - p["hard_clip"] - p["fold"]) * np.clip(driven, -1.5, 1.5) / 1.5
    stage = stage + p["soft_clip"] * np.tanh(driven)
    stage = stage + p["hard_clip"] * np.clip(driven, -0.8, 0.8) / 0.8
    if p["fold"] > 0:
        stage = stage + p["fold"] * S.foldback(driven, 1.0, 0.8)
    x = stage

    # EQ
    if p["bass_boost"]:
        x = S.low_shelf(x, 60.0, p["bass_boost"])
    if p["eq_low"]:
        x = S.biquad_peak(x, 80.0, p["eq_low"], 0.9)
    if p["eq_mid"]:
        x = S.biquad_peak(x, 900.0, p["eq_mid"], 0.8)
    if p["eq_high"]:
        x = S.biquad_peak(x, 4000.0, p["eq_high"], 0.8)
    if p["lowpass"] < 16000:
        x = S.lowpass(x, p["lowpass"])
    # compression glues tail and transient
    if p["compression"] > 0:
        x = x / (np.max(np.abs(x)) + 1e-9)
        x = S.compress(x, threshold_db=-6 - 18 * p["compression"], ratio=2 + 8 * p["compression"],
                       attack_ms=3.0, release_ms=80.0)
    # output limiter: EQ/compression overshoot on the transient is squashed so the
    # loudness of the tail (what makes a tekk kick fat) is preserved after peak normalisation
    tail_ref = np.max(np.abs(x[ref_start:])) + 1e-9
    x = np.tanh((0.9 + 1.2 * p["compression"]) * x / tail_ref)
    # global amplitude tail-off so the kick ends cleanly at `length`
    x = x * S.adsr(n, a=0.0, d=0.01, s=1.0, r=min(0.08, p["length"] * 0.3), gate_s=p["length"] * 0.82)
    x = x * S.db(p["volume"])
    if p["stereo_width"] > 0:
        x = S.stereo_widen(x, rng, width=p["stereo_width"] * 0.5, delay_ms=8.0)
    return x


# ---------------------------------------------------------------------------- archetypes
def _u(rng, lo, hi):
    return float(rng.uniform(lo, hi))


def random_params(style: str, rng: np.random.Generator) -> dict:
    tail_pitch = _u(rng, 44, 62)
    if style == "classic_hardtekk":
        return dict(length=_u(rng, 0.45, 0.7), start_freq=_u(rng, 450, 900), end_freq=tail_pitch,
                    pitch_decay=_u(rng, 0.02, 0.045), click=_u(rng, 0.3, 0.7), punch=_u(rng, 0.5, 0.9),
                    body=1.0, body_decay=_u(rng, 0.15, 0.3), tail=_u(rng, 0.5, 0.9), tail_pitch=tail_pitch,
                    tail_length=_u(rng, 0.25, 0.45), tail_delay=_u(rng, 0.03, 0.06), distortion=_u(rng, 0.3, 0.6),
                    saturation=_u(rng, 0.2, 0.5), drive=_u(rng, 2.5, 5), soft_clip=_u(rng, 0.4, 0.8),
                    hard_clip=_u(rng, 0.0, 0.2), compression=_u(rng, 0.3, 0.6), bass_boost=_u(rng, 0, 4),
                    eq_mid=_u(rng, -2, 3), lowpass=_u(rng, 9000, 15000))
    if style == "distorted_hardtekk":
        return dict(length=_u(rng, 0.5, 0.8), start_freq=_u(rng, 500, 1100), end_freq=tail_pitch,
                    pitch_decay=_u(rng, 0.02, 0.05), click=_u(rng, 0.2, 0.6), punch=_u(rng, 0.4, 0.8),
                    body=1.0, body_decay=_u(rng, 0.2, 0.35), tail=_u(rng, 0.7, 1.0), tail_pitch=tail_pitch,
                    tail_length=_u(rng, 0.3, 0.55), tail_delay=_u(rng, 0.03, 0.07), distortion=_u(rng, 0.6, 1.0),
                    saturation=_u(rng, 0.4, 0.8), drive=_u(rng, 5, 12), soft_clip=_u(rng, 0.2, 0.5),
                    hard_clip=_u(rng, 0.2, 0.5), fold=_u(rng, 0.0, 0.25), compression=_u(rng, 0.4, 0.8),
                    eq_mid=_u(rng, 0, 5), lowpass=_u(rng, 7000, 12000))
    if style == "punchy_tekk":
        return dict(length=_u(rng, 0.3, 0.5), start_freq=_u(rng, 350, 700), end_freq=_u(rng, 50, 65),
                    pitch_decay=_u(rng, 0.015, 0.03), pitch_curve=_u(rng, 1.0, 1.6), click=_u(rng, 0.5, 0.9),
                    punch=_u(rng, 0.8, 1.0), body=1.0, body_decay=_u(rng, 0.1, 0.2), tail=_u(rng, 0.1, 0.4),
                    tail_pitch=tail_pitch, tail_length=_u(rng, 0.12, 0.25), distortion=_u(rng, 0.1, 0.35),
                    saturation=_u(rng, 0.1, 0.4), drive=_u(rng, 1.5, 3.5), soft_clip=0.7,
                    compression=_u(rng, 0.4, 0.7), eq_high=_u(rng, 0, 4))
    if style == "industrial":
        return dict(length=_u(rng, 0.4, 0.75), start_freq=_u(rng, 300, 1400), end_freq=_u(rng, 38, 55),
                    pitch_decay=_u(rng, 0.03, 0.08), click=_u(rng, 0.6, 1.0), click_tone=_u(rng, 1500, 6000),
                    punch=_u(rng, 0.3, 0.7), body=1.0, body_decay=_u(rng, 0.15, 0.4), tail=_u(rng, 0.3, 0.8),
                    tail_pitch=_u(rng, 38, 55), tail_length=_u(rng, 0.2, 0.5), distortion=_u(rng, 0.5, 1.0),
                    saturation=_u(rng, 0.5, 1.0), drive=_u(rng, 4, 14), fold=_u(rng, 0.2, 0.6),
                    soft_clip=0.2, hard_clip=_u(rng, 0.1, 0.4), compression=_u(rng, 0.5, 0.9),
                    eq_mid=_u(rng, 2, 8), lowpass=_u(rng, 5000, 10000))
    if style == "frenchcore":
        return dict(length=_u(rng, 0.25, 0.42), start_freq=_u(rng, 800, 1600), end_freq=_u(rng, 60, 80),
                    pitch_decay=_u(rng, 0.012, 0.025), pitch_curve=1.4, click=_u(rng, 0.5, 0.9),
                    punch=_u(rng, 0.7, 1.0), body=1.0, body_decay=_u(rng, 0.08, 0.15), tail=_u(rng, 0.4, 0.8),
                    tail_pitch=_u(rng, 60, 80), tail_length=_u(rng, 0.12, 0.22), tail_delay=0.025,
                    distortion=_u(rng, 0.7, 1.0), saturation=_u(rng, 0.5, 0.9), drive=_u(rng, 8, 16),
                    hard_clip=_u(rng, 0.4, 0.7), soft_clip=0.2, fold=_u(rng, 0.0, 0.3),
                    compression=_u(rng, 0.6, 0.9), eq_mid=_u(rng, 3, 8), eq_high=_u(rng, 0, 5))
    if style == "hardcore":
        return dict(length=_u(rng, 0.35, 0.6), start_freq=_u(rng, 600, 1200), end_freq=_u(rng, 55, 75),
                    pitch_decay=_u(rng, 0.02, 0.04), click=_u(rng, 0.4, 0.8), punch=_u(rng, 0.5, 0.9),
                    body=1.0, body_decay=_u(rng, 0.15, 0.3), tail=_u(rng, 0.5, 0.9), tail_pitch=_u(rng, 55, 75),
                    tail_length=_u(rng, 0.2, 0.35), distortion=_u(rng, 0.8, 1.0), saturation=_u(rng, 0.6, 1.0),
                    drive=_u(rng, 10, 20), hard_clip=_u(rng, 0.3, 0.6), soft_clip=_u(rng, 0.2, 0.4),
                    fold=_u(rng, 0.1, 0.4), compression=_u(rng, 0.6, 1.0), eq_mid=_u(rng, 4, 9),
                    lowpass=_u(rng, 6000, 11000))
    # experimental
    return dict(length=_u(rng, 0.3, 0.9), start_freq=_u(rng, 150, 2500), end_freq=_u(rng, 30, 90),
                pitch_decay=_u(rng, 0.005, 0.15), pitch_curve=_u(rng, 0.5, 2.5), click=_u(rng, 0, 1),
                click_tone=_u(rng, 800, 9000), punch=_u(rng, 0, 1), body=_u(rng, 0.5, 1.0),
                body_decay=_u(rng, 0.05, 0.5), tail=_u(rng, 0, 1), tail_pitch=_u(rng, 30, 90),
                tail_length=_u(rng, 0.1, 0.6), tail_delay=_u(rng, 0.01, 0.1), distortion=_u(rng, 0, 1),
                saturation=_u(rng, 0, 1), drive=_u(rng, 1, 18), fold=_u(rng, 0, 0.7),
                hard_clip=_u(rng, 0, 0.5), soft_clip=_u(rng, 0, 0.5), compression=_u(rng, 0, 1),
                eq_mid=_u(rng, -6, 9), lowpass=_u(rng, 3000, 16000))


KICK_PLAN = [
    ("classic_hardtekk", "Classic Hardtekk", 50),
    ("distorted_hardtekk", "Distorted Hardtekk", 30),
    ("punchy_tekk", "Punchy Tekk", 20),
    ("industrial", "Industrial", 20),
    ("frenchcore", "Frenchcore", 15),
    ("hardcore", "Hardcore", 15),
    ("experimental", "Experimental", 10),
]


def generate(col):
    for style, label, count in KICK_PLAN:
        for i in range(count):
            rng, seed = col.rng(f"{style}:{i}")
            params = random_params(style, rng)
            audio = render_kick(params, rng)
            root = int(round(S.hz_to_midi(params.get("tail_pitch", params.get("end_freq", 50.0)))))
            col.add(style, f"{label} Kick {i + 1:02d}", audio, seed, root_note=root, pitched=False,
                    tags=["kick", style], fade_out_s=0.01)
