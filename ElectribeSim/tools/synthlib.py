"""
synthlib.py - shared DSP building blocks for the ElectribeSim sound generation pipeline.

All sounds of the integrated soundbank are synthesized from scratch with the
functions in this module (oscillators, noise, envelopes, filters, distortion,
dynamics).  No external recordings are used, so every generated file is an
original work released under CC0 (see docs/SOUND_LICENSES.md).

Every generator receives a numpy Generator seeded deterministically, therefore
`python tools/generate_samples.py` always produces bit-identical files.
"""
from __future__ import annotations

import math

import numpy as np
from scipy import signal

SR = 44100
TWO_PI = 2.0 * np.pi


# --------------------------------------------------------------------------- time / helpers
def n_samples(seconds: float) -> int:
    return max(1, int(round(seconds * SR)))


def t_axis(seconds: float) -> np.ndarray:
    return np.arange(n_samples(seconds)) / SR


def midi_to_hz(note: float) -> float:
    return 440.0 * 2.0 ** ((note - 69.0) / 12.0)


def hz_to_midi(hz: float) -> float:
    return 69.0 + 12.0 * np.log2(hz / 440.0)


def db(x: float) -> float:
    return 10.0 ** (x / 20.0)


# --------------------------------------------------------------------------- oscillators
def phase_from_freq(freq: np.ndarray | float, n: int, phase0: float = 0.0) -> np.ndarray:
    """Integrate an (optionally time varying) frequency into a phase in cycles."""
    f = np.broadcast_to(np.asarray(freq, dtype=np.float64), (n,))
    ph = np.cumsum(f) / SR + phase0
    return ph - f[0] / SR  # start exactly at phase0


def sine(freq, n, phase0=0.0):
    return np.sin(TWO_PI * phase_from_freq(freq, n, phase0))


def _polyblep(t, dt):
    """PolyBLEP residual for band limited saw/square."""
    out = np.zeros_like(t)
    m1 = t < dt
    x = t[m1] / dt[m1]
    out[m1] = x + x - x * x - 1.0
    m2 = t > 1.0 - dt
    x = (t[m2] - 1.0) / dt[m2]
    out[m2] = x * x + x + x + 1.0
    return out


def saw(freq, n, phase0=0.0):
    f = np.broadcast_to(np.asarray(freq, dtype=np.float64), (n,))
    ph = np.mod(phase_from_freq(f, n, phase0), 1.0)
    dt = np.clip(np.abs(f) / SR, 1e-9, 0.5)
    return 2.0 * ph - 1.0 - _polyblep(ph, dt)


def square(freq, n, phase0=0.0, pw=0.5):
    f = np.broadcast_to(np.asarray(freq, dtype=np.float64), (n,))
    ph = np.mod(phase_from_freq(f, n, phase0), 1.0)
    dt = np.clip(np.abs(f) / SR, 1e-9, 0.5)
    sq = np.where(ph < pw, 1.0, -1.0)
    sq = sq + _polyblep(ph, dt) - _polyblep(np.mod(ph + (1.0 - pw), 1.0), dt)
    return sq


def triangle(freq, n, phase0=0.0):
    ph = np.mod(phase_from_freq(freq, n, phase0), 1.0)
    return 4.0 * np.abs(ph - 0.5) - 1.0


def fm(carrier_hz, mod_hz, index, n, feedback=0.0):
    """Two-operator phase modulation (DX-style "FM")."""
    mod = sine(mod_hz, n)
    if feedback:
        mod = np.sin(TWO_PI * phase_from_freq(mod_hz, n) + feedback * mod)
    idx = np.broadcast_to(np.asarray(index, dtype=np.float64), (n,))
    return np.sin(TWO_PI * phase_from_freq(carrier_hz, n) + idx * mod)


def supersaw(freq, n, voices=7, detune=0.2, rng=None):
    rng = rng or np.random.default_rng(0)
    out = np.zeros(n)
    spread = np.linspace(-1.0, 1.0, voices)
    for s in spread:
        cents = s * detune * 50.0
        out += saw(np.asarray(freq) * 2 ** (cents / 1200.0), n, rng.random())
    return out / np.sqrt(voices)


def white_noise(n, rng):
    return rng.uniform(-1.0, 1.0, n)


def pink_noise(n, rng):
    """Paul Kellet's refined pink noise filter on white noise."""
    w = rng.standard_normal(n)
    b = [0.049922035, -0.095993537, 0.050612699, -0.004408786]
    a = [1.0, -2.494956002, 2.017265875, -0.522189400]
    p = signal.lfilter(b, a, w)
    return p / (np.max(np.abs(p)) + 1e-12)


