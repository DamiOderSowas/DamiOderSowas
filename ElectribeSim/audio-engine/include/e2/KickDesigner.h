// Hardtekk Kick Designer: layered kick synthesis (transient, punch, body,
// distortion and tail layers).  Parameter model identical to
// tools/generate_kicks.py so factory kicks and presets share one vocabulary.
#pragma once

#include <cstdint>
#include <memory>
#include <string>
#include <vector>

#include "Json.h"
#include "Sample.h"

namespace e2 {

struct KickParams {
    float length = 0.6f, startFreq = 600.0f, endFreq = 52.0f, pitchDecay = 0.035f, pitchCurve = 1.0f;
    float attack = 0.5f;           // ms
    float click = 0.4f, clickTone = 3500.0f;
    float punch = 0.6f;
    float body = 1.0f, bodyDecay = 0.25f;
    float tail = 0.0f, tailPitch = 50.0f, tailLength = 0.35f, tailDelay = 0.04f;
    float distortion = 0.0f, saturation = 0.2f, drive = 2.0f;
    float hardClip = 0.0f, softClip = 0.5f, fold = 0.0f;
    float compression = 0.3f;
    float eqLow = 0.0f, eqMid = 0.0f, eqHigh = 0.0f, bassBoost = 0.0f, lowpass = 16000.0f;
    float stereoWidth = 0.0f, volume = 0.0f;
};

struct KickParamDesc {
    const char* key;
    float KickParams::*field;
    float min, max;
    const char* unit;
};
extern const KickParamDesc kKickParamDesc[];
extern const int kNumKickParams;

KickParams kickFromJson(const Json& j);
Json kickToJson(const KickParams& p);

// Renders a kick at the given sample rate. Output is peak normalised to -1 dBFS.
std::unique_ptr<Sample> renderKick(const KickParams& p, float sampleRate = 44100.0f, uint32_t seed = 1);
// Random but musically constrained kick (style 0 = hardtekk ... 6 = experimental)
KickParams randomKick(uint32_t seed, int style);

}  // namespace e2
