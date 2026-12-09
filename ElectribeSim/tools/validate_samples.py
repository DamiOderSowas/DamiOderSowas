"""
validate_samples.py - integrity checks for the soundbank.

Checks every WAV listed in index.json (and that no unlisted WAV exists):
  * file exists, parses as RIFF/WAVE PCM 16/24 bit, 44.1 kHz
  * channel count / frame count match the index, sha1 matches
  * not empty, not silent (RMS > -45 dBFS), no NaN
  * no clipping (peak < 0 dBFS, < 0.1 % of samples above -0.1 dBFS)
  * no excessive leading silence (< 10 ms below -60 dB) or trailing silence (< 150 ms)
  * no DC offset (|mean| < 0.02)
  * unique ids, unique file names, contiguous numbering
  * category counts reach the required minimums
Exit code 1 on any failure.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import sys

import numpy as np
import soundfile as sf

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DEFAULT_DIR = os.path.join(ROOT, "app", "src", "main", "assets", "soundbank")

REQUIRED = {
    ("kick", None): 160, ("bass", None): 80, ("drum", None): 90, ("synth", None): 100, ("fx", None): 70,
    ("kick", "classic_hardtekk"): 50, ("kick", "distorted_hardtekk"): 30, ("kick", "punchy_tekk"): 20,
    ("kick", "industrial"): 20, ("kick", "frenchcore"): 15, ("kick", "hardcore"): 15, ("kick", "experimental"): 10,
    ("bass", "reverse"): 20, ("bass", "rumble"): 20, ("bass", "distorted"): 20, ("bass", "sub"): 10, ("bass", "acid"): 10,
    ("drum", "closed_hat"): 20, ("drum", "open_hat"): 15, ("drum", "clap"): 15, ("drum", "snare"): 15,
    ("drum", "ride"): 10, ("drum", "perc"): 10, ("drum", "tom"): 5,
    ("synth", "screech"): 25, ("synth", "acid"): 20, ("synth", "stab"): 20, ("synth", "industrial"): 15,
    ("synth", "lead"): 10, ("synth", "atmosphere"): 10,
    ("fx", "riser"): 15, ("fx", "impact"): 15, ("fx", "downlifter"): 10, ("fx", "noise_sweep"): 10,
    ("fx", "vocal"): 10, ("fx", "experimental"): 10,
}


def check(d: str) -> list[str]:
    errs: list[str] = []
    with open(os.path.join(d, "index.json")) as fh:
        idx = json.load(fh)
    samples = idx["samples"]
    ids, files = set(), set()
    counts: dict = {}
    for k, s in enumerate(samples, start=1):
        tag = f"#{s['number']:03d} {s['id']}"
        if s["number"] != k:
            errs.append(f"{tag}: numbering not contiguous")
        if s["id"] in ids:
            errs.append(f"{tag}: duplicate id")
        ids.add(s["id"])
        if s["file"] in files:
            errs.append(f"{tag}: duplicate file")
        files.add(s["file"])
        counts[(s["category"], None)] = counts.get((s["category"], None), 0) + 1
        counts[(s["category"], s["subcategory"])] = counts.get((s["category"], s["subcategory"]), 0) + 1
        p = os.path.join(d, s["file"])
        if not os.path.isfile(p):
            errs.append(f"{tag}: missing file {s['file']}")
            continue
        raw = open(p, "rb").read()
        if raw[:4] != b"RIFF" or raw[8:12] != b"WAVE":
            errs.append(f"{tag}: not a RIFF/WAVE file")
            continue
        if hashlib.sha1(raw).hexdigest() != s["sha1"]:
            errs.append(f"{tag}: sha1 mismatch")
        info = sf.info(p)
        if info.samplerate != 44100:
            errs.append(f"{tag}: samplerate {info.samplerate}")
        if info.subtype not in ("PCM_16", "PCM_24"):
            errs.append(f"{tag}: subtype {info.subtype}")
        if info.channels != s["channels"] or info.frames != s["frames"]:
            errs.append(f"{tag}: channels/frames mismatch")
        x, _ = sf.read(p, always_2d=True)
        if x.size == 0:
            errs.append(f"{tag}: empty")
            continue
        if not np.isfinite(x).all():
            errs.append(f"{tag}: NaN/Inf")
        a = np.max(np.abs(x), axis=1)
        peak = float(a.max())
        rms = float(np.sqrt(np.mean(x ** 2)))
        if peak >= 0.9999:
            errs.append(f"{tag}: clipping peak {peak:.4f}")
        if np.mean(a > 0.9886) > 0.001:
            errs.append(f"{tag}: too many samples near full scale")
        if 20 * np.log10(rms + 1e-12) < -45:
            errs.append(f"{tag}: nearly silent (rms {20*np.log10(rms+1e-12):.1f} dB)")
        thr = peak * 10 ** (-60 / 20)  # same threshold as synthlib.trim_silence
        nz = np.nonzero(a > thr)[0]
        if nz.size == 0 or nz[0] > 0.010 * 44100:
            errs.append(f"{tag}: leading silence")
        elif (len(a) - nz[-1]) > 0.150 * 44100:
            errs.append(f"{tag}: trailing silence {(len(a)-nz[-1])/44100:.3f}s")
        if abs(float(np.mean(x))) > 0.02:
            errs.append(f"{tag}: DC offset {np.mean(x):.4f}")
        if x.shape[0] < 0.02 * 44100:
            errs.append(f"{tag}: too short")
    on_disk = set()
    for root, _, fs in os.walk(d):
        for f in fs:
            if f.endswith(".wav"):
                on_disk.add(os.path.relpath(os.path.join(root, f), d))
    for extra in sorted(on_disk - files):
        errs.append(f"unlisted wav on disk: {extra}")
    for key, need in REQUIRED.items():
        if counts.get(key, 0) < need:
            errs.append(f"category {key}: {counts.get(key, 0)} < required {need}")
    if len(samples) < 500:
        errs.append(f"only {len(samples)} samples (< 500)")
    return errs


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("--dir", default=DEFAULT_DIR)
    a = ap.parse_args(argv)
    errs = check(a.dir)
    with open(os.path.join(a.dir, "index.json")) as fh:
        n = json.load(fh)["count"]
    if errs:
        print("\n".join(errs))
        print(f"FAILED: {len(errs)} problem(s) in {n} samples")
        sys.exit(1)
    print(f"OK: {n} samples validated")


if __name__ == "__main__":
    main()
