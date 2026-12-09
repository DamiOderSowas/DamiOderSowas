// Lookup tables: modulation types, scales, chords, gate arpeggiator patterns.
#pragma once

#include <cstdint>

#include "Dsp.h"

namespace e2 {

enum ModDest : uint8_t { MD_PITCH = 1, MD_CUTOFF = 2, MD_AMP = 4, MD_PAN = 8, MD_IFX = 16 };

struct ModType {
    char name[24];
    uint8_t dest;      // bit mask of ModDest
    LfoShape shape;
    bool keySync;      // restart on note on
    bool oneShot;      // envelope like (runs once)
};

constexpr int kNumModTypes = 72;   // [HW] count per Korg spec; names are ElectribeSim's own
const ModType& modType(int oneBased);

struct Scale {
    const char* name;
    uint8_t count;
    uint8_t steps[12];
};
constexpr int kNumScales = 36;
extern const Scale kScales[kNumScales];

constexpr int kNumChordSets = 5;
// chord intervals for the 16 pads in Chord mode, per chord set
extern const int8_t kChordIntervals[kNumChordSets][4];

// Gate arpeggiator: 50 rhythmic gate patterns. Each pattern is 16 cells at the
// given resolution; a cell value 0 = rest, 1..9 = gate length in tenths,
// and an octave offset per cell.
struct GateArpPattern {
    const char* name;
    uint8_t division;     // cells per beat (2 = 1/8, 4 = 1/16, 8 = 1/32, 3/6 = triplets)
    uint8_t length;       // cells 1..16
    uint8_t gate[16];
    int8_t octave[16];
};
constexpr int kNumGateArp = 50;
const GateArpPattern& gateArp(int oneBased);

// Quantise a 0..1 touch position to a note of a scale over `octaves` octaves.
int scaleNote(int rootNote, int scaleIndex, float x01, int octaves);

}  // namespace e2
