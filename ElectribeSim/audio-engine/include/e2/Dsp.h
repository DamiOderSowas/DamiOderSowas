// Real-time safe DSP primitives (no allocation after init, no locks).
#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace e2 {

constexpr float kPi = 3.14159265358979323846f;
constexpr float kTwoPi = 2.0f * kPi;

inline float clampf(float x, float lo, float hi) { return x < lo ? lo : (x > hi ? hi : x); }
inline float lerp(float a, float b, float t) { return a + (b - a) * t; }
inline float dbToGain(float db) { return std::pow(10.0f, db * 0.05f); }
inline float semitoneRatio(float st) { return std::exp2(st / 12.0f); }

// Fast tanh approximation (Pade), accurate to ~1e-3 in [-3,3], saturates outside.
inline float fastTanh(float x) {
    if (x > 3.0f) return 1.0f;
    if (x < -3.0f) return -1.0f;
    const float x2 = x * x;
    return x * (27.0f + x2) / (27.0f + 9.0f * x2);
}

// Map 0..127 cutoff knob to Hz (exponential, 20 Hz .. 20 kHz).
inline float cutoffToHz(float knob) { return 20.0f * std::pow(1000.0f, clampf(knob, 0.0f, 127.0f) / 127.0f); }

// Map 0..127 time knob to seconds (exponential, 1 ms .. 10 s).
inline float knobToSeconds(float knob, float minS = 0.001f, float maxS = 10.0f) {
    return minS * std::pow(maxS / minS, clampf(knob, 0.0f, 127.0f) / 127.0f);
}

// One pole smoother for zipper-free parameter changes.
struct Smoother {
    float value = 0.0f, target = 0.0f, coef = 0.0f;
    void init(float sampleRate, float timeMs, float start = 0.0f) {
        coef = std::exp(-1.0f / (sampleRate * timeMs * 0.001f));
        value = target = start;
    }
    void set(float t) { target = t; }
    void snap(float t) { value = target = t; }
    float next() { value = target + (value - target) * coef; return value; }
};

// Topology preserving transform state variable filter (Zavalishin).
struct Svf {
    float ic1 = 0.0f, ic2 = 0.0f;
    float g = 0.0f, k = 1.4f, a1 = 0.0f, a2 = 0.0f, a3 = 0.0f;
    void reset() { ic1 = ic2 = 0.0f; }
    void set(float hz, float res01, float sampleRate) {
        hz = clampf(hz, 10.0f, sampleRate * 0.45f);
        g = std::tan(kPi * hz / sampleRate);
        k = 2.0f - 1.96f * clampf(res01, 0.0f, 1.0f);
        a1 = 1.0f / (1.0f + g * (g + k));
        a2 = g * a1;
        a3 = g * a2;
    }
    void copyCoeffs(const Svf& o) { g = o.g; k = o.k; a1 = o.a1; a2 = o.a2; a3 = o.a3; }
    // mode 0 LP, 1 HP, 2 BP
    inline float process(float x, int mode) {
        const float v3 = x - ic2;
        const float v1 = a1 * ic1 + a2 * v3;
        const float v2 = ic2 + a2 * ic1 + a3 * v3;
        ic1 = 2.0f * v1 - ic1;
        ic2 = 2.0f * v2 - ic2;
        if (!std::isfinite(ic1) || !std::isfinite(ic2)) { ic1 = ic2 = 0.0f; return 0.0f; }
        switch (mode) {
            case 1: return x - k * v1 - v2;
            case 2: return v1 * k;  // unity gain at centre
            default: return v2;
        }
    }
};

// RBJ biquad.
struct Biquad {
    float b0 = 1, b1 = 0, b2 = 0, a1 = 0, a2 = 0, z1 = 0, z2 = 0;
    void reset() { z1 = z2 = 0.0f; }
    inline float process(float x) {
        const float y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        return y;
    }
    void peaking(float sr, float f, float q, float gainDb) {
        const float A = std::pow(10.0f, gainDb / 40.0f), w = kTwoPi * f / sr, al = std::sin(w) / (2 * q), c = std::cos(w);
        norm(1 + al * A, -2 * c, 1 - al * A, 1 + al / A, -2 * c, 1 - al / A);
    }
    void lowShelf(float sr, float f, float gainDb) {
        const float A = std::pow(10.0f, gainDb / 40.0f), w = kTwoPi * f / sr, c = std::cos(w), s = std::sin(w);
        const float al = s / 2 * std::sqrt(2.0f), sq = 2 * std::sqrt(A) * al;
        norm(A * ((A + 1) - (A - 1) * c + sq), 2 * A * ((A - 1) - (A + 1) * c), A * ((A + 1) - (A - 1) * c - sq),
             (A + 1) + (A - 1) * c + sq, -2 * ((A - 1) + (A + 1) * c), (A + 1) + (A - 1) * c - sq);
    }
    void highShelf(float sr, float f, float gainDb) {
        const float A = std::pow(10.0f, gainDb / 40.0f), w = kTwoPi * f / sr, c = std::cos(w), s = std::sin(w);
        const float al = s / 2 * std::sqrt(2.0f), sq = 2 * std::sqrt(A) * al;
        norm(A * ((A + 1) + (A - 1) * c + sq), -2 * A * ((A - 1) + (A + 1) * c), A * ((A + 1) + (A - 1) * c - sq),
             (A + 1) - (A - 1) * c + sq, 2 * ((A - 1) - (A + 1) * c), (A + 1) - (A - 1) * c - sq);
    }
    void notch(float sr, float f, float q) {
        const float w = kTwoPi * f / sr, al = std::sin(w) / (2 * q), c = std::cos(w);
        norm(1, -2 * c, 1, 1 + al, -2 * c, 1 - al);
    }
    void allpass(float sr, float f, float q) {
        const float w = kTwoPi * f / sr, al = std::sin(w) / (2 * q), c = std::cos(w);
        norm(1 - al, -2 * c, 1 + al, 1 + al, -2 * c, 1 - al);
    }

private:
    void norm(float nb0, float nb1, float nb2, float na0, float na1, float na2) {
        b0 = nb0 / na0; b1 = nb1 / na0; b2 = nb2 / na0; a1 = na1 / na0; a2 = na2 / na0;
    }
};