# --------------------------------------------------------------------------- envelopes
def exp_env(n, decay_s, curve=1.0):
    t = np.arange(n) / SR
    return np.exp(-t / max(decay_s, 1e-5)) ** curve


def adsr(n, a=0.005, d=0.1, s=0.7, r=0.1, gate_s=None):
    gate_n = n_samples(gate_s) if gate_s is not None else n - n_samples(r)
    gate_n = int(np.clip(gate_n, 1, n))
    env = np.zeros(n)
    an, dn = n_samples(a), n_samples(d)
    idx = np.arange(n)
    att = idx < an
    env[att] = idx[att] / max(an, 1)
    dec = (idx >= an) & (idx < gate_n)
    env[dec] = s + (1.0 - s) * np.exp(-(idx[dec] - an) / max(dn / 4.0, 1))
    rel = idx >= gate_n
    lvl = env[gate_n - 1] if gate_n > 0 else s
    env[rel] = lvl * np.exp(-(idx[rel] - gate_n) / max(n_samples(r) / 5.0, 1))
    return env


def pitch_sweep(n, f_start, f_end, decay_s, curve=1.0):
    """Exponential pitch envelope from f_start to f_end."""
    e = exp_env(n, decay_s, curve)
    return f_end + (f_start - f_end) * e


def fade(x, fade_in_s=0.0, fade_out_s=0.005):
    x = x.copy()
    n = x.shape[0]
    fi, fo = min(n_samples(fade_in_s), n), min(n_samples(fade_out_s), n)
    if fade_in_s > 0 and fi > 1:
        ramp = np.linspace(0.0, 1.0, fi)
        x[:fi] = (x[:fi].T * ramp).T
    if fo > 1:
        ramp = np.linspace(1.0, 0.0, fo)
        x[-fo:] = (x[-fo:].T * ramp).T
    return x


# --------------------------------------------------------------------------- filters
def _sos(kind, freq, q=0.707, order=2):
    freq = float(np.clip(freq, 10.0, SR * 0.45))
    if kind in ("lowpass", "highpass"):
        return signal.butter(order, freq, btype=kind, fs=SR, output="sos")
    raise ValueError(kind)


def lowpass(x, freq, order=2):
    return signal.sosfilt(_sos("lowpass", freq, order=order), x, axis=0)


def highpass(x, freq, order=2):
    return signal.sosfilt(_sos("highpass", freq, order=order), x, axis=0)


def bandpass(x, lo, hi, order=2):
    lo = float(np.clip(lo, 10.0, SR * 0.44))
    hi = float(np.clip(hi, lo + 5.0, SR * 0.45))
    sos = signal.butter(order, [lo, hi], btype="bandpass", fs=SR, output="sos")
    return signal.sosfilt(sos, x, axis=0)


def biquad_peak(x, freq, gain_db, q=1.0):
    """RBJ peaking EQ."""
    A = 10 ** (gain_db / 40.0)
    w0 = TWO_PI * freq / SR
    alpha = np.sin(w0) / (2 * q)
    b = [1 + alpha * A, -2 * np.cos(w0), 1 - alpha * A]
    a = [1 + alpha / A, -2 * np.cos(w0), 1 - alpha / A]
    return signal.lfilter(np.array(b) / a[0], np.array(a) / a[0], x, axis=0)


def low_shelf(x, freq, gain_db, s=1.0):
    A = 10 ** (gain_db / 40.0)
    w0 = TWO_PI * freq / SR
    alpha = np.sin(w0) / 2 * np.sqrt((A + 1 / A) * (1 / s - 1) + 2)
    cw = np.cos(w0)
    b = [A * ((A + 1) - (A - 1) * cw + 2 * np.sqrt(A) * alpha),
         2 * A * ((A - 1) - (A + 1) * cw),
         A * ((A + 1) - (A - 1) * cw - 2 * np.sqrt(A) * alpha)]
    a = [(A + 1) + (A - 1) * cw + 2 * np.sqrt(A) * alpha,
         -2 * ((A - 1) + (A + 1) * cw),
         (A + 1) + (A - 1) * cw - 2 * np.sqrt(A) * alpha]
    return signal.lfilter(np.array(b) / a[0], np.array(a) / a[0], x, axis=0)


