"""
generate_content.py - builds all factory content for the app (deterministic):

  app/src/main/assets/patterns/*.json        >= 50 demo patterns (12 tekk/hardcore styles)
  app/src/main/assets/songs/*.json           >= 10 demo songs (Intro .. Outro, real sequencer patterns)
  app/src/main/assets/presets/kick_presets.json   >= 50 Kick Designer presets
  app/src/main/assets/presets/synth_presets.json  >= 50 Synthesizer presets
  app/src/main/assets/lessons/lessons.json        30 bilingual training lessons

The pattern format is documented in docs/ARCHITECTURE.md and parsed by
audio-engine/src/PatternIO.cpp and the Kotlin project model.  All melodies and
rhythms are generated from simple genre rules (four-on-the-floor kick,
off-beat bass, minor-key riffs) - nothing is transcribed from existing songs.
"""
from __future__ import annotations

import json
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "app", "src", "main", "assets")
BANK = os.path.join(ASSETS, "soundbank", "index.json")

# ----------------------------------------------------------------------------- soundbank lookup
with open(BANK) as fh:
    SAMPLES = json.load(fh)["samples"]
BY_SUB: dict[str, list[dict]] = {}
for s in SAMPLES:
    BY_SUB.setdefault(f"{s['category']}/{s['subcategory']}", []).append(s)


def pick(sub: str, rng: random.Random, bpm: float | None = None) -> dict:
    lst = BY_SUB[sub]
    if bpm is not None and lst[0]["bpm"]:
        best = min(abs(s["bpm"] - bpm) for s in lst)
        lst = [s for s in lst if abs(s["bpm"] - bpm) == best]
    return rng.choice(lst)


def rel_note(sample: dict, target_midi: int) -> int:
    """Engine plays a sample at its original pitch for note 60 -> transpose to target."""
    d = target_midi - sample["root_note"]
    while d > 7:
        d -= 12
    while d < -7:
        d += 12
    return max(0, min(127, 60 + d))


# ----------------------------------------------------------------------------- pattern building
PART_ROLES = ["Kick", "Kick 2", "Off Bass", "Bassline", "Clap", "Snare", "Closed Hat", "Open Hat",
              "Ride", "Perc", "Screech", "Acid", "Stab", "Pad/Lead", "FX", "Vocal"]


def new_part(sample: int, **params) -> dict:
    p = {"sample": sample, "pitch": 0, "glide": 0, "start": 0, "reverse": 0, "filterType": "LPF", "cutoff": 127,
         "resonance": 0, "egInt": 0, "modType": 1, "modDepth": 0, "modSpeed": 64, "bpmSync": 1, "level": 100,
         "pan": 0, "attack": 0, "decay": 127, "ampEg": 0, "ifxOn": 0, "ifxType": 1, "ifxEdit": 64, "mfxSend": 1,
         "voiceAssign": "Poly1", "motionSeq": "Smooth", "priority": 0, "padVelocity": 0, "scaleMode": 1,
         "mute": False, "steps": []}
    p.update(params)
    return p


def step(s: int, notes=None, v: int = 100, g=72) -> dict:
    d = {"s": s, "v": int(v), "g": g}
    if notes is not None:
        d["n"] = notes if isinstance(notes, list) else [notes]
    return d


# key: pitch class (0 = C), minor key progressions in semitone offsets per bar
PROGRESSIONS = [[0, 0, -4, -2], [0, -4, -2, 0], [0, 3, -2, -4], [0, 0, 0, -2], [0, -2, -4, -5], [0, 0, 3, 1]]
MINOR = [0, 2, 3, 5, 7, 8, 10]
PHRYG = [0, 1, 3, 5, 7, 8, 10]

STYLES = {
    # name: kick subcats, bpms, flags
    "Classic Tekk":      dict(kicks=["kick/classic_hardtekk"], bpms=[150, 160, 170, 175], bass="reverse", hats="offbeat", screech=True, acid=False, stab=False),
    "Underground Tekk":  dict(kicks=["kick/classic_hardtekk", "kick/punchy_tekk"], bpms=[160, 170, 175], bass="reverse", hats="16th", screech=True, acid=False, stab=False, vocal=True),
    "Hardtekk":          dict(kicks=["kick/distorted_hardtekk", "kick/classic_hardtekk"], bpms=[170, 175, 180, 185], bass="reverse", hats="16th", screech=True, acid=False, stab=True),
    "Dark Tekk":         dict(kicks=["kick/distorted_hardtekk"], bpms=[160, 170, 175], bass="rumble", hats="offbeat", screech=False, acid=False, stab=False, atmos=True, scale=PHRYG),
    "Industrial Tekk":   dict(kicks=["kick/industrial"], bpms=[150, 160, 170], bass="rumble", hats="16th", screech=False, acid=False, stab=False, industrial=True),
    "Melodic Tekk":      dict(kicks=["kick/classic_hardtekk"], bpms=[160, 170, 175], bass="reverse", hats="offbeat", screech=False, acid=False, stab=True, lead=True, atmos=True),
    "Acid Tekk":         dict(kicks=["kick/punchy_tekk", "kick/classic_hardtekk"], bpms=[150, 160, 170], bass="reverse", hats="16th", screech=False, acid=True, stab=False),
    "Distorted Tekk":    dict(kicks=["kick/distorted_hardtekk"], bpms=[175, 180, 185, 190], bass="reverse", hats="16th", screech=True, acid=False, stab=False, kickmelody=True),
    "Fast Tekk":         dict(kicks=["kick/classic_hardtekk", "kick/distorted_hardtekk"], bpms=[185, 190, 200], bass="reverse", hats="offbeat", screech=True, acid=False, stab=False, roll=True),
    "Frenchcore":        dict(kicks=["kick/frenchcore"], bpms=[200, 210, 220], bass="none", hats="offbeat", screech=True, acid=False, stab=True, roll=True, kickmelody=True),
    "Hardcore":          dict(kicks=["kick/hardcore"], bpms=[180, 185, 190, 200], bass="none", hats="16th", screech=False, acid=False, stab=True, lead=True, roll=True),
    "Experimental Tekk": dict(kicks=["kick/experimental", "kick/industrial"], bpms=[150, 170, 190], bass="rumble", hats="16th", screech=True, acid=True, stab=False, industrial=True, vocal=True),
}

