#include "e2/Effects.h"

#include <cmath>
#include <cstring>

namespace e2 {

// clang-format off
const FxType kIfxTypes[kNumIfxTypes] = {
    {"Comp Soft",      FX_COMP,        0.3f, 0.5f},
    {"Comp Hard",      FX_COMP,        0.9f, 0.5f},
    {"Limiter",        FX_LIMITER,     0.0f, 0.5f},
    {"Drive",          FX_DRIVE,       0.0f, 0.5f},
    {"Overdrive",      FX_OVERDRIVE,   0.0f, 0.6f},
    {"Distortion",     FX_DISTORTION,  0.0f, 0.5f},
    {"Fuzz",           FX_FUZZ,        0.0f, 0.5f},
    {"Hard Clip",      FX_HARDCLIP,    0.0f, 0.5f},
    {"Fold Back",      FX_FOLD,        0.0f, 0.5f},
    {"Saturator",      FX_SATURATOR,   0.0f, 0.5f},
    {"Decimator",      FX_DECIMATOR,   0.0f, 0.5f},
    {"Bit Crusher",    FX_BITCRUSH,    0.0f, 0.5f},
    {"Lo-Fi",          FX_LOFI,        0.0f, 0.5f},
    {"LPF Sweep",      FX_LPF,         0.4f, 0.5f},
    {"HPF Sweep",      FX_HPF,         0.4f, 0.5f},
    {"BPF Sweep",      FX_BPF,         0.5f, 0.5f},
    {"Notch Sweep",    FX_NOTCH,       0.5f, 0.5f},
    {"Reso LPF",       FX_RESO_LPF,    0.9f, 0.5f},
    {"Talk Filter",    FX_TALK,        0.0f, 0.5f},
    {"Ring Mod",       FX_RING,        0.0f, 0.5f},
    {"Chorus",         FX_CHORUS,      0.3f, 0.5f},
    {"Ensemble",       FX_CHORUS,      0.8f, 0.6f},
    {"Flanger",        FX_FLANGER,     0.6f, 0.5f},
    {"Phaser",         FX_PHASER,      0.5f, 0.5f},
    {"Tremolo",        FX_TREMOLO,     0.0f, 0.6f},
    {"Auto Pan",       FX_AUTOPAN,     0.0f, 0.7f},
    {"Delay",          FX_DELAY,       0.375f, 0.4f},
    {"Ping Pong",      FX_PINGPONG,    0.25f, 0.4f},
    {"Tape Delay",     FX_TAPEDELAY,   0.375f, 0.45f},
    {"Room Reverb",    FX_REVERB,      0.4f, 0.4f},
    {"Hall Reverb",    FX_REVERB,      0.9f, 0.45f},
    {"Bass Boost",     FX_BASSBOOST,   0.0f, 0.5f},
    {"Treble Boost",   FX_TREBLE,      0.0f, 0.5f},
    {"Pitch Shifter",  FX_PITCHSHIFT,  0.0f, 1.0f},
    {"Grain Shifter",  FX_GRAIN,       0.0f, 0.5f},
    {"Pump",           FX_PUMP,        0.0f, 0.7f},
    {"Stereo Widener", FX_WIDENER,     0.0f, 0.5f},
    {"Rumble",         FX_RUMBLE,      0.0f, 0.5f},
};

const FxType kMfxTypes[kNumMfxTypes] = {
    {"Delay",          FX_DELAY,       0.0f, 0.0f},
    {"BPM Delay",      FX_DELAY,       1.0f, 0.0f},
    {"Ping Pong",      FX_PINGPONG,    1.0f, 0.0f},
    {"Tape Delay",     FX_TAPEDELAY,   1.0f, 0.0f},
    {"Room Reverb",    FX_REVERB,      0.4f, 0.0f},
    {"Hall Reverb",    FX_REVERB,      0.95f, 0.0f},
    {"LPF",            FX_LPF,         0.0f, 0.0f},
    {"HPF",            FX_HPF,         0.0f, 0.0f},
    {"BPF",            FX_BPF,         0.0f, 0.0f},
    {"Reso Filter",    FX_RESO_LPF,    0.0f, 0.0f},
    {"Talk Filter",    FX_TALK,        0.0f, 0.0f},
    {"Flanger",        FX_FLANGER,     0.0f, 0.0f},
    {"Phaser",         FX_PHASER,      0.0f, 0.0f},
    {"Chorus",         FX_CHORUS,      0.0f, 0.0f},
    {"Ring Mod",       FX_RING,        0.0f, 0.0f},
    {"Decimator",      FX_DECIMATOR,   0.0f, 0.0f},
    {"Bit Crusher",    FX_BITCRUSH,    0.0f, 0.0f},
    {"Distortion",     FX_DISTORTION,  0.0f, 0.0f},
    {"Beat Repeat",    FX_BEATREPEAT,  0.0f, 0.0f},
    {"Stutter",        FX_STUTTER,     0.0f, 0.0f},
    {"Pitch Looper",   FX_BEATREPEAT,  1.0f, 0.0f},
    {"Grain Shifter",  FX_GRAIN,       0.0f, 0.0f},
    {"Pitch Shifter",  FX_PITCHSHIFT,  0.0f, 0.0f},
    {"Tape Stop",      FX_TAPESTOP,    0.0f, 0.0f},
    {"Reverse",        FX_REVERSE,     0.0f, 0.0f},
    {"Gater",          FX_GATER,       0.0f, 0.0f},
    {"Pump",           FX_PUMP,        0.0f, 0.0f},
    {"Auto Pan",       FX_AUTOPAN,     0.0f, 0.0f},
    {"Stereo Widener", FX_WIDENER,     0.0f, 0.0f},
    {"Compressor",     FX_COMP,        0.0f, 0.0f},
    {"Lo-Fi",          FX_LOFI,        0.0f, 0.0f},
    {"Rumble",         FX_RUMBLE,      0.0f, 0.0f},
};
// clang-format on

namespace {
inline float softSat(float x) { return fastTanh(x); }
inline float fold(float x) {
    for (int i = 0; i < 4 && (x > 1.0f || x < -1.0f); ++i) x = x > 1.0f ? 2.0f - x : -2.0f - x;
    return x;
}
// note divisions used by tempo synced effects, index from 0..1 control
inline float syncBeats(float x01) {
    static const float div[] = {0.125f, 0.1875f, 0.25f, 0.375f, 0.5f, 0.75f, 1.0f, 1.5f, 2.0f};
    int i = static_cast<int>(x01 * 8.999f);
    return div[i < 0 ? 0 : (i > 8 ? 8 : i)];
}
}  // namespace

void FxUnit::init(float sampleRate, float maxDelaySeconds) {
    sr_ = sampleRate;
    for (auto& d : dl_) d.init(static_cast<int>(maxDelaySeconds * sampleRate));
    rev_.init(sampleRate);
    sx_.init(sampleRate, 20.0f, 0.5f);
    sy_.init(sampleRate, 20.0f, 0.5f);
    comp_.init(sampleRate, 3.0f, 80.0f);
    reset();
}

void FxUnit::reset() {
    for (auto& d : dl_) d.clear();
    rev_.clear();
    for (auto& s : svf_) s.reset();
    for (auto& b : bq_) b.reset();
    lfo_.reset();
    phase_ = phase2_ = 0.0f;
    hold_[0] = hold_[1] = 0.0f;
    holdCount_ = 0.0f;
    for (auto& v : lp_) v = 0.0f;
    wasEngaged_ = false;
    loopLen_ = loopPos_ = readDist_ = xfade_ = 0.0f;
    rate_ = 1.0f;
    pumpPhase_ = 0.0f;
}

void FxUnit::setType(const FxType* t) {
    if (t == type_) return;
    const bool algoChanged = !type_ || !t || t->algo != type_->algo;
    type_ = t;
    if (algoChanged) reset();
}

void FxUnit::process(float* l, float* r, int n, float x, float y, float tempo, bool engaged) {
    if (!type_) return;
    sx_.set(clampf(x, 0.0f, 1.0f));
    sy_.set(clampf(y, 0.0f, 1.0f));
    const bool edge = engaged && !wasEngaged_;
    wasEngaged_ = engaged;
    constexpr int kSub = 16;
    for (int i0 = 0; i0 < n; i0 += kSub) {
        const int end = i0 + kSub < n ? i0 + kSub : n;
        // advance smoothers over the sub block and use the value at its end for coefficients
        float cx = 0, cy = 0;
        for (int i = i0; i < end; ++i) { cx = sx_.next(); cy = sy_.next(); }
        const FxAlgo a = type_->algo;
        // per sub-block coefficient updates
        switch (a) {
            case FX_LPF: case FX_HPF: case FX_BPF: case FX_RESO_LPF: {
                const float hz = 40.0f * std::pow(400.0f, a == FX_HPF ? cx * 0.85f : cx);
                const float res = a == FX_RESO_LPF ? 0.75f + 0.22f * cy : 0.1f + 0.8f * cy;
                svf_[0].set(hz, res, sr_);
                svf_[1].set(hz, res, sr_);
                break;
            }
            case FX_NOTCH:
                bq_[0].notch(sr_, 80.0f * std::pow(150.0f, cx), 0.7f + 3.0f * cy);
                bq_[1] = bq_[0];
                break;
            case FX_TALK: {
                // vowel morph a-e-i-o-u driven by x, formants as three band passes
                static const float F[5][3] = {{800, 1150, 2900}, {400, 1700, 2600}, {300, 2200, 3000},
                                              {450, 800, 2830}, {325, 700, 2530}};
                const float pos = cx * 3.999f;
                const int v = static_cast<int>(pos);
                const float fr = pos - static_cast<float>(v);
                for (int k = 0; k < 3; ++k) {
                    const float f = lerp(F[v][k], F[v + 1][k], fr);
                    svf_[k].set(f, 0.85f + 0.1f * cy, sr_);
                }
                break;
            }
            case FX_BASSBOOST:
                bq_[0].lowShelf(sr_, 60.0f + 100.0f * cy, 18.0f * cx);
                bq_[1] = bq_[0];
                break;
            case FX_TREBLE:
                bq_[0].highShelf(sr_, 3000.0f + 5000.0f * cy, 15.0f * cx);
                bq_[1] = bq_[0];
                break;
            case FX_RUMBLE:
                svf_[0].set(90.0f + 150.0f * cy, 0.3f, sr_);
                svf_[1].set(90.0f + 150.0f * cy, 0.3f, sr_);
                break;
            default: break;
        }
        for (int i = i0; i < end; ++i) processSample(l[i], r[i], cx, cy, tempo, engaged, edge && i == 0);
    }
}

void FxUnit::processSample(float& L, float& R, float x, float y, float tempo, bool engaged, bool edge) {
    const float inL = L, inR = R;
    const float beatS = 60.0f / (tempo > 1.0f ? tempo : 120.0f);
    const FxType& t = *type_;
    switch (t.algo) {
        case FX_COMP: {
            comp_.thresholdDb = -6.0f - 30.0f * x;
            comp_.ratio = 2.0f + 18.0f * t.p1;
            comp_.makeup = dbToGain(18.0f * x * (0.5f + 0.5f * t.p1));
            const float g = comp_.gain(std::max(std::fabs(L), std::fabs(R)));
            L = softSat(L * g);
            R = softSat(R * g);
            break;
        }
        case FX_LIMITER: {
            const float drive = dbToGain(24.0f * x);
            comp_.thresholdDb = -1.0f;
            comp_.ratio = 30.0f;
            comp_.makeup = 1.0f;
            const float g = comp_.gain(std::max(std::fabs(L), std::fabs(R)) * drive) * drive;
            L = clampf(L * g, -0.99f, 0.99f);
            R = clampf(R * g, -0.99f, 0.99f);
            break;
        }
        case FX_DRIVE: case FX_OVERDRIVE: case FX_DISTORTION: case FX_FUZZ: case FX_HARDCLIP:
        case FX_FOLD: case FX_SATURATOR: {
            const float drive = 1.0f + 40.0f * x * x;
            float a = L * drive, b = R * drive;
            switch (t.algo) {
                case FX_DRIVE: a = softSat(a); b = softSat(b); break;
                case FX_OVERDRIVE: a = softSat(a + 0.3f) - softSat(0.3f); b = softSat(b + 0.3f) - softSat(0.3f); break;
                case FX_DISTORTION: a = softSat(softSat(a) * 3.0f); b = softSat(softSat(b) * 3.0f); break;
                case FX_FUZZ: a = a > 0 ? clampf(a, 0.0f, 0.6f) / 0.6f : softSat(a * 0.5f); b = b > 0 ? clampf(b, 0.0f, 0.6f) / 0.6f : softSat(b * 0.5f); break;
                case FX_HARDCLIP: a = clampf(a, -1.0f, 1.0f); b = clampf(b, -1.0f, 1.0f); break;
                case FX_FOLD: a = fold(a); b = fold(b); break;
                default: {  // saturator: chebyshev harmonics on a soft clipped signal
                    a = softSat(a); b = softSat(b);
                    a = a + 0.4f * (2 * a * a - 1) * 0.3f + 0.6f * (4 * a * a * a - 3 * a) * 0.3f;
                    b = b + 0.4f * (2 * b * b - 1) * 0.3f + 0.6f * (4 * b * b * b - 3 * b) * 0.3f;
                    a *= 0.7f; b *= 0.7f;
                }
            }
            // post tone filter (y = tone)
            const float c = 0.05f + 0.9f * y;
            lp_[0] += c * (a - lp_[0]);
            lp_[1] += c * (b - lp_[1]);
            const float comp = 1.0f / (1.0f + 0.15f * x * 10.0f);
            L = lp_[0] * (0.6f + comp * 0.4f);
            R = lp_[1] * (0.6f + comp * 0.4f);
            break;
        }
        case FX_DECIMATOR: case FX_BITCRUSH: case FX_LOFI: {
            const float hold = t.algo == FX_BITCRUSH ? 1.0f + 6.0f * y : 1.0f + 40.0f * x * x;
            holdCount_ += 1.0f;
            if (holdCount_ >= hold) { holdCount_ -= hold; hold_[0] = L; hold_[1] = R; }
            float a = hold_[0], b = hold_[1];
            const float bits = t.algo == FX_DECIMATOR ? 16.0f - 6.0f * y : 16.0f - 13.0f * x;
            const float q = std::exp2(bits - 1.0f);
            a = std::round(a * q) / q;
            b = std::round(b * q) / q;
            if (t.algo == FX_LOFI) {
                noise_ = noise_ * 1664525u + 1013904223u;
                const float nz = (static_cast<float>(noise_ >> 9) / 4194304.0f - 1.0f) * 0.01f * y;
                lp_[0] += 0.25f * (a - lp_[0]);
                lp_[1] += 0.25f * (b - lp_[1]);
                a = lp_[0] + nz;
                b = lp_[1] + nz;
            }
            L = a; R = b;
            break;
        }
        case FX_LPF: L = svf_[0].process(L, 0); R = svf_[1].process(R, 0); break;
        case FX_HPF: L = svf_[0].process(L, 1); R = svf_[1].process(R, 1); break;
        case FX_BPF: L = svf_[0].process(L, 2); R = svf_[1].process(R, 2); break;
        case FX_RESO_LPF: L = softSat(svf_[0].process(L, 0)); R = softSat(svf_[1].process(R, 0)); break;
        case FX_NOTCH: L = bq_[0].process(L); R = bq_[1].process(R); break;
        case FX_TALK: {
            const float m = (L + R) * 0.5f;
            const float o = svf_[0].process(m, 2) + 0.6f * svf_[1].process(m, 2) + 0.3f * svf_[2].process(m, 2);
            L = R = o * 1.2f;
            break;
        }
        case FX_RING: {
            const float f = 30.0f * std::pow(100.0f, x);
            phase_ += f / sr_;
            if (phase_ >= 1.0f) phase_ -= 1.0f;
            const float m = std::sin(kTwoPi * phase_);
            const float mix = 0.3f + 0.7f * y;
            L = lerp(L, L * m, mix);
            R = lerp(R, R * m, mix);
            break;
        }
        case FX_CHORUS: case FX_FLANGER: {
            const bool fl = t.algo == FX_FLANGER;
            const float rate = fl ? 0.05f + 2.0f * y : 0.3f + 2.0f * y * (0.5f + t.p1);
            phase_ += rate / sr_;
            if (phase_ >= 1.0f) phase_ -= 1.0f;
            const float base = fl ? 0.001f : 0.012f, depth = (fl ? 0.004f : 0.008f) * (0.2f + 0.8f * x);
            const float d1 = (base + depth * (0.5f + 0.5f * std::sin(kTwoPi * phase_))) * sr_;
            const float d2 = (base + depth * (0.5f + 0.5f * std::sin(kTwoPi * (phase_ + 0.25f)))) * sr_;
            const float fb = fl ? 0.7f * x : 0.0f;
            const float wl = dl_[0].read(d1), wr = dl_[1].read(d2);
            dl_[0].push(L + wl * fb);
            dl_[1].push(R + wr * fb);
            L = (L + wl) * 0.7f;
            R = (R + wr) * 0.7f;
            break;
        }
        case FX_PHASER: {
            phase_ += (0.1f + 3.0f * y) / sr_;
            if (phase_ >= 1.0f) phase_ -= 1.0f;
            const float sweep = 0.5f + 0.5f * std::sin(kTwoPi * phase_);
            const float c = 0.3f + 0.65f * sweep;
            float a = L + lp_[2] * 0.6f * x, b = R + lp_[3] * 0.6f * x;
            // 4 one-pole all passes per channel (state in bq_ z1 fields)
            for (int k = 0; k < 4; ++k) {
                const float ya = -c * a + bq_[k].z1; bq_[k].z1 = a + c * ya; a = ya;
                const float yb = -c * b + bq_[k].z2; bq_[k].z2 = b + c * yb; b = yb;
            }
            lp_[2] = a; lp_[3] = b;
            L = (L + a) * 0.6f;
            R = (R + b) * 0.6f;
            break;
        }
        case FX_TREMOLO: case FX_AUTOPAN: case FX_GATER: {
            const float beats = t.algo == FX_GATER ? (x < 0.33f ? 0.25f : (x < 0.66f ? 0.125f : 0.0625f)) : syncBeats(1.0f - x) * 0.5f;
            phase_ += 1.0f / (beats * beatS * sr_);
            if (phase_ >= 1.0f) phase_ -= 1.0f;
            if (t.algo == FX_AUTOPAN) {
                const float p = std::sin(kTwoPi * phase_) * y;
                L *= std::sqrt(0.5f * (1.0f - p)) * 1.414f;
                R *= std::sqrt(0.5f * (1.0f + p)) * 1.414f;
            } else if (t.algo == FX_GATER) {
                const float g = phase_ < (0.15f + 0.8f * (1.0f - y)) ? 1.0f : 0.0f;
                lp_[0] += 0.02f * (g - lp_[0]);
                L *= lp_[0]; R *= lp_[0];
            } else {
                const float g = 1.0f - y * (0.5f - 0.5f * std::cos(kTwoPi * phase_));
                L *= g; R *= g;
            }
            break;
        }
        case FX_DELAY: case FX_PINGPONG: case FX_TAPEDELAY: {
            // IFX: x = feedback/mix (edit), time fixed by type p1 (beats).
            // MFX: x = time, y = feedback; p1 == 1 -> tempo synced divisions.
            float timeS, fb, mix;
            if (t.p2 > 0.0f) {  // IFX (p2 = default mix)
                timeS = t.p1 * 4.0f * beatS;  // p1 = fraction of a 4/4 bar
                fb = 0.2f + 0.65f * x;
                mix = t.p2;
            } else {
                timeS = t.p1 > 0.5f ? syncBeats(x) * beatS : 0.02f + 0.98f * x * x;
                fb = 0.1f + 0.8f * y;
                mix = 0.5f;
            }
            float d = clampf(timeS * sr_, 1.0f, static_cast<float>(dl_[0].capacity()));
            if (t.algo == FX_TAPEDELAY) {
                phase_ += 0.5f / sr_;
                if (phase_ >= 1.0f) phase_ -= 1.0f;
                d *= 1.0f + 0.004f * std::sin(kTwoPi * phase_);
            }
            float wl = dl_[0].read(d), wr = dl_[1].read(d);
            if (t.algo == FX_TAPEDELAY) {
                lp_[0] += 0.3f * (wl - lp_[0]); lp_[1] += 0.3f * (wr - lp_[1]);
                wl = softSat(lp_[0] * 1.3f); wr = softSat(lp_[1] * 1.3f);
            }
            if (t.algo == FX_PINGPONG) {
                dl_[0].push((inL + inR) * 0.5f + wr * fb);
                dl_[1].push(wl * fb);
            } else {
                dl_[0].push(inL + wl * fb);
                dl_[1].push(inR + wr * fb);
            }
            L = inL + wl * mix;
            R = inR + wr * mix;
            break;
        }
        case FX_REVERB: {
            rev_.size = t.p1 * (0.6f + 0.4f * (t.p2 > 0.0f ? 1.0f : y));
            rev_.damp = 0.2f + 0.5f * (t.p2 > 0.0f ? 0.5f : 1.0f - y);
            float wl, wr;
            rev_.process(L, R, wl, wr);
            const float mix = t.p2 > 0.0f ? 0.15f + 0.6f * x : x;
            L = inL * (1.0f - 0.4f * mix) + wl * mix;
            R = inR * (1.0f - 0.4f * mix) + wr * mix;
            break;
        }
        case FX_BASSBOOST: case FX_TREBLE:
            L = softSat(bq_[0].process(L));
            R = softSat(bq_[1].process(R));
            break;
        case FX_PITCHSHIFT: {
            // two crossfaded rotating taps; x = -12..+12 semitones (IFX: -24..+24 by p2 scaling)
            const float semis = (x - 0.5f) * 24.0f;
            const float ratio = semitoneRatio(semis);
            const float win = 0.06f * sr_;
            phase_ += (1.0f - ratio) / win;
            phase_ -= std::floor(phase_);
            const float p2 = phase_ + 0.5f - std::floor(phase_ + 0.5f);
            const float g1 = std::sin(kPi * phase_), g2 = std::sin(kPi * p2);
            dl_[0].push(L);
            dl_[1].push(R);
            const float a = dl_[0].read(1.0f + phase_ * win) * g1 + dl_[0].read(1.0f + p2 * win) * g2;
            const float b = dl_[1].read(1.0f + phase_ * win) * g1 + dl_[1].read(1.0f + p2 * win) * g2;
            const float mix = t.p2 > 0.0f ? 1.0f : 0.3f + 0.7f * y;
            L = lerp(inL, a, mix);
            R = lerp(inR, b, mix);
            break;
        }
        case FX_GRAIN: case FX_BEATREPEAT: case FX_STUTTER: {
            // continuously record; when engaged (or IFX always) repeat a slice of the recent past
            dl_[0].push(L);
            dl_[1].push(R);
            float slice;
            if (t.algo == FX_GRAIN) slice = (0.01f + 0.12f * (1.0f - x)) * sr_;
            else if (t.algo == FX_STUTTER) slice = syncBeats(x * 0.45f) * 0.25f * beatS * sr_;
            else slice = syncBeats(x * 0.75f) * beatS * sr_;
            const bool on = (t.algo == FX_GRAIN && t.p2 > 0.0f) ? true : engaged;
            if (edge || (on && loopLen_ <= 0.0f)) { loopLen_ = slice; loopPos_ = 0.0f; readDist_ = slice; }
            if (!on) { loopLen_ = 0.0f; break; }
            if (t.algo == FX_GRAIN && std::fabs(loopLen_ - slice) > 32.0f && loopPos_ < 1.0f) loopLen_ = slice;
            float speed = 1.0f;
            if (t.algo == FX_BEATREPEAT && t.p1 > 0.5f) speed = semitoneRatio((y - 0.5f) * 24.0f);
            // read relative to capture point: distance shrinks as the write head moves on
            loopPos_ += speed;
            if (loopPos_ >= loopLen_) loopPos_ -= loopLen_;
            readDist_ += 1.0f;  // capture point moves away from the write head each sample
            const float d = readDist_ - loopPos_;
            if (d > static_cast<float>(dl_[0].capacity()) - 2.0f) { readDist_ = loopLen_; }
            const float env = clampf(std::min(loopPos_, loopLen_ - loopPos_) / 64.0f, 0.0f, 1.0f);
            const float a = dl_[0].read(clampf(d, 1.0f, static_cast<float>(dl_[0].capacity()))) * env;
            const float b = dl_[1].read(clampf(d, 1.0f, static_cast<float>(dl_[1].capacity()))) * env;
            const float mix = t.algo == FX_GRAIN ? (t.p2 > 0.0f ? 0.5f + 0.5f * y : 1.0f) : 1.0f;
            if (t.algo == FX_STUTTER) {  // y = gate of each stutter repeat
                const float gate = loopPos_ < loopLen_ * (0.3f + 0.7f * (1.0f - y)) ? 1.0f : 0.0f;
                L = a * gate; R = b * gate;
            } else {
                L = lerp(inL, a, mix);
                R = lerp(inR, b, mix);
            }
            break;
        }
        case FX_TAPESTOP: {
            dl_[0].push(L);
            dl_[1].push(R);
            if (!engaged) { rate_ = 1.0f; readDist_ = 1.0f; break; }
            if (edge) { rate_ = 1.0f; readDist_ = 1.0f; }
            const float stopTime = 0.1f + 2.0f * (1.0f - x);
            rate_ = std::max(0.0f, rate_ - 1.0f / (stopTime * sr_));
            readDist_ += 1.0f - rate_;
            readDist_ = clampf(readDist_, 1.0f, static_cast<float>(dl_[0].capacity()) - 2.0f);
            // y darkens the slowing signal like a decelerating record
            const float c = 0.05f + 0.95f * rate_ * (1.0f - 0.7f * y);
            lp_[0] += c * (dl_[0].read(readDist_) - lp_[0]);
            lp_[1] += c * (dl_[1].read(readDist_) - lp_[1]);
            L = lp_[0] * std::min(1.0f, rate_ * 4.0f);
            R = lp_[1] * std::min(1.0f, rate_ * 4.0f);
            break;
        }
        case FX_REVERSE: {
            dl_[0].push(L);
            dl_[1].push(R);
            if (!engaged) { loopPos_ = 0.0f; break; }
            const float chunk = syncBeats(x * 0.75f) * beatS * sr_;
            if (edge) loopPos_ = 0.0f;
            loopPos_ += 2.0f;   // reading backwards while writing forwards -> distance grows by 2
            if (loopPos_ >= chunk * 2.0f) loopPos_ -= chunk * 2.0f;
            const float d = clampf(loopPos_, 1.0f, static_cast<float>(dl_[0].capacity()) - 2.0f);
            const float env = clampf(std::min(loopPos_, chunk * 2.0f - loopPos_) / 128.0f, 0.0f, 1.0f);
            L = lerp(inL, dl_[0].read(d) * env, 0.5f + 0.5f * y);
            R = lerp(inR, dl_[1].read(d) * env, 0.5f + 0.5f * y);
            break;
        }
        case FX_PUMP: {
            pumpPhase_ += 1.0f / (beatS * sr_);
            if (pumpPhase_ >= 1.0f) pumpPhase_ -= 1.0f;
            const float depth = t.p2 > 0.0f ? x : y;
            const float shapeK = 3.0f + 10.0f * (t.p2 > 0.0f ? 0.5f : x);
            const float g = 1.0f - depth * std::exp(-shapeK * pumpPhase_);
            L *= g; R *= g;
            break;
        }
        case FX_WIDENER: {
            const float m = (L + R) * 0.5f;
            dl_[0].push(m);
            const float s = (L - R) * 0.5f + dl_[0].read(1.0f + (0.002f + 0.015f * y) * sr_) * x * 0.6f;
            const float w = 1.0f + 1.5f * x;
            L = m + s * w;
            R = m - s * w;
            break;
        }
        case FX_RUMBLE: {
            // tail generator: low passed input -> reverb -> distortion -> low pass -> tempo duck
            const float lo = svf_[0].process((L + R) * 0.5f, 0);
            float wl, wr;
            rev_.size = 0.85f;
            rev_.damp = 0.6f;
            rev_.process(lo, lo, wl, wr);
            float rum = softSat((wl + wr) * 6.0f * (0.3f + x));
            rum = svf_[1].process(rum, 0);
            pumpPhase_ += 1.0f / (beatS * sr_);
            if (pumpPhase_ >= 1.0f) pumpPhase_ -= 1.0f;
            const float duck = 1.0f - std::exp(-6.0f * pumpPhase_);
            const float amt = t.p2 > 0.0f ? x : y;
            L = inL + rum * duck * amt * 0.8f;
            R = inR + rum * duck * amt * 0.8f;
            break;
        }
        case FX_EQ3: default: break;
    }
    if (!std::isfinite(L) || !std::isfinite(R)) { L = R = 0.0f; reset(); }
}

}  // namespace e2