def svf(x, cutoff, res=0.5, mode="lp"):
    """Time varying Chamberlin-style state variable filter (TPT form, Zavalishin).

    cutoff may be an array (per-sample Hz) which enables acid sweeps.
    res in [0, 1) -> resonance up to self oscillation edge.
    """
    n = x.shape[0]
    fc = np.broadcast_to(np.asarray(cutoff, dtype=np.float64), (n,))
    g = np.tan(np.pi * np.clip(fc, 20.0, SR * 0.45) / SR)
    k = 2.0 - 2.0 * float(np.clip(res, 0.0, 0.98))
    ic1 = ic2 = 0.0
    out = np.empty(n)
    gl = g.tolist()
    xs = x.tolist()
    for i in range(n):
        gi = gl[i]
        a1 = 1.0 / (1.0 + gi * (gi + k))
        v3 = xs[i] - ic2
        v1 = a1 * ic1 + gi * a1 * v3
        v2 = ic2 + gi * v1
        ic1 = 2.0 * v1 - ic1
        ic2 = 2.0 * v2 - ic2
        if mode == "lp":
            out[i] = v2
        elif mode == "bp":
            out[i] = v1
        elif mode == "hp":
            out[i] = xs[i] - k * v1 - v2
        else:
            out[i] = xs[i] - k * v1
    return out


def moog_ladder(x, cutoff, res=0.5, drive=1.0):
    """Simplified non-linear 4-pole ladder (Huovilainen-ish), cutoff may vary."""
    n = x.shape[0]
    fc = np.broadcast_to(np.asarray(cutoff, dtype=np.float64), (n,))
    f = np.clip(fc / SR * 1.16, 0.0, 0.95)
    o1 = o2 = o3 = o4 = 0.0
    i1 = i2 = i3 = i4 = 0.0
    out = np.empty(n)
    r = 4.0 * float(np.clip(res, 0.0, 0.95))
    xs = x.tolist()
    fl = f.tolist()
    for i in range(n):
        fi = fl[i]
        fb = r * (1.0 - 0.15 * fi * fi)
        inp = math.tanh(drive * xs[i]) - o4 * fb
        inp *= 0.35013 * fi * fi * fi * fi
        o1 = inp + 0.3 * i1 + (1 - fi) * o1
        i1 = inp
        o2 = o1 + 0.3 * i2 + (1 - fi) * o2
        i2 = o1
        o3 = o2 + 0.3 * i3 + (1 - fi) * o3
        i3 = o2
        o4 = o3 + 0.3 * i4 + (1 - fi) * o4
        i4 = o3
        o4 = math.tanh(o4)
        out[i] = o4
    return out


# --------------------------------------------------------------------------- distortion / dynamics
def soft_clip(x, drive=1.0):
    return np.tanh(drive * x) / np.tanh(drive) if drive > 0 else x


def hard_clip(x, drive=1.0, ceiling=1.0):
    return np.clip(x * drive, -ceiling, ceiling) / ceiling


def foldback(x, drive=1.0, threshold=0.6):
    y = x * drive
    for _ in range(6):
        over = np.abs(y) > threshold
        if not over.any():
            break
        y = np.where(y > threshold, 2 * threshold - y, y)
        y = np.where(y < -threshold, -2 * threshold - y, y)
    return y / threshold


def waveshape_cheby(x, amount=0.5):
    """Add 2nd/3rd harmonics with Chebyshev polynomials."""
    x = np.clip(x, -1, 1)
    t2 = 2 * x * x - 1
    t3 = 4 * x ** 3 - 3 * x
    return x + amount * (0.4 * t2 + 0.6 * t3)


def asym_saturate(x, drive=2.0, bias=0.2):
    y = np.tanh(drive * (x + bias)) - np.tanh(drive * bias)
    return y / (np.max(np.abs(y)) + 1e-12)


def bitcrush(x, bits=8, downsample=1):
    q = 2 ** (bits - 1)
    y = np.round(x * q) / q
    if downsample > 1:
        y = np.repeat(y[::downsample], downsample, axis=0)[: x.shape[0]]
    return y