STYLE_CODES = {"Classic Tekk": "CLT", "Underground Tekk": "UGT", "Hardtekk": "HTK", "Dark Tekk": "DKT",
               "Industrial Tekk": "IDT", "Melodic Tekk": "MLT", "Acid Tekk": "ACT", "Distorted Tekk": "DST",
               "Fast Tekk": "FST", "Frenchcore": "FRC", "Hardcore": "HDC", "Experimental Tekk": "EXP"}


def build_pattern(style: str, idx: int, seed: int, *, bpm=None, key=None, bars=4, section="drop",
                  sounds: dict | None = None) -> dict:
    """section: intro | build | drop | break | drop2 | outro"""
    cfg = STYLES[style]
    rng = random.Random(seed)
    bpm = bpm or rng.choice(cfg["bpms"])
    key = rng.choice([5, 6, 7, 8, 9, 10]) if key is None else key  # F .. A# (typical tekk keys)
    scale = cfg.get("scale", MINOR)
    prog = rng.choice(PROGRESSIONS)
    total = bars * 16
    S = sounds or {}

    def snd(name, sub):
        if name not in S:
            S[name] = pick(sub, rng, bpm if sub.startswith("bass/reverse") or sub.startswith("bass/rumble") else None)
        return S[name]

    kick = snd("kick", rng.choice(cfg["kicks"]))
    parts = [new_part(1) for _ in range(16)]
    for p in parts:
        p["mute"] = False
    root_bass = 36 + key if 36 + key <= 43 else 24 + key  # bass register C2..G2
    full = section in ("drop", "drop2")
    has_kick = section not in ("break",)

    # 1 Kick (Mono, hard clip / distortion IFX for hardtekk character)
    pk = new_part(kick["number"], voiceAssign="Mono1", level=118, mfxSend=0, priority=1,
                  ifxOn=1 if style in ("Hardtekk", "Distorted Tekk", "Hardcore", "Frenchcore") else 0,
                  ifxType=8 if style in ("Distorted Tekk", "Frenchcore") else 6, ifxEdit=rng.randint(30, 70))
    kick_note = 60
    if has_kick:
        last_bar_roll = cfg.get("roll") and section in ("drop2", "build")
        for s in range(0, total, 4):
            bar = s // 16
            n = kick_note
            if cfg.get("kickmelody") and full:
                # pitch-shifted kick melody, typical for tekk / frenchcore
                n = kick_note + [0, 0, 0, 0, 0, 3, 0, -2, 0, 0, 0, 5, 0, 3, 0, -2][(s // 4) % 16]
            if section == "intro" and bar == 0 and s % 8:
                continue
            pk["steps"].append(step(s, n, 120 if s % 16 == 0 else 112, 60))
        if last_bar_roll:
            # kick roll in the last bar: 8ths then 16ths with rising pitch
            pk["steps"] = [x for x in pk["steps"] if x["s"] < total - 16]
            for k, s in enumerate(range(total - 16, total, 2 if section == "build" else 1)):
                if section == "build" or s >= total - 8 or s % 2 == 0:
                    pk["steps"].append(step(s, kick_note + (k // 4), 95 + k * 2, 40))
    if section == "build" and not cfg.get("roll"):
        # classic build: kick density doubles in the last bar
        pk["steps"] = [x for x in pk["steps"] if x["s"] < total - 16]
        for s in range(total - 16, total, 2):
            pk["steps"].append(step(s, kick_note, 100, 50))
    parts[0] = pk

    # 2 Kick 2: layered tail / alternate kick for drops (alt 1-2 not on hw, uses separate part)
    k2 = snd("kick2", "kick/punchy_tekk")
    parts[1] = new_part(k2["number"], voiceAssign="Mono1", level=80, cutoff=110, filterType="HPF", mfxSend=1)
    if section == "drop2":
        for s in range(2, total, 16):
            parts[1]["steps"].append(step(s + 8, 60, 90, 30))

    # 3 Off-beat bass (reverse) or rumble
    bass_kind = cfg["bass"]
    if bass_kind != "none":
        if bass_kind == "reverse":
            b = snd("bass", "bass/reverse")
            pb = new_part(b["number"], voiceAssign="Mono1", level=100, mfxSend=0)
            if full or section == "build":
                for s in range(2, total, 4):
                    bar = s // 16
                    target = root_bass + prog[bar % 4]
                    pb["steps"].append(step(s, rel_note(b, target), 105, 90))
        else:
            b = snd("bass", "bass/rumble")
            pb = new_part(b["number"], voiceAssign="Mono1", level=96, cutoff=96, resonance=20, mfxSend=0)
            if full or section in ("build", "intro"):
                for s in range(1, total, 4):
                    bar = s // 16
                    pb["steps"].append(step(s, rel_note(b, root_bass + prog[bar % 4]), 100, 96))
        parts[2] = pb

    # 4 Bassline (distorted / sub) on drops
    if full and (style in ("Hardtekk", "Distorted Tekk", "Hardcore", "Industrial Tekk") or bass_kind == "none"):
        bl = snd("bassline", "bass/distorted")
        pl = new_part(bl["number"], voiceAssign="Mono1", level=88, cutoff=100, resonance=30, egInt=20, mfxSend=0)
        for s in range(0, total, 16):
            for off in (3, 7, 11, 14):
                bar = s // 16
                pl["steps"].append(step(s + off, rel_note(bl, root_bass + 12 + prog[bar % 4]), 100, 48))
        parts[3] = pl

    # 5 Clap / 6 Snare
    clap = snd("clap", "drum/clap")
    pc = new_part(clap["number"], level=92, pan=0)
    if full or section == "outro":
        for s in range(4, total, 8):
            pc["steps"].append(step(s, None, 110, 60))
    parts[4] = pc
    snare = snd("snare", "drum/snare")
    ps = new_part(snare["number"], level=85, ifxOn=1, ifxType=30, ifxEdit=40)
    if section == "build":
        # snare roll: quarters -> 8ths -> 16ths with rising velocity
        for s in range(total):
            bar = s // 16
            if (bar < bars - 2 and s % 4 == 0) or (bar == bars - 2 and s % 2 == 0) or bar == bars - 1:
                ps["steps"].append(step(s, 60 + (s * 12) // total, 60 + (60 * s) // total, 40))
    parts[5] = ps

    # 7 Closed hat / 8 Open hat / 9 Ride
    ch = snd("ch", "drum/closed_hat")
    ph = new_part(ch["number"], level=78, pan=-12, cutoff=120)
    oh = snd("oh", "drum/open_hat")
    po = new_part(oh["number"], level=72, pan=14, voiceAssign="Poly1")
    if section != "break":
        for s in range(total):
            if cfg["hats"] == "16th" and (full or section == "build"):
                ph["steps"].append(step(s, None, 100 if s % 4 == 2 else rng.randint(55, 80), 30))
            elif s % 4 == 2:
                po["steps"].append(step(s, None, 100, 60))
            if cfg["hats"] == "16th" and full and s % 4 == 2:
                po["steps"].append(step(s, None, 90, 50))
    parts[6], parts[7] = ph, po
    ride = snd("ride", "drum/ride")
    pr = new_part(ride["number"], level=60, pan=20)
    if full and style in ("Hardcore", "Frenchcore", "Fast Tekk"):
        for s in range(0, total, 4):
            pr["steps"].append(step(s + 2, None, 90, 72))
    parts[8] = pr

    # 10 Perc
    perc = snd("perc", "drum/perc")
    pp = new_part(perc["number"], level=70, pan=-25, ifxOn=1, ifxType=27, ifxEdit=50)
    if section in ("drop", "drop2", "break"):
        for s in range(total):
            if rng.random() < 0.12 and s % 4 != 0:
                pp["steps"].append(step(s, 60 + rng.choice([0, 5, 7, 12]), rng.randint(70, 110), 40))
    parts[9] = pp

    # 11 Screech motif
    if cfg.get("screech"):
        sc = snd("screech", "synth/screech")
        psc = new_part(sc["number"], level=80, voiceAssign="Mono1", cutoff=100, resonance=40, ifxOn=1, ifxType=28,
                       ifxEdit=45, modType=51, modDepth=40, pan=0)
        if full or section == "break":
            motif = [rng.choice(scale) for _ in range(3)]
            for bar in range(bars):
                base = 72 + key + prog[bar % 4]
                for k, off in enumerate((0, 3, 6) if rng.random() < 0.5 else (0, 6, 10)):
                    psc["steps"].append(step(bar * 16 + off, rel_note(sc, base + motif[k]), 110, 50))
        parts[10] = psc

    # 12 Acid line
    if cfg.get("acid"):
        ac = snd("acid", "synth/acid")
        pa = new_part(ac["number"], level=86, voiceAssign="Mono2", glide=25, cutoff=70, resonance=90, egInt=35,
                      ampEg=1, decay=40, ifxOn=1, ifxType=5, ifxEdit=60)
        if full or section in ("build", "break"):
            line = []
            for s in range(16):
                if rng.random() < 0.7:
                    deg = rng.choice(scale) + rng.choice([0, 0, 12])
                    line.append((s, deg, rng.random() < 0.3, rng.random() < 0.2))
            for bar in range(bars):
                for s, deg, acc, slide in line:
                    pa["steps"].append(step(bar * 16 + s, rel_note(ac, 48 + key + deg + prog[bar % 4]),
                                            125 if acc else 90, "TIE" if slide else 60))
        parts[11] = pa

    # 13 Stab chords
    if cfg.get("stab"):
        st = snd("stab", "synth/stab")
        pst = new_part(st["number"], level=76, ifxOn=1, ifxType=31, ifxEdit=50)
        if full:
            for bar in range(bars):
                base = rel_note(st, 60 + key + prog[bar % 4])
                for off in (0, 6, 10) if bar % 2 == 0 else (0, 3, 8):
                    pst["steps"].append(step(bar * 16 + off, [base], 105, 40))
        parts[12] = pst

    # 14 Pad / lead
    if cfg.get("atmos") or cfg.get("lead"):
        if cfg.get("lead") and full:
            ld = snd("lead", "synth/lead")
            pl2 = new_part(ld["number"], level=74, voiceAssign="Mono2", glide=15, ampEg=1, decay=50, ifxOn=1,
                           ifxType=27, ifxEdit=50, modType=2, modDepth=10)
            melody = [rng.choice(scale) for _ in range(8)]
            for bar in range(bars):
                for k in range(8):
                    if rng.random() < 0.75:
                        pl2["steps"].append(step(bar * 16 + k * 2, rel_note(ld, 72 + key + melody[k] + prog[bar % 4]), 100,
                                                 80 if k % 2 else "TIE"))
            parts[13] = pl2
        else:
            at = snd("atmos", "synth/atmosphere")
            pat = new_part(at["number"], level=70, ampEg=0)
            if section in ("intro", "break", "outro"):
                pat["steps"].append(step(0, rel_note(at, 60 + key), 100, "TIE"))
            parts[13] = pat

    # 15 FX: riser on builds, impact on drops
    if section == "build":
        r = snd("riser", "fx/riser")
        parts[14] = new_part(r["number"], level=80, steps=[step(0, None, 100, "TIE")])
    elif section in ("drop", "drop2", "break"):
        im = snd("impact", "fx/impact")
        parts[14] = new_part(im["number"], level=78, steps=[step(0, None, 110, 96)])
    elif section == "outro":
        dl = snd("down", "fx/downlifter")
        parts[14] = new_part(dl["number"], level=70, steps=[step(0, None, 100, 96)])

    # 16 Vocal shots
    if cfg.get("vocal") or style in ("Hardtekk", "Frenchcore"):
        vo = snd("vocal", "fx/vocal")
        pv = new_part(vo["number"], level=80, ifxOn=1, ifxType=27, ifxEdit=40)
        if full:
            pv["steps"].append(step(14, None, 110, 60))
            if bars >= 4:
                pv["steps"].append(step(46, None, 110, 60))
        parts[15] = pv

    # make sure every part points to a sample even if unused (pads stay playable)
    defaults = ["kick/classic_hardtekk", "kick/punchy_tekk", "bass/reverse", "bass/distorted", "drum/clap", "drum/snare",
                "drum/closed_hat", "drum/open_hat", "drum/ride", "drum/perc", "synth/screech", "synth/acid",
                "synth/stab", "synth/atmosphere", "fx/impact", "fx/vocal"]
    for i, p in enumerate(parts):
        if p["sample"] == 1 and i != 0:
            p["sample"] = snd(f"def{i}", defaults[i])["number"]

    motion = []
    # filter sweep motion on the acid / screech / bass part
    if section == "build":
        tgt = 11 if cfg.get("acid") else 2
        motion.append({"part": tgt, "param": "cutoff", "smooth": True,
                       "values": [int(40 + 87 * s / (total - 1)) for s in range(total)] + [None] * (64 - total)})
        motion.append({"part": 6, "param": "level", "smooth": True,
                       "values": [int(40 + 60 * s / (total - 1)) for s in range(total)] + [None] * (64 - total)})
    elif full and cfg.get("acid"):
        motion.append({"part": 11, "param": "cutoff", "smooth": True,
                       "values": [int(55 + 40 * abs(((s % 32) - 16) / 16.0)) for s in range(total)] + [None] * (64 - total)})
    elif full and cfg.get("screech"):
        motion.append({"part": 10, "param": "pitch", "smooth": False,
                       "values": [([0, 0, 0, 0, 0, 0, 0, 0, 2, 2, 2, 2, 0, 0, -2, -2] * 4)[s] for s in range(total)] + [None] * (64 - total)})
    if section == "outro":
        motion.append({"part": 0, "param": "cutoff", "smooth": True,
                       "values": [int(127 - 80 * s / (total - 1)) for s in range(total)] + [None] * (64 - total)})

    names = {"intro": "Intro", "build": "Build", "drop": "Drop", "break": "Break", "drop2": "Drop2", "outro": "Outro"}
    name = f"{STYLE_CODES[style]} {names[section]} {idx:02d}" if section != "drop" else f"{STYLE_CODES[style]} {idx:02d} {int(bpm)}"
    mfx = {"Classic Tekk": 19, "Underground Tekk": 2, "Hardtekk": 19, "Dark Tekk": 6, "Industrial Tekk": 17,
           "Melodic Tekk": 3, "Acid Tekk": 10, "Distorted Tekk": 24, "Fast Tekk": 20, "Frenchcore": 19,
           "Hardcore": 24, "Experimental Tekk": 22}[style]
    return {
        "format": "electribesim-pattern", "version": 1, "name": name[:19], "style": style, "tempo": float(bpm),
        "swing": 0, "length": bars, "beat": "16", "key": key, "scale": 6 if scale == MINOR else 3, "chordSet": 2,
        "gateArp": 1 + (seed % 50), "mfxType": mfx, "mfxHold": False, "alt1314": False, "alt1516": False,
        "grooveType": 0, "grooveDepth": 0, "chainTo": -1, "chainRepeat": 1,
        "parts": parts, "motion": motion,
    }


# ----------------------------------------------------------------------------- songs
SONG_SECTIONS = [("Intro", "intro", 2), ("Build-up", "build", 1), ("Drop 1", "drop", 4), ("Break", "break", 2),
                 ("Build-up 2", "build", 1), ("Drop 2", "drop2", 4), ("Outro", "outro", 2)]
SONG_PLAN = [
    ("Schwarzwald Tekk", "Classic Tekk", 170), ("Betonfabrik", "Industrial Tekk", 160),
    ("Kellerkind", "Underground Tekk", 175), ("Nachtschicht", "Hardtekk", 180),
    ("Saure Milch", "Acid Tekk", 160), ("Funkenflug", "Melodic Tekk", 170),
    ("Rostiger Stahl", "Distorted Tekk", 185), ("Dunkelkammer", "Dark Tekk", 170),
    ("Turbo Tekk", "Fast Tekk", 200), ("La Machine Folle", "Frenchcore", 210),
    ("Pulsar", "Hardcore", 190), ("Glitch Ritual", "Experimental Tekk", 175),
]


def build_song(title, style, bpm, seed):
    rng = random.Random(seed)
    key = rng.choice([5, 6, 7, 8, 9])
    sounds: dict = {}
    patterns, sections = [], []
    for i, (label, kind, repeats) in enumerate(SONG_SECTIONS):
        p = build_pattern(style, i + 1, seed * 100 + i, bpm=bpm, key=key, bars=4, section=kind, sounds=sounds)
        p["name"] = f"{title[:10]} {label}"[:19]
        patterns.append(p)
        sections.append({"name": label, "pattern": i, "repeats": repeats, "mute": []})
    return {"format": "electribesim-song", "version": 1, "name": title, "style": style, "tempo": bpm,
            "patterns": patterns, "sections": sections}


# ----------------------------------------------------------------------------- kick presets
def kick_presets():
    import numpy as np
    from generate_kicks import random_params, DEFAULT_KICK
    styles = [("classic_hardtekk", "Hardtekk", 14), ("distorted_hardtekk", "Distorted", 10), ("punchy_tekk", "Punchy Tekk", 8),
              ("industrial", "Industrial", 6), ("frenchcore", "Frenchcore", 6), ("hardcore", "Hardcore", 6),
              ("experimental", "Experimental", 4)]
    out = []
    for style, label, count in styles:
        for i in range(count):
            rng = np.random.default_rng(90000 + len(out) * 31)
            p = dict(DEFAULT_KICK)
            p.update(random_params(style, rng))
            out.append({"name": f"{label} {i + 1:02d}", "category": style,
                        "params": {k: round(float(v), 4) for k, v in p.items()}})
    return {"format": "electribesim-kick-presets", "version": 1, "presets": out}


# ----------------------------------------------------------------------------- synth presets
def synth_presets():
    rnd = random.Random(4242)
    out = []

    def add(name, **kw):
        base = dict(name=name, mode=0, osc1=2, osc2=1, osc2Semis=0.0, osc2Cents=7.0, oscMix=0.5, subLevel=0.0,
                    noiseLevel=0.0, fmAmount=0.0, fmRatio=2.0, unison=1, unisonDetune=0.15, glide=0.0, glideFrom=0.0,
                    attack=0.003, decay=0.25, sustain=0.7, release=0.15, filter=0, cutoff=4000.0, resonance=0.2,
                    filterEnv=0.0, filterDecay=0.2, lfoRate=5.0, lfoDepth=0.0, lfoDest=0, pitchEnv=0.0,
                    pitchEnvDecay=0.05, drive=0.0, volume=0.0)
        base.update(kw)
        out.append(base)

    for i in range(10):  # acid
        add(f"Acid {i + 1:02d}", mode=1, osc1=rnd.choice([1, 2]), oscMix=0.0, filter=3, cutoff=rnd.uniform(250, 600),
            resonance=rnd.uniform(0.7, 0.92), filterEnv=rnd.uniform(1500, 5000), filterDecay=rnd.uniform(0.06, 0.2),
            decay=0.15, sustain=0.6, release=0.05, drive=rnd.uniform(0.1, 0.5), glide=rnd.choice([0.0, 0.06]),
            glideFrom=rnd.choice([0.0, -12.0, 12.0]))
    for i in range(10):  # screech
        add(f"Screech {i + 1:02d}", mode=2, osc1=0, osc2=0, fmAmount=rnd.uniform(0.5, 1.2), fmRatio=rnd.choice([1.5, 2.0, 3.01, 1.0]),
            lfoRate=rnd.uniform(5, 14), lfoDepth=rnd.uniform(0.02, 0.06), lfoDest=1, pitchEnv=rnd.uniform(0, 12),
            pitchEnvDecay=rnd.uniform(0.05, 0.3), filter=2, cutoff=rnd.uniform(1500, 3500), resonance=0.3,
            drive=rnd.uniform(0.5, 0.9), sustain=0.9)
    for i in range(10):  # bass
        add(f"Bass {i + 1:02d}", mode=3, osc1=rnd.choice([2, 1]), osc2=rnd.choice([1, 2]), osc2Semis=-12.0, oscMix=0.4,
            subLevel=rnd.uniform(0.3, 0.7), cutoff=rnd.uniform(300, 1200), resonance=rnd.uniform(0.1, 0.5),
            filterEnv=rnd.uniform(500, 3000), filterDecay=rnd.uniform(0.05, 0.2), drive=rnd.uniform(0.2, 0.8),
            sustain=0.8, release=0.08)
    for i in range(8):  # lead
        add(f"Lead {i + 1:02d}", mode=4, osc1=rnd.choice([1, 2]), osc2=2, osc2Cents=rnd.uniform(5, 15), unison=rnd.choice([1, 3]),
            cutoff=rnd.uniform(2500, 7000), resonance=0.25, lfoRate=5.5, lfoDepth=0.01, lfoDest=1, glide=0.05,
            glideFrom=-2.0, attack=0.008, release=0.2)
    for i in range(6):  # hoover / stab
        add(f"Stab {i + 1:02d}", osc1=2, osc2=2, osc2Semis=12.0, unison=rnd.choice([5, 7]), unisonDetune=rnd.uniform(0.2, 0.5),
            cutoff=rnd.uniform(1500, 5000), filterEnv=rnd.uniform(2000, 6000), filterDecay=0.12, decay=0.12, sustain=0.4,
            release=0.15, drive=0.2)
    for i in range(6):  # pads / atmos
        add(f"Pad {i + 1:02d}", osc1=2, osc2=3, unison=5, unisonDetune=0.25, attack=rnd.uniform(0.3, 1.0),
            decay=0.8, sustain=0.8, release=rnd.uniform(0.8, 1.5), cutoff=rnd.uniform(800, 2500), lfoRate=0.3,
            lfoDepth=0.4, lfoDest=2, noiseLevel=0.05)
    for i in range(6):  # industrial / fm noise
        add(f"Industrial {i + 1:02d}", osc1=0, osc2=1, fmAmount=rnd.uniform(1.0, 2.0), fmRatio=rnd.uniform(1.3, 4.7),
            noiseLevel=rnd.uniform(0.0, 0.2), drive=rnd.uniform(0.5, 1.0), cutoff=rnd.uniform(2000, 8000), filter=2,
            resonance=0.5, decay=0.3, sustain=0.3, lfoRate=rnd.uniform(8, 20), lfoDepth=0.3, lfoDest=4)
    return {"format": "electribesim-synth-presets", "version": 1, "presets": out}


# ----------------------------------------------------------------------------- lessons
def lessons():
    """30 lessons; each step has an `expect` that the Kotlin TrainingEngine checks against
    firmware events (control ids are defined in HardwareLayout.kt / docs/HARDWARE_REFERENCE.md)."""
    L = []

    def lesson(no, de_t, en_t, de_x, en_x, highlight, steps, example=None):
        L.append({"id": no, "title": {"de": de_t, "en": en_t}, "text": {"de": de_x, "en": en_x},
                  "highlight": highlight, "example": example, "steps": steps})

    def press(control, de, en, shift=False):
        return {"instruction": {"de": de, "en": en}, "expect": {"type": "press", "control": control, "shift": shift}}

    def knob(control, de, en, param=None, min_v=None, max_v=None):
        e = {"type": "knob", "control": control}
        if param:
            e["param"] = param
        if min_v is not None:
            e["min"] = min_v
        if max_v is not None:
            e["max"] = max_v
        return {"instruction": {"de": de, "en": en}, "expect": e}

    def state(cond, de, en, **kw):
        e = {"type": "state", "condition": cond}
        e.update(kw)
        return {"instruction": {"de": de, "en": en}, "expect": e}

    lesson(1, "Aufbau der Korg kennenlernen", "Getting to know the layout",
           "Die electribe ist in Bereiche gegliedert: links Display, Transport und Touchpad, in der Mitte die Klangregler (Sample, Filter, Modulation, Amp/EG, Insert FX), unten die 16 Pads.",
           "The electribe is divided into areas: display, transport and touch pad on the left, the sound knobs (Sample, Filter, Modulation, Amp/EG, Insert FX) in the middle and the 16 pads at the bottom.",
           ["lcd", "touchpad", "sample", "filter", "modulation", "insert_fx", "pad1"],
           [press("pad1", "Tippe auf Pad 1.", "Tap pad 1."), press("play", "Drücke Play.", "Press Play."),
            press("stop", "Drücke Stop.", "Press Stop.")], "CLT 01")
    lesson(2, "Alle Tasten kennenlernen", "All buttons",
           "Funktionstasten wählen Modi (Trigger, Sequencer, Keyboard, Chord, Step Jump, Pattern Set). Shift ruft Zweitfunktionen auf.",
           "Function buttons choose modes (Trigger, Sequencer, Keyboard, Chord, Step Jump, Pattern Set). Shift reaches secondary functions.",
           ["trigger", "sequencer", "keyboard", "chord", "step_jump", "pattern_set", "shift"],
           [press("trigger", "Drücke Trigger.", "Press Trigger."), press("sequencer", "Drücke Sequencer.", "Press Sequencer."),
            press("keyboard", "Drücke Keyboard.", "Press Keyboard."), press("trigger", "Zurück zu Trigger.", "Back to Trigger.")])
    lesson(3, "Alle Drehregler kennenlernen", "All knobs",
           "Große graue Regler wählen den Klangbaustein, kleine Regler formen ihn. Ziehe einen Regler senkrecht nach oben oder unten.",
           "Large grey knobs select the building block, small knobs shape it. Drag a knob vertically.",
           ["sample", "pitch_glide", "filter", "resonance", "level"],
           [knob("filter", "Drehe den Filter-Regler.", "Turn the Filter knob.", "cutoff"),
            knob("resonance", "Drehe Resonance.", "Turn Resonance.", "resonance"),
            knob("level", "Drehe Level.", "Turn Level.", "level")])
    lesson(4, "LCD-Display verstehen", "Understanding the LCD",
           "Oben: Tempo. Mitte: Pattern-Nummer und -Name. Unten: Part, Parameter und Wert. Beim Drehen zeigt das Display den Parameter.",
           "Top: tempo. Middle: pattern number and name. Bottom: part, parameter and value. Turning a knob shows its value.",
           ["lcd", "value"], [knob("value", "Drehe den Value-Regler, um ein anderes Pattern zu wählen.", "Turn the value dial to choose another pattern.")])
    lesson(5, "Samples auswählen", "Selecting samples",
           "Der Sample-Regler wählt das Sample des aktuellen Parts (001-500 Werkssamples, ab 501 eigene).",
           "The Sample knob selects the sample of the current part (001-500 factory, 501+ user).",
           ["sample", "lcd"], [knob("sample", "Wähle mit dem Sample-Regler ein anderes Kick-Sample (1-160).", "Pick another kick sample (1-160) with the Sample knob.", "sample", 1, 160),
                               press("pad1", "Höre es dir auf Pad 1 an.", "Listen on pad 1.")])
    lesson(6, "Parts auswählen", "Selecting parts",
           "Im Trigger-Modus spielt jedes Pad seinen Part. Mit < Part / Part > oder Shift+Pad wählst du den Part, den die Regler bearbeiten.",
           "In Trigger mode each pad plays its part. Use < Part / Part > or Shift+pad to choose the part the knobs edit.",
           ["part_prev", "part_next", "pad3"],
           [press("part_next", "Drücke Part >.", "Press Part >."), press("pad3", "Halte Shift und tippe Pad 3.", "Hold Shift and tap pad 3.", shift=True),
            state("current_part", "Part 3 ist jetzt gewählt.", "Part 3 is now selected.", value=3)])
    lesson(7, "Erstes Kick-Pattern erstellen", "First kick pattern",
           "Im Sequencer-Modus sind die 16 Pads die 16 Steps. Setze die Kick auf 1, 5, 9 und 13 (four-on-the-floor).",
           "In Sequencer mode the 16 pads are the 16 steps. Place the kick on 1, 5, 9 and 13 (four on the floor).",
           ["sequencer", "pad1", "pad5", "pad9", "pad13"],
           [press("sequencer", "Drücke Sequencer.", "Press Sequencer."),
            state("steps_on", "Aktiviere die Steps 1, 5, 9 und 13 für Part 1.", "Turn on steps 1, 5, 9 and 13 of part 1.", part=1, steps=[1, 5, 9, 13]),
            press("play", "Drücke Play.", "Press Play.")])
    lesson(8, "BPM einstellen", "Setting the tempo",
           "Halte Shift und drehe den Value-Regler oder tippe Tap im Takt. Tekk liegt meist zwischen 150 und 190 BPM.",
           "Hold Shift and turn the value dial, or tap Tap in time. Tekk is usually 150-190 BPM.",
           ["tap", "value", "shift"], [state("tempo_range", "Stelle das Tempo auf 165-180 BPM.", "Set the tempo to 165-180 BPM.", min=165, max=180)])
    lesson(9, "Hi-Hats hinzufügen", "Adding hi-hats",
           "Wähle Part 7 (Closed Hat) und setze Offbeats: Steps 3, 7, 11, 15.",
           "Select part 7 (closed hat) and set off-beats: steps 3, 7, 11, 15.",
           ["pad7", "sequencer"], [state("steps_on", "Steps 3, 7, 11, 15 auf Part 7.", "Steps 3, 7, 11, 15 on part 7.", part=7, steps=[3, 7, 11, 15])])
    lesson(10, "Bassline erstellen", "Creating a bassline",
           "Die typische Tekk-Bassline sitzt auf dem Offbeat zwischen den Kicks. Wähle Part 3 und setze 3, 7, 11, 15.",
           "The typical tekk bass sits on the off-beat between kicks. Select part 3 and set 3, 7, 11, 15.",
           ["pad3", "sequencer"], [state("steps_on", "Steps 3, 7, 11, 15 auf Part 3.", "Steps 3, 7, 11, 15 on part 3.", part=3, steps=[3, 7, 11, 15])], "CLT 02")
    lesson(11, "Pitch verändern", "Changing pitch",
           "Pitch/Glide verändert die Tonhöhe in Halbtönen, mit Shift die Glide-Zeit.",
           "Pitch/Glide changes the pitch in semitones; with Shift it sets the glide time.",
           ["pitch_glide"], [knob("pitch_glide", "Stimme die Kick um -2 bis -5 Halbtöne tiefer.", "Tune the kick down by -2 to -5 semitones.", "pitch", -5, -2)])
    lesson(12, "Filter verwenden", "Using the filter",
           "LPF lässt Tiefen durch, HPF Höhen, BPF ein Band. Der Filter-Regler setzt die Cutoff-Frequenz.",
           "LPF passes lows, HPF passes highs, BPF a band. The Filter knob sets the cutoff.",
           ["filter", "lpf", "hpf", "bpf"], [press("hpf", "Wähle HPF.", "Select HPF."), knob("filter", "Öffne/schließe den Filter.", "Sweep the filter.", "cutoff"),
                                             press("lpf", "Zurück zu LPF.", "Back to LPF.")])
    lesson(13, "Resonance einstellen", "Setting resonance",
           "Resonance betont die Cutoff-Frequenz - für Acid-Sounds hoch einstellen.",
           "Resonance emphasises the cutoff frequency - set it high for acid sounds.",
           ["resonance"], [knob("resonance", "Stelle Resonance über 90.", "Set resonance above 90.", "resonance", 90, 127)])
    lesson(14, "Distortion verwenden", "Using distortion",
           "Verzerrung kommt bei der electribe aus dem Insert FX. Wähle mit dem Insert-FX-Regler 'Distortion' und schalte IFX On.",
           "On the electribe distortion comes from the insert effect. Choose 'Distortion' with the Insert FX knob and switch IFX On.",
           ["insert_fx", "ifx_on", "ifx_edit"], [knob("insert_fx", "Wähle IFX-Typ 4-9 (Drive bis Fold Back).", "Choose IFX type 4-9 (Drive to Fold Back).", "ifxType", 4, 9),
                                                  press("ifx_on", "Schalte IFX On.", "Switch IFX On."), knob("ifx_edit", "Erhöhe den Edit-Regler.", "Raise the Edit knob.", "ifxEdit")])
    lesson(15, "Insert FX verwenden", "Using insert effects",
           "Jeder Part hat einen eigenen Insert-Effekt (38 Typen). Probiere Delay auf der Clap.",
           "Every part has its own insert effect (38 types). Try a delay on the clap.",
           ["insert_fx", "ifx_on"], [knob("insert_fx", "Wähle einen Delay-Typ (27-29).", "Choose a delay type (27-29).", "ifxType", 27, 29)])
    lesson(16, "Master FX verwenden", "Using master effects",
           "Master FX wirkt auf alle Parts mit MFX Send. Drücke Master FX und streiche über das Touchpad.",
           "The master effect processes all parts with MFX Send. Press Master FX and swipe the touch pad.",
           ["master_fx", "touchpad", "mfx_hold"], [press("master_fx", "Drücke Master FX.", "Press Master FX."),
                                                    state("touchpad_used", "Berühre das Touchpad während das Pattern läuft.", "Touch the pad while the pattern plays.")])
    lesson(17, "XY-Touchpad bedienen", "Using the XY touch pad",
           "X und Y steuern zwei Parameter gleichzeitig. MFX Hold hält den Effekt nach dem Loslassen.",
           "X and Y control two parameters at once. MFX Hold keeps the effect after you lift your finger.",
           ["touchpad", "mfx_hold"], [press("mfx_hold", "Drücke MFX Hold.", "Press MFX Hold."), state("touchpad_used", "Berühre das Touchpad.", "Touch the pad.")])
    lesson(18, "Keyboard-Modus verwenden", "Keyboard mode",
           "Im Keyboard-Modus spielen die Pads Töne der eingestellten Tonleiter.",
           "In Keyboard mode the pads play notes of the selected scale.",
           ["keyboard"], [press("keyboard", "Drücke Keyboard.", "Press Keyboard."), press("pad1", "Spiele Pad 1.", "Play pad 1."),
                          press("pad9", "Spiele Pad 9 (eine Oktave höher).", "Play pad 9 (an octave higher).")])
    lesson(19, "Chord-Modus verwenden", "Chord mode",
           "Im Chord-Modus spielt jedes Pad einen Akkord aus der Tonleiter.",
           "In Chord mode each pad plays a chord built from the scale.",
           ["chord"], [press("chord", "Drücke Chord.", "Press Chord."), press("pad1", "Spiele einen Akkord.", "Play a chord.")])
    lesson(20, "Step Jump verwenden", "Step Jump",
           "Step Jump springt bei laufendem Pattern sofort zu einem Step - ideal für Stotter-Effekte.",
           "Step Jump jumps to a step while the pattern plays - great for stutter tricks.",
           ["step_jump"], [press("step_jump", "Drücke Step Jump.", "Press Step Jump."), press("pad9", "Tippe Pad 9.", "Tap pad 9.")])
    lesson(21, "Gate Arpeggiator verwenden", "Gate arpeggiator",
           "Gate Arp spielt den Part rhythmisch zerhackt im Tempo, gesteuert über das Touchpad.",
           "Gate Arp retriggers the part rhythmically in time, played from the touch pad.",
           ["gate_arp", "touchpad"], [press("gate_arp", "Drücke Gate Arp.", "Press Gate Arp."), state("touchpad_used", "Spiele auf dem Touchpad.", "Play the touch pad.")])
    lesson(22, "Motion Sequencing aufnehmen", "Recording motion sequences",
           "Bei laufendem Pattern Rec drücken und einen Regler drehen - die Bewegung wird pro Step gespeichert.",
           "Press Rec while the pattern plays and turn a knob - the movement is stored per step.",
           ["rec", "filter"], [press("play", "Starte das Pattern.", "Start the pattern."), press("rec", "Drücke Rec.", "Press Rec."),
                               knob("filter", "Drehe den Filter während einer Runde.", "Turn the filter during one loop.", "cutoff"),
                               state("motion_recorded", "Motion für Cutoff wurde aufgenommen.", "Cutoff motion was recorded.", param="cutoff")])
    lesson(23, "Parts stummschalten", "Muting parts",
           "Halte Part Mute und tippe die Pads der Parts, die stumm sein sollen.",
           "Hold Part Mute and tap the pads of the parts you want to mute.",
           ["part_mute"], [press("part_mute", "Drücke Part Mute.", "Press Part Mute."), state("part_muted", "Schalte Part 7 stumm.", "Mute part 7.", part=7)])
    lesson(24, "Patterns speichern", "Saving patterns",
           "Write drücken, Ziel wählen, mit Write bestätigen. Ohne Speichern geht die Bearbeitung beim Wechsel verloren.",
           "Press Write, choose the destination and confirm with Write. Edits are lost on pattern change if not written.",
           ["write"], [press("write", "Drücke Write.", "Press Write."), press("write", "Bestätige mit Write.", "Confirm with Write."),
                       state("pattern_saved", "Pattern gespeichert.", "Pattern saved.")])
    lesson(25, "Patterns wechseln", "Switching patterns",
           "Drehe den Value-Regler: bei laufender Wiedergabe wechselt das Pattern am Ende des aktuellen Patterns.",
           "Turn the value dial: during playback the pattern changes at the end of the current one.",
           ["value"], [knob("value", "Wähle das nächste Pattern.", "Select the next pattern."), state("pattern_changed", "Warte auf den Wechsel.", "Wait for the switch.")])
    lesson(26, "Pattern-Chaining verwenden", "Pattern chaining",
           "Seit Firmware 2.0 kann jedes Pattern ein Folgepattern (Chain To) und Wiederholungen haben. Chain muss in den Global-Einstellungen aktiv sein.",
           "Since firmware 2.0 every pattern can chain to another pattern with repeats. Chaining must be enabled globally.",
           ["menu_enter", "value"], [press("menu_enter", "Öffne das Menü.", "Open the menu."), state("chain_set", "Setze Chain To auf ein anderes Pattern.", "Set Chain To to another pattern.")])
    lesson(27, "Hardtekk-Kick erstellen", "Building a hardtekk kick",
           "Wähle eine Distorted Kick (51-80), stimme sie mit Pitch, setze Hard Clip als IFX und schneide die Tiefen nicht ab.",
           "Choose a distorted kick (51-80), tune it with Pitch, add Hard Clip as IFX and keep the low end.",
           ["sample", "pitch_glide", "insert_fx"], [knob("sample", "Sample 51-80 wählen.", "Choose sample 51-80.", "sample", 51, 80),
                                                    knob("insert_fx", "IFX Hard Clip (8) wählen.", "Choose IFX Hard Clip (8).", "ifxType", 8, 8)])
    lesson(28, "Einen Tekk-Drop erstellen", "Creating a tekk drop",
           "Ein Drop braucht Kick, Offbeat-Bass, Clap auf 2 und 4 und eine Screech-Melodie. Lade das Beispiel und schalte Parts nacheinander ein.",
           "A drop needs kick, off-beat bass, clap on 2 and 4 and a screech riff. Load the example and unmute parts one by one.",
           ["part_mute", "pad1", "pad3", "pad5", "pad11"], [state("part_unmuted", "Schalte Part 11 (Screech) ein.", "Unmute part 11 (screech).", part=11)], "HTK 01")
    lesson(29, "Eine Live-Performance spielen", "Playing live",
           "Kombiniere Part Mute, Master FX (Beat Repeat, Tape Stop) und Patternwechsel.",
           "Combine part mute, master effects (beat repeat, tape stop) and pattern changes.",
           ["part_mute", "touchpad", "value"], [state("touchpad_used", "Nutze Beat Repeat auf dem Touchpad.", "Use beat repeat on the pad."),
                                                 state("pattern_changed", "Wechsle das Pattern.", "Change pattern.")])
    lesson(30, "Einen vollständigen Track produzieren", "Producing a full track",
           "Baue Intro, Build-up, Drop, Break, Build-up 2, Drop 2 und Outro als Patterns und verkette sie.",
           "Build intro, build-up, drop, break, build-up 2, drop 2 and outro as patterns and chain them.",
           ["write", "value", "menu_enter"], [state("patterns_written", "Speichere mindestens 3 Patterns.", "Write at least 3 patterns.", count=3)])
    return {"format": "electribesim-lessons", "version": 1, "lessons": L}


# ----------------------------------------------------------------------------- main
def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as fh:
        json.dump(data, fh, indent=1, ensure_ascii=False)


def main():
    pat_dir = os.path.join(ASSETS, "patterns")
    song_dir = os.path.join(ASSETS, "songs")
    for d in (pat_dir, song_dir):
        if os.path.isdir(d):
            for f in os.listdir(d):
                if f.endswith(".json"):
                    os.remove(os.path.join(d, f))
    # 60 demo patterns: 5 per style, spread over the requested BPM range
    bpm_cycle = [150, 160, 170, 175, 180, 185, 190, 200, 210, 220]
    n = 0
    index = []
    for si, style in enumerate(STYLES):
        for k in range(5):
            seed = 1000 + si * 50 + k
            cfg = STYLES[style]
            bpm = cfg["bpms"][k % len(cfg["bpms"])]
            if style in ("Frenchcore",):
                bpm = [200, 210, 220, 210, 200][k]
            bars = [4, 2, 4, 1, 4][k]
            section = ["drop", "drop", "drop2", "drop", "build"][k]
            p = build_pattern(style, k + 1, seed, bpm=bpm, bars=bars, section=section)
            n += 1
            fname = f"{n:03d}_{STYLE_CODES[style].lower()}_{k + 1:02d}.json"
            write_json(os.path.join(pat_dir, fname), p)
            index.append({"number": n, "file": fname, "name": p["name"], "style": style, "tempo": p["tempo"]})
    with open(os.path.join(ASSETS, "patterns_index.json"), "w") as fh:
        json.dump(index, fh, indent=1)
    used_bpms = sorted({int(p["tempo"]) for p in index})
    # songs
    songs = []
    for i, (title, style, bpm) in enumerate(SONG_PLAN):
        s = build_song(title, style, bpm, 7000 + i)
        fname = f"{i + 1:02d}_{title.lower().replace(' ', '_')}.json"
        write_json(os.path.join(song_dir, fname), s)
        songs.append({"file": fname, "name": title, "style": style, "tempo": bpm})
    with open(os.path.join(ASSETS, "songs_index.json"), "w") as fh:
        json.dump(songs, fh, indent=1)
    write_json(os.path.join(ASSETS, "presets", "kick_presets.json"), kick_presets())
    write_json(os.path.join(ASSETS, "presets", "synth_presets.json"), synth_presets())
    write_json(os.path.join(ASSETS, "lessons", "lessons.json"), lessons())
    print(f"patterns: {n} (BPMs {used_bpms}), songs: {len(songs)}, kick presets: {len(kick_presets()['presets'])}, "
          f"synth presets: {len(synth_presets()['presets'])}, lessons: {len(lessons()['lessons'])}")


if __name__ == "__main__":
    main()