// Fixed capacity delay line; buffer allocated by init() (call outside the audio thread).
struct DelayLine {
    std::vector<float> buf;
    int mask = 0, w = 0;
    void init(int maxSamples) {
        int n = 1;
        while (n < maxSamples + 4) n <<= 1;
        buf.assign(static_cast<size_t>(n), 0.0f);
        mask = n - 1;
        w = 0;
    }
    void clear() { std::fill(buf.begin(), buf.end(), 0.0f); }
    int capacity() const { return mask - 3; }
    inline void push(float x) { buf[static_cast<size_t>(w)] = x; w = (w + 1) & mask; }
    // fractional read, d in samples (>= 1)
    inline float read(float d) const {
        const float rp = static_cast<float>(w) - d;
        const int i = static_cast<int>(std::floor(rp));
        const float f = rp - static_cast<float>(i);
        const float a = buf[static_cast<size_t>(i & mask)], b = buf[static_cast<size_t>((i + 1) & mask)];
        return a + (b - a) * f;
    }
    inline float readInt(int d) const { return buf[static_cast<size_t>((w - d) & mask)]; }
};

// Attack / Decay(-Release) envelope generator.
//  oneShot  : attack -> decay to zero (Amp EG off, drum style). decayS >= 9.9 s means hold.
//  gated    : attack -> sustain 1 while gate -> release (Amp EG on).
struct Envelope {
    enum Stage : uint8_t { Idle, Attack, Decay, Sustain, Release, Kill };
    Stage stage = Idle;
    float value = 0.0f, attackInc = 1.0f, decayCoef = 0.0f, releaseCoef = 0.0f, killInc = 0.0f;
    bool gated = false, hold = false;
    void start(float sr, float attackS, float decayS, bool gatedMode) {
        gated = gatedMode;
        attackInc = attackS <= 0.0005f ? 1.0f : 1.0f / (attackS * sr);
        hold = !gatedMode && decayS >= 9.9f;
        decayCoef = std::exp(-1.0f / (std::max(decayS, 0.001f) * sr / 4.6f));
        releaseCoef = decayCoef;
        stage = Attack;
        value = attackInc >= 1.0f ? 1.0f : 0.0f;
    }
    void release() {
        if (stage == Idle || stage == Kill) return;
        if (gated) stage = Release;
    }
    // fast fade for voice stealing / mono retrigger (approx 3 ms)
    void kill(float sr) {
        if (stage == Idle) return;
        killInc = value / (0.003f * sr) + 1e-6f;
        stage = Kill;
    }
    inline float next() {
        switch (stage) {
            case Attack:
                value += attackInc;
                if (value >= 1.0f) { value = 1.0f; stage = gated ? Sustain : Decay; }
                break;
            case Decay:
                if (!hold) {
                    value *= decayCoef;
                    if (value < 1e-4f) { value = 0.0f; stage = Idle; }
                }
                break;
            case Sustain: break;
            case Release:
                value *= releaseCoef;
                if (value < 1e-4f) { value = 0.0f; stage = Idle; }
                break;
            case Kill:
                value -= killInc;
                if (value <= 0.0f) { value = 0.0f; stage = Idle; }
                break;
            case Idle: break;
        }
        return value;
    }
    bool active() const { return stage != Idle; }
};

enum LfoShape : uint8_t { LFO_SAW = 0, LFO_SQUARE, LFO_TRIANGLE, LFO_SH, LFO_RANDOM, LFO_SINE, LFO_RAMP_UP, LFO_EXP_DECAY };