def compress(x, threshold_db=-12.0, ratio=4.0, attack_ms=2.0, release_ms=60.0, makeup_db=0.0):
    """Feed-forward peak compressor (mono or stereo-linked)."""
    mono = x if x.ndim == 1 else np.max(np.abs(x), axis=1)
    lvl = np.abs(mono)
    a = np.exp(-1.0 / (SR * attack_ms / 1000.0))
    r = np.exp(-1.0 / (SR * release_ms / 1000.0))
    env = signal.lfilter([1 - r], [1, -r], lvl)  # rough release smoothing
    # attack: take faster of envelope rises
    env = np.maximum(env, signal.lfilter([1 - a], [1, -a], lvl))
    env_db = 20 * np.log10(env + 1e-9)
    over = np.maximum(env_db - threshold_db, 0.0)
    gain_db = -over * (1.0 - 1.0 / ratio) + makeup_db
    g = 10 ** (gain_db / 20.0)
    return (x.T * g).T


def transient_shape(x, attack_gain=1.5, sustain_gain=1.0, fast_ms=1.0, slow_ms=25.0):
    lvl = np.abs(x if x.ndim == 1 else np.mean(x, axis=1))
    af = np.exp(-1.0 / (SR * fast_ms / 1000.0))
    as_ = np.exp(-1.0 / (SR * slow_ms / 1000.0))
    fast = signal.lfilter([1 - af], [1, -af], lvl)
    slow = signal.lfilter([1 - as_], [1, -as_], lvl)
    diff = np.clip((fast - slow) / (slow + 1e-6), 0, 4)
    g = 1.0 + (attack_gain - 1.0) * np.clip(diff, 0, 1)
    g = g * (sustain_gain if sustain_gain != 1.0 else 1.0)
    return (x.T * g).T


def resample(x, factor):
    """Pitch-shift by resampling (factor > 1 raises pitch / shortens)."""
    n = int(round(x.shape[0] / factor))
    return signal.resample(x, max(n, 1), axis=0)


def simple_reverb(x, rng, decay_s=1.5, mix=0.3, width=1.0):
    """Feedback-delay network style diffuse tail (stereo output)."""
    if x.ndim == 2:
        x = x.mean(axis=1)
    tail_n = n_samples(decay_s * 1.2)
    ir_len = tail_n
    irl = rng.standard_normal(ir_len) * exp_env(ir_len, decay_s / 6.9)
    irr = rng.standard_normal(ir_len) * exp_env(ir_len, decay_s / 6.9)
    irl, irr = lowpass(irl, 6000), lowpass(irr, 6000)
    irr = width * irr + (1 - width) * irl
    pad = np.concatenate([x, np.zeros(ir_len)])
    wl = signal.fftconvolve(pad, irl)[: pad.shape[0]]
    wr = signal.fftconvolve(pad, irr)[: pad.shape[0]]
    norm = np.max(np.abs(np.stack([wl, wr]))) + 1e-12
    dry = np.stack([pad, pad], axis=1)
    wet = np.stack([wl, wr], axis=1) / norm * (np.max(np.abs(x)) + 1e-12)
    return (1 - mix) * dry + mix * wet


def stereo_widen(mono, rng, width=0.6, delay_ms=12.0):
    d = n_samples(delay_ms / 1000.0)
    side = np.concatenate([np.zeros(d), mono[:-d]]) if d < mono.shape[0] else np.zeros_like(mono)
    side = highpass(side, 300)
    l = mono + width * side
    r = mono - width * side
    return np.stack([l, r], axis=1)


def delay(x, time_s, feedback=0.4, mix=0.35, taps=6):
    d = n_samples(time_s)
    n = x.shape[0] + d * taps
    shape = (n,) + x.shape[1:]
    out = np.zeros(shape)
    out[: x.shape[0]] += x
    g = mix
    for k in range(1, taps + 1):
        out[k * d: k * d + x.shape[0]] += g * x
        g *= feedback
    return out


# --------------------------------------------------------------------------- finishing
def trim_silence(x, thresh_db=-60.0, keep_tail_s=0.01):
    mono = np.abs(x if x.ndim == 1 else np.max(np.abs(x), axis=1))
    thr = db(thresh_db) * (np.max(mono) + 1e-12)
    idx = np.nonzero(mono > thr)[0]
    if idx.size == 0:
        return x
    start = idx[0]
    end = min(x.shape[0], idx[-1] + n_samples(keep_tail_s))
    return x[start:end]


def remove_dc(x):
    return highpass(x, 12.0, order=1)


def finalize(x, peak_db=-1.0, fade_out_s=0.008, trim=True, dc=True):
    x = np.nan_to_num(np.asarray(x, dtype=np.float64))
    if dc:
        x = remove_dc(x)
    if trim:
        x = trim_silence(x)
    x = fade(x, 0.0, fade_out_s)
    pk = np.max(np.abs(x)) + 1e-12
    x = x / pk * db(peak_db)
    return x
