// Pattern / song data model (fixed size, allocation free, safe to memcpy on the audio thread).
#pragma once

#include <array>
#include <cstdint>
#include <cstring>

#include "Constants.h"
#include "Params.h"

namespace e2 {

struct Step {
    uint8_t on = 0;
    uint8_t noteCount = 0;                 // 0..4
    uint8_t notes[kMaxNotesPerStep] = {kDefaultNote, 0, 0, 0};
    uint8_t velocity = 100;                // 1..127
    uint8_t gate = 72;                     // 0..96 (1/96 step), 97 = TIE
};

struct PartParams {
    int16_t v[P_COUNT];
    void reset() {
        for (int i = 0; i < P_COUNT; ++i) v[i] = kParamInfo[i].def;
    }
};

struct Part {
    PartParams params;
    Step steps[kMaxSteps];
    void reset() {
        params.reset();
        for (auto& s : steps) s = Step{};
    }
};

// One motion sequence lane: one parameter of one part, one value per step.
// value -32768 = "no data for this step" (keeps the knob value).
struct MotionLane {
    int8_t part = -1;       // -1 = unused lane
    uint8_t param = 0;      // ParamId
    uint8_t smooth = 1;     // interpolate between steps
    int16_t values[kMaxSteps];
    static constexpr int16_t kEmpty = -32768;
    void clear() {
        part = -1;
        param = 0;
        smooth = 1;
        for (auto& x : values) x = kEmpty;
    }
};

struct PatternParams {
    char name[20] = "Init Pattern";
    float tempo = 120.0f;   // 20.0 .. 300.0
    int8_t swing = 0;       // -48 .. +48
    uint8_t length = 1;     // bars 1..4
    uint8_t beat = BEAT_16;
    uint8_t key = 0;        // 0 = C
    uint8_t scale = 0;      // index into kScales
    uint8_t chordSet = 1;   // 1..5
    uint8_t gateArp = 1;    // 1..50
    uint8_t mfxType = 1;    // 1..32
    uint8_t mfxHold = 0;
    uint8_t alt1314 = 0;
    uint8_t alt1516 = 0;
    uint8_t grooveType = 0; // 0 = off
    uint8_t grooveDepth = 0;
    int8_t chainTo = -1;    // FW 2.0 pattern chain: target pattern (0-based) or -1
    uint8_t chainRepeat = 1;
    uint16_t muteMask = 0;  // bit n = part n muted
};

struct Pattern {
    PatternParams p;
    Part parts[kNumParts];
    MotionLane motion[kMaxMotionLanes];
    void reset() {
        p = PatternParams{};
        for (auto& part : parts) part.reset();
        for (auto& m : motion) m.clear();
    }
    int totalSteps() const { return p.length * kStepsPerBar; }
};

struct SongSection {
    int16_t pattern = 0;    // pattern slot index
    uint8_t repeats = 1;
    uint16_t muteMask = 0;  // additional mutes for this section
    float tempo = 0.0f;     // 0 = keep pattern tempo
    char name[16] = "";
};

struct Song {
    char name[24] = "Song";
    int sectionCount = 0;
    SongSection sections[kMaxSongSections];
};

}  // namespace e2
