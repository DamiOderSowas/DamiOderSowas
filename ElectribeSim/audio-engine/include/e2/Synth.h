// Sample synthesizer (extended mode): renders notes into samples that can be
// placed on any part ("Synthesizer für eigene Samples und Instrumente").
#pragma once

#include <memory>
#include <string>

#include "Json.h"
#include "Sample.h"

namespace e2 {

enum SynthWave : int { SW_SINE = 0, SW_SQUARE, SW_SAW, SW_TRIANGLE, SW_NOISE };
enum SynthMode : int { SM_NORMAL = 0, SM_ACID, SM_SCREECH, SM_BASS, SM_LEAD };
enum SynthFilter : int { SF_LP = 0, SF_HP, SF_BP, SF_LADDER };
enum LfoDest : int { LD_NONE = 0, LD_PITCH, LD_CUTOFF, LD_AMP, LD_FM };

struct SynthPatch {
    std::string name = "Init";
    int mode = SM_NORMAL;
    int osc1 = SW_SAW, osc2 = SW_SQUARE;
    float osc2Semis = 0.0f, osc2Cents = 7.0f, oscMix = 0.5f;   // 0 = osc1 only
    float subLevel = 0.0f, noiseLevel = 0.0f;
    float fmAmount = 0.0f, fmRatio = 2.0f;                      // osc2 -> osc1 phase modulation
    int unison = 1;                                             // 1..7
    float unisonDetune = 0.15f;                                 // semitones spread
    float glide = 0.0f;                                         // s, from glideFrom semis
    float glideFrom = 0.0f;
    float attack = 0.003f, decay = 0.25f, sustain = 0.7f, release = 0.15f;
    int filter = SF_LP;
    float cutoff = 4000.0f, resonance = 0.2f, filterEnv = 0.0f; // filterEnv in Hz added at env peak
    float filterDecay = 0.2f;
    float lfoRate = 5.0f, lfoDepth = 0.0f;
    int lfoDest = LD_NONE;
    float pitchEnv = 0.0f, pitchEnvDecay = 0.05f;              // semis
    float drive = 0.0f;                                         // 0..1
    float volume = 0.0f;                                        // dB
};

SynthPatch synthFromJson(const Json& j);
Json synthToJson(const SynthPatch& p);
// gateSeconds: note length before release
std::unique_ptr<Sample> renderSynthNote(const SynthPatch& p, int midiNote, float gateSeconds, float sampleRate = 44100.0f,
                                        uint32_t seed = 7);

}  // namespace e2
