#include "e2/Tables.h"

#include <cstdio>
#include <cstring>

namespace e2 {

namespace {
struct ModTable {
    ModType t[kNumModTypes];
    ModTable() {
        static const char* destName[] = {"Pitch", "Cutoff", "Amp", "Pan", "IFX"};
        static const uint8_t destBit[] = {MD_PITCH, MD_CUTOFF, MD_AMP, MD_PAN, MD_IFX};
        static const char* shapeName[] = {"Saw", "Sqr", "Tri", "S&H", "Rnd"};
        static const LfoShape shapes[] = {LFO_SAW, LFO_SQUARE, LFO_TRIANGLE, LFO_SH, LFO_RANDOM};
        int n = 0;
        // 1..25 free running LFOs, 26..50 key synced LFOs
        for (int ks = 0; ks < 2; ++ks)
            for (int d = 0; d < 5; ++d)
                for (int s = 0; s < 5; ++s) {
                    ModType& m = t[n++];
                    std::snprintf(m.name, sizeof m.name, "%s %s%s", destName[d], shapeName[s], ks ? " KS" : "");
                    m.dest = destBit[d];
                    m.shape = shapes[s];
                    m.keySync = ks != 0;
                    m.oneShot = false;
                }
        // 51..65 one-shot envelope types
        static const char* osName[] = {"EG Dec", "EG Rise", "EG Saw"};
        static const LfoShape osShape[] = {LFO_EXP_DECAY, LFO_RAMP_UP, LFO_SAW};
        for (int d = 0; d < 5; ++d)
            for (int s = 0; s < 3; ++s) {
                ModType& m = t[n++];
                std::snprintf(m.name, sizeof m.name, "%s %s", destName[d], osName[s]);
                m.dest = destBit[d];
                m.shape = osShape[s];
                m.keySync = true;
                m.oneShot = true;
            }
        // 66..72 combined destinations
        struct C { const char* name; uint8_t dest; LfoShape sh; bool ks; bool os; };
        static const C combos[] = {
            {"Cut+Amp Tri", MD_CUTOFF | MD_AMP, LFO_TRIANGLE, false, false},
            {"Cut+Pan S&H", MD_CUTOFF | MD_PAN, LFO_SH, false, false},
            {"Pit+Cut Saw", MD_PITCH | MD_CUTOFF, LFO_SAW, true, false},
            {"Cut+IFX Sqr", MD_CUTOFF | MD_IFX, LFO_SQUARE, false, false},
            {"Amp+Pan Tri", MD_AMP | MD_PAN, LFO_TRIANGLE, false, false},
            {"Pit+Amp EG", MD_PITCH | MD_AMP, LFO_EXP_DECAY, true, true},
            {"All Rnd", MD_PITCH | MD_CUTOFF | MD_PAN, LFO_RANDOM, false, false},
        };
        for (const C& c : combos) {
            ModType& m = t[n++];
            std::snprintf(m.name, sizeof m.name, "%s", c.name);
            m.dest = c.dest;
            m.shape = c.sh;
            m.keySync = c.ks;
            m.oneShot = c.os;
        }
    }
};

struct ArpTable {
    GateArpPattern p[kNumGateArp];
    char names[kNumGateArp][20];
    ArpTable() {
        // procedurally defined but fixed set of 50 gate patterns
        static const char* rhythm[] = {
            "x-x-x-x-x-x-x-x-", "xxxxxxxxxxxxxxxx", "x--x--x--x--x-x-", "xx-xx-xx-xx-xx-x", "x-xxx-xxx-xxx-xx",
            "x---x---x---x---", "xx--xx--xx--xx--", "x-x--x-x--x-x-x-", "x--xx--xx--xx--x", "xxx-xxx-xxx-xxx-",
        };
        static const uint8_t divs[] = {4, 2, 8, 6, 3};
        static const char* divName[] = {"16", "8", "32", "16T", "8T"};
        int n = 0;
        for (int d = 0; d < 5; ++d)
            for (int r = 0; r < 10; ++r) {
                GateArpPattern& g = p[n];
                std::snprintf(names[n], sizeof names[n], "Gate %s-%02d", divName[d], r + 1);
                g.name = names[n];
                g.division = divs[d];
                g.length = 16;
                for (int c = 0; c < 16; ++c) {
                    const bool on = rhythm[r][c] == 'x';
                    g.gate[c] = on ? static_cast<uint8_t>(3 + ((c * 7 + r * 3) % 6)) : 0;
                    // patterns 6..10 of every division add octave jumps (arpeggio feel)
                    g.octave[c] = (r >= 5 && on) ? static_cast<int8_t>(((c / 2 + r) % 3) - 0) : 0;
                }
                ++n;
            }
    }
};
}  // namespace

const ModType& modType(int oneBased) {
    static ModTable table;
    int i = oneBased - 1;
    if (i < 0) i = 0;
    if (i >= kNumModTypes) i = kNumModTypes - 1;
    return table.t[i];
}

const GateArpPattern& gateArp(int oneBased) {
    static ArpTable table;
    int i = oneBased - 1;
    if (i < 0) i = 0;
    if (i >= kNumGateArp) i = kNumGateArp - 1;
    return table.p[i];
}

// clang-format off
const Scale kScales[kNumScales] = {
    {"Chromatic",       12, {0,1,2,3,4,5,6,7,8,9,10,11}},
    {"Ionian",           7, {0,2,4,5,7,9,11}},
    {"Dorian",           7, {0,2,3,5,7,9,10}},
    {"Phrygian",         7, {0,1,3,5,7,8,10}},
    {"Lydian",           7, {0,2,4,6,7,9,11}},
    {"Mixolydian",       7, {0,2,4,5,7,9,10}},
    {"Aeolian",          7, {0,2,3,5,7,8,10}},
    {"Locrian",          7, {0,1,3,5,6,8,10}},
    {"Harmonic Minor",   7, {0,2,3,5,7,8,11}},
    {"Melodic Minor",    7, {0,2,3,5,7,9,11}},
    {"Major Blues",      6, {0,2,3,4,7,9}},
    {"Minor Blues",      6, {0,3,5,6,7,10}},
    {"Diminished",       8, {0,2,3,5,6,8,9,11}},
    {"Combination Dim",  8, {0,1,3,4,6,7,9,10}},
    {"Major Pentatonic", 5, {0,2,4,7,9}},
    {"Minor Pentatonic", 5, {0,3,5,7,10}},
    {"Raga Bhairav",     7, {0,1,4,5,7,8,11}},
    {"Raga Gamanasrama", 7, {0,1,4,6,7,9,11}},
    {"Raga Todi",        7, {0,1,3,6,7,8,11}},
    {"Spanish",          8, {0,1,3,4,5,7,8,10}},
    {"Gypsy",            7, {0,2,3,6,7,8,11}},
    {"Arabian",          7, {0,2,4,5,6,8,10}},
    {"Egyptian",         5, {0,2,5,7,10}},
    {"Hawaiian",         7, {0,2,3,7,9,11}},
    {"Bali Pelog",       5, {0,1,3,7,8}},
    {"Japanese Miyako",  5, {0,1,5,7,8}},
    {"Ryukyu",           5, {0,4,5,7,11}},
    {"Wholetone",        6, {0,2,4,6,8,10}},
    {"Minor 3rd",        4, {0,3,6,9}},
    {"Major 3rd",        3, {0,4,8}},
    {"4th Interval",     3, {0,5,10}},
    {"5th Interval",     2, {0,7}},
    {"Octave",           1, {0}},
    {"Hardtekk Minor",   5, {0,1,3,7,8}},
    {"Phrygian Dominant",7, {0,1,4,5,7,8,10}},
    {"Hungarian Minor",  7, {0,2,3,6,7,8,11}},
};

const int8_t kChordIntervals[kNumChordSets][4] = {
    {0, 4, 7, 0},    // major triad
    {0, 3, 7, 0},    // minor triad
    {0, 4, 7, 11},   // major 7
    {0, 3, 7, 10},   // minor 7
    {0, 7, 12, 0},   // power chord
};
// clang-format on

int scaleNote(int rootNote, int scaleIndex, float x01, int octaves) {
    if (scaleIndex < 0 || scaleIndex >= kNumScales) scaleIndex = 0;
    const Scale& s = kScales[scaleIndex];
    const int total = s.count * octaves + 1;
    int idx = static_cast<int>(clampf(x01, 0.0f, 0.9999f) * static_cast<float>(total));
    const int oct = idx / s.count;
    const int deg = idx % s.count;
    return rootNote + 12 * oct + s.steps[deg];
}

}  // namespace e2
