#include "e2/KickDesigner.h"

#include <algorithm>
#include <cmath>

#include "e2/Dsp.h"

namespace e2 {

// clang-format off
const KickParamDesc kKickParamDesc[] = {
    {"length", &KickParams::length, 0.1f, 2.0f, "s"},
    {"start_freq", &KickParams::startFreq, 60.0f, 3000.0f, "Hz"},
    {"end_freq", &KickParams::endFreq, 25.0f, 120.0f, "Hz"},
    {"pitch_decay", &KickParams::pitchDecay, 0.003f, 0.3f, "s"},
    {"pitch_curve", &KickParams::pitchCurve, 0.3f, 3.0f, ""},
    {"attack", &KickParams::attack, 0.0f, 20.0f, "ms"},
    {"click", &KickParams::click, 0.0f, 1.0f, ""},
    {"click_tone", &KickParams::clickTone, 500.0f, 12000.0f, "Hz"},
    {"punch", &KickParams::punch, 0.0f, 1.0f, ""},
    {"body", &KickParams::body, 0.0f, 1.0f, ""},
    {"body_decay", &KickParams::bodyDecay, 0.02f, 1.5f, "s"},
    {"tail", &KickParams::tail, 0.0f, 1.0f, ""},
    {"tail_pitch", &KickParams::tailPitch, 25.0f, 120.0f, "Hz"},
    {"tail_length", &KickParams::tailLength, 0.05f, 1.5f, "s"},
    {"tail_delay", &KickParams::tailDelay, 0.0f, 0.2f, "s"},
    {"distortion", &KickParams::distortion, 0.0f, 1.0f, ""},
    {"saturation", &KickParams::saturation, 0.0f, 1.0f, ""},
    {"drive", &KickParams::drive, 1.0f, 20.0f, "x"},
    {"hard_clip", &KickParams::hardClip, 0.0f, 1.0f, ""},
    {"soft_clip", &KickParams::softClip, 0.0f, 1.0f, ""},
    {"fold", &KickParams::fold, 0.0f, 1.0f, ""},
    {"compression", &KickParams::compression, 0.0f, 1.0f, ""},
    {"eq_low", &KickParams::eqLow, -12.0f, 12.0f, "dB"},
    {"eq_mid", &KickParams::eqMid, -12.0f, 12.0f, "dB"},
    {"eq_high", &KickParams::eqHigh, -12.0f, 12.0f, "dB"},
    {"bass_boost", &KickParams::bassBoost, 0.0f, 12.0f, "dB"},
    {"lowpass", &KickParams::lowpass, 1000.0f, 16000.0f, "Hz"},
    {"stereo_width", &KickParams::stereoWidth, 0.0f, 1.0f, ""},
    {"volume", &KickParams::volume, -24.0f, 6.0f, "dB"},
};
const int kNumKickParams = static_cast<int>(sizeof(kKickParamDesc) / sizeof(kKickParamDesc[0]));
// clang-format on

KickParams kickFromJson(const Json& j) {
    KickParams p;
    for (int i = 0; i < kNumKickParams; ++i) {
        const KickParamDesc& d = kKickParamDesc[i];
        if (j.has(d.key)) p.*d.field = clampf(static_cast<float>(j[d.key].num()), d.min, d.max);
    }
    return p;
}

Json kickToJson(const KickParams& p) {
    Json j = Json::object();
    for (int i = 0; i < kNumKickParams; ++i) j.set(kKickParamDesc[i].key, Json::number(std::round(p.*kKickParamDesc[i].field * 1000.0) / 1000.0));
    return j;
}

namespace {
struct Rng {
    uint32_t s;
    float uni() { s = s * 1664525u + 1013904223u; return static_cast<float>(s >> 8) / 16777216.0f; }
    float range(float a, float b) { return a + (b - a) * uni(); }
};
float foldback(float x, float thr) {
    for (int i = 0; i < 6 && (x > thr || x < -thr); ++i) x = x > thr ? 2 * thr - x : -2 * thr - x;
    return x / thr;
}
void lowpassBq(Biquad& b, float sr, float f) {
    // RBJ lowpass, Q = 0.707
    const float w = kTwoPi * clampf(f, 10.0f, sr * 0.45f) / sr, c = std::cos(w), al = std::sin(w) / (2 * 0.7071f);
    const float a0 = 1 + al;
    b.b0 = (1 - c) / 2 / a0; b.b1 = (1 - c) / a0; b.b2 = (1 - c) / 2 / a0; b.a1 = -2 * c / a0; b.a2 = (1 - al) / a0;
}
void highpassBq(Biquad& b, float sr, float f) {
    const float w = kTwoPi * clampf(f, 10.0f, sr * 0.45f) / sr, c = std::cos(w), al = std::sin(w) / (2 * 0.7071f);
    const float a0 = 1 + al;
    b.b0 = (1 + c) / 2 / a0; b.b1 = -(1 + c) / a0; b.b2 = (1 + c) / 2 / a0; b.a1 = -2 * c / a0; b.a2 = (1 - al) / a0;
}
}  // namespace

std::unique_ptr<Sample> renderKick(const KickParams& p, float sr, uint32_t seed) {
    const int n = std::max(16, static_cast<int>(p.length * sr));
    std::vector<float> body(n), punch(n), click(n), tail(n, 0.0f), mix(n);
    Rng rng{seed * 2654435761u + 1u};
    double ph = 0.0, ph2 = 0.0;
    Biquad hp, lp;
    highpassBq(hp, sr, p.clickTone * 0.5f);
    lowpassBq(lp, sr, std::min(p.clickTone * 2.5f, 18000.0f));
    const int clickLen = static_cast<int>(0.006f * sr);
    for (int i = 0; i < n; ++i) {
        const float t = static_cast<float>(i) / sr;
        const float e = std::pow(std::exp(-t / std::max(p.pitchDecay, 1e-5f)), p.pitchCurve);
        const float f = p.endFreq + (p.startFreq - p.endFreq) * e;
        ph += f / sr;
        ph2 += 2.0 * f / sr;
        body[i] = std::sin(kTwoPi * static_cast<float>(ph - std::floor(ph))) * std::exp(-t / p.bodyDecay);
        const float tp = static_cast<float>(ph2 - std::floor(ph2));
        punch[i] = (tp < 0.5f ? 4 * tp - 1 : 3 - 4 * tp) * std::exp(-t / 0.018f);
        const float nz = (rng.uni() * 2 - 1) * std::exp(-t / 0.0025f);
        float c = lp.process(hp.process(nz)) * 3.0f;
        if (i < clickLen) {
            const double sq = std::fmod(p.startFreq * 2.0 * t, 1.0);
            c += 0.5f * (sq < 0.5 ? 1.0f : -1.0f) * (1.0f - static_cast<float>(i) / clickLen);
        }
        click[i] = c;
    }
    // tail layer
    const int td = std::min(static_cast<int>(p.tailDelay * sr), n - 1);
    if (p.tail > 0.0f) {
        double tph = 0.0;
        const float gate = p.tailLength * 0.6f;
        const float rel = p.tailLength * 0.5f;
        for (int i = td; i < n; ++i) {
            const float t = static_cast<float>(i - td) / sr;
            const float f = p.tailPitch + (p.tailPitch * 0.25f) * std::exp(-t / 0.05f);
            tph += f / sr;
            const float x = static_cast<float>(tph - std::floor(tph));
            const float osc = std::sin(kTwoPi * x) + 0.25f * (x < 0.5f ? 4 * x - 1 : 3 - 4 * x);
            float env = t < 0.012f ? t / 0.012f : (t < gate ? 0.7f + 0.3f * std::exp(-(t - 0.012f) / (p.tailLength * 0.125f)) : 0.0f);
            if (t >= gate) env = 0.7f * std::exp(-(t - gate) / (rel / 5.0f));
            tail[i] = osc * env;
        }
    }
    // distortion layer + layer mix
    Biquad dlp;
    lowpassBq(dlp, sr, 7000.0f);
    const float dsc = 3.0f + 6.0f * p.drive / 10.0f;
    for (int i = 0; i < n; ++i) {
        const float src = body[i] + tail[i];
        float d = foldback(std::tanh(dsc * src) / std::tanh(dsc), 0.7f);
        d = dlp.process(d);
        mix[i] = p.body * body[i] + p.punch * punch[i] * 0.8f + p.click * click[i] * 0.35f + p.tail * tail[i] + p.distortion * d * 0.8f;
    }
    const int an = static_cast<int>(p.attack / 1000.0f * sr);
    for (int i = 0; i < an && i < n; ++i) mix[i] *= static_cast<float>(i) / an;
    // gain staging referenced to the body/tail region (see generate_kicks.py)
    const int refStart = std::min(static_cast<int>(0.025f * sr), n - 1);
    float ref = 1e-9f;
    for (int i = refStart; i < n; ++i) ref = std::max(ref, std::fabs(mix[i]));
    Biquad eq[5];
    if (p.bassBoost != 0) eq[0].lowShelf(sr, 60.0f, p.bassBoost);
    if (p.eqLow != 0) eq[1].peaking(sr, 80.0f, 0.9f, p.eqLow);
    if (p.eqMid != 0) eq[2].peaking(sr, 900.0f, 0.8f, p.eqMid);
    if (p.eqHigh != 0) eq[3].peaking(sr, 4000.0f, 0.8f, p.eqHigh);
    if (p.lowpass < 16000) lowpassBq(eq[4], sr, p.lowpass);
    const float rest = 1.0f - p.softClip - p.hardClip - p.fold;
    for (int i = 0; i < n; ++i) {
        float x = clampf(mix[i] / ref, -3.0f, 3.0f);
        if (p.saturation > 0) {
            const float a = std::tanh(x);
            x = (1 - p.saturation) * x + p.saturation * (a + 0.6f * (0.4f * (2 * a * a - 1) + 0.6f * (4 * a * a * a - 3 * a)));
        }
        const float dv = x * p.drive;
        float y = rest * clampf(dv, -1.5f, 1.5f) / 1.5f + p.softClip * std::tanh(dv) + p.hardClip * clampf(dv, -0.8f, 0.8f) / 0.8f;
        if (p.fold > 0) y += p.fold * foldback(dv, 0.8f);
        for (int k = 0; k < 5; ++k) y = eq[k].process(y);
        mix[i] = y;
    }
    // compression (peak normalised input)
    if (p.compression > 0) {
        float pk = 1e-9f;
        for (float v : mix) pk = std::max(pk, std::fabs(v));
        Compressor c;
        c.init(sr, 3.0f, 80.0f);
        c.thresholdDb = -6.0f - 18.0f * p.compression;
        c.ratio = 2.0f + 8.0f * p.compression;
        for (int i = 0; i < n; ++i) { const float v = mix[i] / pk; mix[i] = v * c.gain(std::fabs(v)); }
    }
    // output limiter + end fade
    float tailRef = 1e-9f;
    for (int i = refStart; i < n; ++i) tailRef = std::max(tailRef, std::fabs(mix[i]));
    const float lg = 0.9f + 1.2f * p.compression;
    const int gateN = static_cast<int>(p.length * 0.82f * sr);
    const float relS = std::min(0.08f, p.length * 0.3f);
    for (int i = 0; i < n; ++i) {
        float v = std::tanh(lg * mix[i] / tailRef);
        if (i >= gateN) v *= std::exp(-static_cast<float>(i - gateN) / (relS * sr / 5.0f));
        mix[i] = v * dbToGain(p.volume);
    }
    // DC removal, peak normalise to -1 dBFS, 8 ms fade out
    float dc = 0.0f, prevX = 0.0f;
    const float R = 1.0f - kTwoPi * 12.0f / sr;
    float pk = 1e-9f;
    for (int i = 0; i < n; ++i) { const float y = mix[i] - prevX + R * dc; prevX = mix[i]; dc = y; mix[i] = y; pk = std::max(pk, std::fabs(y)); }
    const int fo = std::min(n, static_cast<int>(0.008f * sr));
    const float norm = dbToGain(-1.0f) / pk;
    auto s = std::make_unique<Sample>();
    s->frames = n;
    s->sampleRate = sr;
    s->left.resize(n);
    for (int i = 0; i < n; ++i) {
        float g = norm;
        if (i >= n - fo) g *= static_cast<float>(n - 1 - i) / fo;
        s->left[i] = mix[i] * g;
    }
    if (p.stereoWidth > 0) {
        // Haas-style side signal from a 8 ms delayed, high passed copy
        const int d = static_cast<int>(0.008f * sr);
        Biquad shp;
        highpassBq(shp, sr, 300.0f);
        s->right.resize(n);
        const float w = p.stereoWidth * 0.5f;
        for (int i = 0; i < n; ++i) {
            const float side = shp.process(i >= d ? s->left[i - d] : 0.0f) * w;
            const float m = s->left[i];
            s->left[i] = clampf(m + side, -0.999f, 0.999f);
            s->right[i] = clampf(m - side, -0.999f, 0.999f);
        }
    }
    s->rootNote = static_cast<int>(std::lround(69.0 + 12.0 * std::log2(p.tailPitch / 440.0)));
    s->name = "Designed Kick";
    return s;
}

KickParams randomKick(uint32_t seed, int style) {
    Rng r{seed * 747796405u + 2891336453u};
    KickParams p;
    const float tp = r.range(44, 62);
    p.tailPitch = tp;
    p.endFreq = tp;
    switch (style) {
        case 0:  // classic hardtekk
            p.length = r.range(0.45f, 0.7f); p.startFreq = r.range(450, 900); p.pitchDecay = r.range(0.02f, 0.045f);
            p.click = r.range(0.3f, 0.7f); p.punch = r.range(0.5f, 0.9f); p.bodyDecay = r.range(0.15f, 0.3f);
            p.tail = r.range(0.5f, 0.9f); p.tailLength = r.range(0.25f, 0.45f); p.distortion = r.range(0.3f, 0.6f);
            p.saturation = r.range(0.2f, 0.5f); p.drive = r.range(2.5f, 5); p.softClip = r.range(0.4f, 0.8f);
            p.compression = r.range(0.3f, 0.6f); p.bassBoost = r.range(0, 4); break;
        case 1:  // distorted
            p.length = r.range(0.5f, 0.8f); p.startFreq = r.range(500, 1100); p.tail = r.range(0.7f, 1.0f);
            p.tailLength = r.range(0.3f, 0.55f); p.distortion = r.range(0.6f, 1.0f); p.saturation = r.range(0.4f, 0.8f);
            p.drive = r.range(5, 12); p.softClip = r.range(0.2f, 0.5f); p.hardClip = r.range(0.2f, 0.45f);
            p.compression = r.range(0.4f, 0.8f); p.eqMid = r.range(0, 5); p.lowpass = r.range(7000, 12000); break;
        case 2:  // punchy tekk
            p.length = r.range(0.3f, 0.5f); p.startFreq = r.range(350, 700); p.endFreq = r.range(50, 65);
            p.pitchDecay = r.range(0.015f, 0.03f); p.click = r.range(0.5f, 0.9f); p.punch = r.range(0.8f, 1.0f);
            p.bodyDecay = r.range(0.1f, 0.2f); p.tail = r.range(0.1f, 0.4f); p.distortion = r.range(0.1f, 0.35f);
            p.drive = r.range(1.5f, 3.5f); p.softClip = 0.7f; p.compression = r.range(0.4f, 0.7f); break;
        case 3:  // industrial
            p.startFreq = r.range(300, 1400); p.endFreq = r.range(38, 55); p.tailPitch = p.endFreq; p.click = r.range(0.6f, 1.0f);
            p.clickTone = r.range(1500, 6000); p.tail = r.range(0.3f, 0.8f); p.distortion = r.range(0.5f, 1.0f);
            p.saturation = r.range(0.5f, 1.0f); p.drive = r.range(4, 14); p.fold = r.range(0.2f, 0.5f); p.softClip = 0.2f;
            p.hardClip = r.range(0.1f, 0.3f); p.compression = r.range(0.5f, 0.9f); p.eqMid = r.range(2, 8); break;
        case 4:  // frenchcore
            p.length = r.range(0.25f, 0.42f); p.startFreq = r.range(800, 1600); p.endFreq = r.range(60, 80); p.tailPitch = p.endFreq;
            p.pitchDecay = r.range(0.012f, 0.025f); p.pitchCurve = 1.4f; p.tail = r.range(0.4f, 0.8f); p.tailLength = r.range(0.12f, 0.22f);
            p.distortion = r.range(0.7f, 1.0f); p.drive = r.range(8, 16); p.hardClip = r.range(0.4f, 0.7f); p.softClip = 0.2f;
            p.compression = r.range(0.6f, 0.9f); p.eqMid = r.range(3, 8); break;
        case 5:  // hardcore
            p.length = r.range(0.35f, 0.6f); p.startFreq = r.range(600, 1200); p.endFreq = r.range(55, 75); p.tailPitch = p.endFreq;
            p.tail = r.range(0.5f, 0.9f); p.distortion = r.range(0.8f, 1.0f); p.saturation = r.range(0.6f, 1.0f);
            p.drive = r.range(10, 20); p.hardClip = r.range(0.3f, 0.55f); p.softClip = r.range(0.2f, 0.4f);
            p.compression = r.range(0.6f, 1.0f); p.eqMid = r.range(4, 9); break;
        default:  // experimental
            p.length = r.range(0.3f, 0.9f); p.startFreq = r.range(150, 2500); p.endFreq = r.range(30, 90);
            p.pitchDecay = r.range(0.005f, 0.15f); p.pitchCurve = r.range(0.5f, 2.5f); p.click = r.uni(); p.punch = r.uni();
            p.tail = r.uni(); p.tailPitch = r.range(30, 90); p.distortion = r.uni(); p.saturation = r.uni();
            p.drive = r.range(1, 18); p.fold = r.range(0, 0.5f); p.compression = r.uni(); break;
    }
    return p;
}

}  // namespace e2
