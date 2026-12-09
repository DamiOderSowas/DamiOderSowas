// Insert (per part) and master effects.
//
// The electribe sampler offers 38 insert effect types and 32 master effect
// types (counts per Korg's specification).  The official type names could not
// be verified offline; the names below are ElectribeSim's own and are listed in
// docs/FIRMWARE_REFERENCE.md as an explicit deviation.  Every type processes
// audio with its own algorithm - there are no "visual only" effects.
#pragma once

#include <cstdint>

#include "Dsp.h"

namespace e2 {

enum FxAlgo : uint8_t {
    FX_COMP, FX_LIMITER, FX_DRIVE, FX_OVERDRIVE, FX_DISTORTION, FX_FUZZ, FX_HARDCLIP, FX_FOLD, FX_SATURATOR,
    FX_DECIMATOR, FX_BITCRUSH, FX_LOFI, FX_LPF, FX_HPF, FX_BPF, FX_NOTCH, FX_RESO_LPF, FX_TALK, FX_RING,
    FX_CHORUS, FX_FLANGER, FX_PHASER, FX_TREMOLO, FX_AUTOPAN, FX_DELAY, FX_PINGPONG, FX_TAPEDELAY,
    FX_REVERB, FX_BASSBOOST, FX_TREBLE, FX_PITCHSHIFT, FX_GRAIN, FX_PUMP, FX_WIDENER, FX_RUMBLE,
    FX_BEATREPEAT, FX_STUTTER, FX_TAPESTOP, FX_REVERSE, FX_GATER, FX_EQ3,
    FX_ALGO_COUNT
};

struct FxType {
    const char* name;
    FxAlgo algo;
    float p1;   // algorithm specific fixed parameter
    float p2;   // second fixed parameter (IFX: default "Y")
};

constexpr int kNumIfxTypes = 38;
constexpr int kNumMfxTypes = 32;
extern const FxType kIfxTypes[kNumIfxTypes];
extern const FxType kMfxTypes[kNumMfxTypes];

// Stereo effect processor; one instance per part (IFX) and one for the master (MFX).
class FxUnit {
public:
    void init(float sampleRate, float maxDelaySeconds);
    void setType(const FxType* t);       // resets state when the algorithm changes
    void reset();
    // x, y: 0..1 control values (IFX: x = Edit knob, y = type preset; MFX: touch pad).
    // engaged: MFX finger down / hold (rising edge captures loops); IFX always true.
    void process(float* l, float* r, int n, float x, float y, float tempo, bool engaged);
    const FxType* type() const { return type_; }

private:
    float sr_ = 44100.0f;
    const FxType* type_ = nullptr;
    Smoother sx_, sy_;
    DelayLine dl_[2];
    Reverb rev_;
    Svf svf_[4];
    Biquad bq_[6];
    Compressor comp_;
    Lfo lfo_;
    float phase_ = 0.0f, phase2_ = 0.0f, hold_[2] = {0, 0}, holdCount_ = 0.0f;
    float lp_[4] = {0, 0, 0, 0};
    // looper / tape stop / reverse state
    bool wasEngaged_ = false;
    float loopLen_ = 0.0f, loopPos_ = 0.0f, readDist_ = 0.0f, rate_ = 1.0f, xfade_ = 0.0f;
    uint32_t noise_ = 12345u;
    float pumpPhase_ = 0.0f;
    void processSample(float& l, float& r, float x, float y, float tempo, bool engaged, bool edge);
};

}  // namespace e2