struct Lfo {
    float phase = 0.0f;
    float held = 0.0f, prev = 0.0f, nextRnd = 0.0f;
    uint32_t rng = 22222u;
    float rnd() {
        rng = rng * 1664525u + 1013904223u;
        return static_cast<float>(rng >> 8) / 8388608.0f - 1.0f;
    }
    void reset(float ph = 0.0f) { phase = ph; held = rnd(); prev = held; nextRnd = rnd(); }
    // returns -1..1 (bipolar)
    inline float tick(float inc, LfoShape shape, bool oneShot) {
        float out;
        switch (shape) {
            case LFO_SAW: out = 1.0f - 2.0f * phase; break;
            case LFO_RAMP_UP: out = 2.0f * phase - 1.0f; break;
            case LFO_SQUARE: out = phase < 0.5f ? 1.0f : -1.0f; break;
            case LFO_TRIANGLE: out = phase < 0.5f ? 4.0f * phase - 1.0f : 3.0f - 4.0f * phase; break;
            case LFO_SH: out = held; break;
            case LFO_RANDOM: out = lerp(prev, nextRnd, phase); break;
            case LFO_EXP_DECAY: out = 2.0f * std::exp(-5.0f * phase) - 1.0f; break;
            default: out = std::sin(kTwoPi * phase); break;
        }
        phase += inc;
        if (phase >= 1.0f) {
            if (oneShot) { phase = 0.99999f; }
            else {
                phase -= std::floor(phase);
                held = rnd();
                prev = nextRnd;
                nextRnd = rnd();
            }
        }
        return out;
    }
};

// Simple Schroeder/Freeverb style stereo reverb with preallocated buffers.
struct Reverb {
    static constexpr int kCombs = 6, kAps = 3;
    DelayLine combL[kCombs], combR[kCombs], apL[kAps], apR[kAps];
    int combLen[kCombs] = {1116, 1188, 1277, 1356, 1422, 1491};
    int apLen[kAps] = {556, 441, 341};
    float combStore[2][kCombs] = {};
    float size = 0.8f, damp = 0.3f;
    void init(float sr) {
        const float s = sr / 44100.0f;
        for (int i = 0; i < kCombs; ++i) {
            combLen[i] = static_cast<int>(combLen[i] * s);
            combL[i].init(combLen[i] + 32);
            combR[i].init(combLen[i] + 64);
        }
        for (int i = 0; i < kAps; ++i) {
            apLen[i] = static_cast<int>(apLen[i] * s);
            apL[i].init(apLen[i] + 32);
            apR[i].init(apLen[i] + 64);
        }
    }
    void clear() {
        for (auto& c : combL) c.clear();
        for (auto& c : combR) c.clear();
        for (auto& c : apL) c.clear();
        for (auto& c : apR) c.clear();
        for (auto& r : combStore) for (auto& v : r) v = 0.0f;
    }
    inline void process(float inL, float inR, float& outL, float& outR) {
        const float in = (inL + inR) * 0.015f;
        float l = 0.0f, r = 0.0f;
        const float fb = 0.70f + 0.28f * size;
        for (int i = 0; i < kCombs; ++i) {
            float yl = combL[i].readInt(combLen[i]);
            float yr = combR[i].readInt(combLen[i] + 23);
            combStore[0][i] = yl * (1.0f - damp) + combStore[0][i] * damp;
            combStore[1][i] = yr * (1.0f - damp) + combStore[1][i] * damp;
            combL[i].push(in + combStore[0][i] * fb);
            combR[i].push(in + combStore[1][i] * fb);
            l += yl;
            r += yr;
        }
        for (int i = 0; i < kAps; ++i) {
            const float dl = apL[i].readInt(apLen[i]);
            const float dr = apR[i].readInt(apLen[i] + 13);
            apL[i].push(l + dl * 0.5f);
            apR[i].push(r + dr * 0.5f);
            l = dl - l * 0.5f;
            r = dr - r * 0.5f;
        }
        outL = l;
        outR = r;
    }
};

// Feed-forward compressor (stereo linked), gains computed per sample.
struct Compressor {
    float env = 0.0f, attack = 0.0f, release = 0.0f;
    float thresholdDb = -12.0f, ratio = 4.0f, makeup = 1.0f;
    void init(float sr, float attackMs, float releaseMs) {
        attack = std::exp(-1.0f / (sr * attackMs * 0.001f));
        release = std::exp(-1.0f / (sr * releaseMs * 0.001f));
        env = 0.0f;
    }
    inline float gain(float level) {
        const float c = level > env ? attack : release;
        env = level + (env - level) * c;
        const float db = 20.0f * std::log10(env + 1e-9f);
        const float over = db - thresholdDb;
        if (over <= 0.0f) return makeup;
        return dbToGain(-over * (1.0f - 1.0f / ratio)) * makeup;
    }
};

// Click-free master safety limiter + soft clipper.
struct SafetyLimiter {
    float gainState = 1.0f, release = 0.9995f;
    void init(float sr) { release = std::exp(-1.0f / (sr * 0.12f)); gainState = 1.0f; }
    inline void process(float& l, float& r) {
        const float peak = std::max(std::fabs(l), std::fabs(r));
        const float want = peak > 0.97f ? 0.97f / peak : 1.0f;
        gainState = want < gainState ? want : want + (gainState - want) * release;
        l *= gainState;
        r *= gainState;
        l = clampf(l, -0.999f, 0.999f);
        r = clampf(r, -0.999f, 0.999f);
    }
};

}  // namespace e2
