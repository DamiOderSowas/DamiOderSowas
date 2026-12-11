#!/usr/bin/env python3
"""Packs the app content for the browser build.

  pack_content.py <assets dir> <out dir>

Writes
  <out>/assets.json     every non-WAV asset as {"relative/path": "text"} (patterns, songs, presets,
                        lessons, indexes) - the web platform's readAsset() serves from it
  <out>/soundbank.pack  the soundbank directory as [u32 nameLen][name][u32 size][bytes]... (little
                        endian), parsed by e2_load_soundbank_pack() in web/engine/e2web.cpp
"""
import json
import os
import struct
import sys

assets, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)

texts = {}
for root, _, files in os.walk(assets):
    for f in sorted(files):
        rel = os.path.relpath(os.path.join(root, f), assets).replace(os.sep, "/")
        if not f.lower().endswith(".wav"):
            with open(os.path.join(root, f), encoding="utf-8") as fh:
                texts[rel] = fh.read()
with open(os.path.join(out, "assets.json"), "w", encoding="utf-8") as fh:
    json.dump(texts, fh, ensure_ascii=False, separators=(",", ":"), sort_keys=True)

bank = os.path.join(assets, "soundbank")
n = 0
with open(os.path.join(out, "soundbank.pack"), "wb") as fh:
    for root, _, files in sorted(os.walk(bank)):
        for f in sorted(files):
            rel = os.path.relpath(os.path.join(root, f), bank).replace(os.sep, "/").encode()
            with open(os.path.join(root, f), "rb") as src:
                data = src.read()
            fh.write(struct.pack("<I", len(rel)) + rel + struct.pack("<I", len(data)) + data)
            n += 1
print(f"assets.json: {len(texts)} files, soundbank.pack: {n} files")
