// Part parameter table: ids, display names, ranges and defaults.
// All part parameters are stored as int16 values in PartParams::v[] which makes
// commands, motion sequencing and (de)serialisation fully generic.
#pragma once

#include <cstdint>
#include <cstring>

namespace e2 {

enum ParamId : uint8_t {
    P_SAMPLE = 0,
    P_PITCH,        // semitones
    P_GLIDE,
    P_START,        // sample start point
    P_REVERSE,
    P_FILTER_TYPE,  // 0 LPF, 1 HPF, 2 BPF
    P_CUTOFF,
    P_RESONANCE,
    P_EG_INT,
    P_MOD_TYPE,     // 1..72
    P_MOD_DEPTH,
    P_MOD_SPEED,
    P_BPM_SYNC,
    P_LEVEL,
    P_PAN,
    P_ATTACK,
    P_DECAY,        // Decay/Release
    P_AMP_EG,
    P_IFX_ON,
    P_IFX_TYPE,     // 1..38
    P_IFX_EDIT,
    P_MFX_SEND,
    P_VOICE_ASSIGN, // 0 Mono1, 1 Mono2, 2 Poly1, 3 Poly2
    P_MOTION_SEQ,   // 0 Off, 1 Smooth, 2 Trig Hold
    P_PRIORITY,     // 0 Normal, 1 High
    P_PAD_VELOCITY, // 0 Off, 1 On
    P_SCALE_MODE,   // 0 Off, 1 On
    P_COUNT
};

struct ParamInfo {
    const char* key;      // JSON / API key
    const char* label;    // LCD label (original style)
    int16_t min, max, def;
    bool motion;          // can be motion-recorded
};

// clang-format off
inline const ParamInfo kParamInfo[P_COUNT] = {
    {"sample",      "Sample",        1, 999,  1, false},
    {"pitch",       "Pitch",       -63,  63,  0, true },
    {"glide",       "Glide",         0, 127,  0, true },
    {"start",       "Start Point",   0,1023,  0, true },
    {"reverse",     "Reverse",       0,   1,  0, true },
    {"filterType",  "Filter Type",   0,   2,  0, false},
    {"cutoff",      "Cutoff",        0, 127,127, true },
    {"resonance",   "Resonance",     0, 127,  0, true },
    {"egInt",       "EG Int",      -63,  63,  0, true },
    {"modType",     "Mod Type",      1,  72,  1, false},
    {"modDepth",    "Mod Depth",     0, 127,  0, true },
    {"modSpeed",    "Mod Speed",     0, 127, 64, true },
    {"bpmSync",     "BPM Sync",      0,   1,  1, false},
    {"level",       "Level",         0, 127,100, true },
    {"pan",         "Pan",         -63,  63,  0, true },
    {"attack",      "Attack",        0, 127,  0, true },
    {"decay",       "Decay/Release", 0, 127,127, true },
    {"ampEg",       "Amp EG",        0,   1,  0, true },
    {"ifxOn",       "IFX On",        0,   1,  0, true },
    {"ifxType",     "IFX Type",      1,  38,  1, false},
    {"ifxEdit",     "IFX Edit",      0, 127, 64, true },
    {"mfxSend",     "MFX Send",      0,   1,  0, false},
    {"voiceAssign", "Voice Assign",  0,   3,  2, false},
    {"motionSeq",   "Motion Seq",    0,   2,  1, false},
    {"priority",    "Part Priority", 0,   1,  0, false},
    {"padVelocity", "Pad Velocity",  0,   1,  0, false},
    {"scaleMode",   "Scale Mode",    0,   1,  1, false},
};
// clang-format on

inline int paramByKey(const char* key) {
    for (int i = 0; i < P_COUNT; ++i)
        if (std::strcmp(kParamInfo[i].key, key) == 0) return i;
    return -1;
}

inline int16_t clampParam(int id, int value) {
    const ParamInfo& p = kParamInfo[id];
    if (value < p.min) value = p.min;
    if (value > p.max) value = p.max;
    return static_cast<int16_t>(value);
}

// Pattern level parameters ------------------------------------------------
enum Beat : uint8_t { BEAT_16 = 0, BEAT_32, BEAT_8TRI, BEAT_16TRI };

}  // namespace e2
