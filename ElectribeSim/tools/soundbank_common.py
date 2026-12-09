"""Shared bookkeeping for the soundbank generators: numbering, naming, WAV writing, index."""
from __future__ import annotations

import hashlib
import json
import os
import re
from dataclasses import dataclass, field, asdict

import numpy as np
import soundfile as sf

from synthlib import SR, finalize

# Category order defines the global sample numbering (001..N), mirroring the
# e2 sampler convention of numbered preset samples. User samples start at 501.
CATEGORY_ORDER = ["kick", "bass", "drum", "synth", "fx"]
USER_SAMPLE_START = 501


@dataclass
class SampleEntry:
    number: int
    id: str
    name: str
    category: str
    subcategory: str
    file: str
    channels: int
    frames: int
    sample_rate: int
    bits: int
    root_note: int          # MIDI note of the recorded pitch (60 = C4 when unpitched)
    pitched: bool
    bpm: float | None
    loop: bool
    loop_start: int
    loop_end: int
    seed: int
    peak_dbfs: float = 0.0
    rms_dbfs: float = 0.0
    sha1: str = ""
    tags: list[str] = field(default_factory=list)


def slug(s: str) -> str:
    return re.sub(r"[^a-z0-9]+", "_", s.lower()).strip("_")


class Collector:
    """Receives rendered audio, normalizes, writes 16-bit WAV and records metadata."""

    def __init__(self, out_dir: str, category: str, base_seed: int):
        self.out_dir = out_dir
        self.category = category
        self.base_seed = base_seed
        self.entries: list[SampleEntry] = []
        os.makedirs(os.path.join(out_dir, category), exist_ok=True)

    def rng(self, salt: str) -> tuple[np.random.Generator, int]:
        h = int(hashlib.sha1(f"{self.base_seed}:{self.category}:{salt}".encode()).hexdigest()[:8], 16)
        return np.random.default_rng(h), h

    def add(self, subcategory: str, name: str, audio: np.ndarray, seed: int, *, root_note: int = 60,
            pitched: bool = False, bpm: float | None = None, loop: bool = False, peak_db: float = -1.0,
            tags: list[str] | None = None, finalize_audio: bool = True, fade_out_s: float = 0.008):
        audio = finalize(audio, peak_db=peak_db, fade_out_s=fade_out_s) if finalize_audio else audio
        idx = sum(1 for e in self.entries if e.subcategory == subcategory) + 1
        sid = f"{self.category}_{slug(subcategory)}_{idx:02d}"
        rel = f"{self.category}/{sid}.wav"
        path = os.path.join(self.out_dir, rel)
        pcm = np.clip(audio, -1.0, 1.0)
        sf.write(path, pcm, SR, subtype="PCM_16")
        frames = pcm.shape[0]
        ch = 1 if pcm.ndim == 1 else pcm.shape[1]
        peak = float(np.max(np.abs(pcm)))
        rms = float(np.sqrt(np.mean(pcm.astype(np.float64) ** 2)))
        with open(path, "rb") as fh:
            sha = hashlib.sha1(fh.read()).hexdigest()
        self.entries.append(SampleEntry(
            number=0, id=sid, name=name, category=self.category, subcategory=subcategory,
            file=rel, channels=ch, frames=frames, sample_rate=SR, bits=16,
            root_note=int(root_note), pitched=pitched, bpm=bpm, loop=loop,
            loop_start=0, loop_end=frames if loop else 0, seed=seed,
            peak_dbfs=round(20 * np.log10(peak + 1e-12), 2),
            rms_dbfs=round(20 * np.log10(rms + 1e-12), 2), sha1=sha, tags=tags or []))


def write_index(out_dir: str, collectors: list[Collector]) -> list[dict]:
    by_cat = {c.category: c for c in collectors}
    entries: list[SampleEntry] = []
    for cat in CATEGORY_ORDER:
        if cat in by_cat:
            entries.extend(by_cat[cat].entries)
    for i, e in enumerate(entries, start=1):
        e.number = i
    data = {
        "format": "electribesim-soundbank",
        "version": 1,
        "name": "ElectribeSim Factory Tekk Bank",
        "license": "CC0-1.0",
        "sample_rate": SR,
        "user_sample_start": USER_SAMPLE_START,
        "count": len(entries),
        "samples": [asdict(e) for e in entries],
    }
    with open(os.path.join(out_dir, "index.json"), "w") as fh:
        json.dump(data, fh, indent=1)
    return data["samples"]
