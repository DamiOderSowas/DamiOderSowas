"""
generate_samples.py - builds the complete factory soundbank.

Usage:
    python tools/generate_samples.py [--out app/src/main/assets/soundbank] [--seed 2026] [--only kick,bass]

Runs every category generator, writes 16-bit / 44.1 kHz WAV files and the
soundbank index (index.json).  Generation is deterministic for a given seed.
"""
from __future__ import annotations

import argparse
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import generate_basses
import generate_drums
import generate_effects
import generate_kicks
import generate_synths
from soundbank_common import Collector, write_index

GENERATORS = {
    "kick": generate_kicks.generate,
    "bass": generate_basses.generate,
    "drum": generate_drums.generate,
    "synth": generate_synths.generate,
    "fx": generate_effects.generate,
}

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DEFAULT_OUT = os.path.join(ROOT, "app", "src", "main", "assets", "soundbank")


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default=DEFAULT_OUT)
    ap.add_argument("--seed", type=int, default=2026)
    ap.add_argument("--only", default="")
    a = ap.parse_args(argv)
    only = set(filter(None, a.only.split(",")))
    cols = []
    for cat, fn in GENERATORS.items():
        if only and cat not in only:
            continue
        t0 = time.time()
        col = Collector(a.out, cat, a.seed)
        fn(col)
        cols.append(col)
        print(f"{cat:6s}: {len(col.entries):4d} samples in {time.time() - t0:6.1f}s", flush=True)
    samples = write_index(a.out, cols)
    print(f"total : {len(samples)} samples -> {a.out}")


if __name__ == "__main__":
    main()
