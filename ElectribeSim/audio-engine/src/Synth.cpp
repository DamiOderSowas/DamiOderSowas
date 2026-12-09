#include "e2/Synth.h"

#include <algorithm>
#include <cmath>
#include <vector>

#include "e2/Dsp.h"

namespace e2 {

namespace {
struct Field { const char* key; float SynthPatch::*f; };
struct IField { const char* key; int SynthPatch::*f; };
const Field kFields[] = {
    {"osc2Semis", &SynthPatch::osc2Semis}, {"osc2Cents", &SynthPatch::osc2Cents}, {"oscMix", &SynthPatch::oscMix},
    {"subLevel", &SynthPatch::subLevel}, {"noiseLevel", &SynthPatch::noiseLevel}, {"fmAmount", &SynthPatch::fmAmount},
    {"fmRatio", &SynthPatch::fmRatio}, {"unisonDetune", &SynthPatch::unisonDetune}, {"glide", &SynthPatch::glide},
    {"glideFrom", &SynthPatch::glideFrom}, {"attack", &SynthPatch::attack}, {"decay", &SynthPatch::decay},
    {"sustain", &SynthPatch::sustain}, {"release", &SynthPatch::release}, {"cutoff", &SynthPatch::cutoff},
    {"resonance", &SynthPatch::resonance}, {"filterEnv", &SynthPatch::filterEnv}, {"filterDecay", &SynthPatch::filterDecay},
    {"lfoRate", &SynthPatch::lfoRate}, {"lfoDepth", &SynthPatch::lfoDepth}, {"pitchEnv", &SynthPatch::pitchEnv},
    {"pitchEnvDecay", &SynthPatch::pitchEnvDecay}, {"drive", &SynthPatch::drive}, {"volume", &SynthPatch::volume},
};
const IField kIFields[] = {
    {"mode", &SynthPatch::mode}, {"osc1", &SynthPatch::osc1}, {"osc2", &SynthPatch::osc2},
    {"unison", &SynthPatch::unison}, {"filter", &SynthPatch::filter}, {"lfoDest", &SynthPatch::lfoDest},
};

inline float wave(int w, float ph, float dt, uint32_t& rng) {
    auto blep = [](float t, float d) {
        if (t < d) { t /= d; return t + t - t * t - 1.0f; }
        if (t > 1.0f - d) { t = (t - 1.0f) / d; return t * t + t + t + 1.0f; }
        return 0.0f;
    };
    switch (w) {
        case SW_SINE: return std::sin(kTwoPi * ph);
        case SW_SQUARE: {
            float s = ph < 0.5f ? 1.0f : -1.0f;
            float p2 = ph + 0.5f;
            if (p2 >= 1.0f) p2 -= 1.0f;
            return s + blep(ph, dt) - blep(p2, dt);
        }
        case SW_SAW: return 2.0f * ph - 1.0f - blep(ph, dt);
        case SW_TRIANGLE: return ph < 0.5f ? 4.0f * ph - 1.0f : 3.0f - 4.0f * ph;
        default:
            rng = rng * 1664525u + 1013904223u;
            return static_cast<float>(rng >> 8) / 8388608.0f - 1.0f;
    }
}
}  // namespace

SynthPatch synthFromJson(const Json& j) {
    SynthPatch p;
    p.name = j["name"].str();
    for (const auto& f : kFields) if (j.has(f.key)) p.*f.f = static_cast<float>(j[f.key].num());
    for (const auto& f : kIFields) if (j.has(f.key)) p.*f.f = j[f.key].integer();
    p.unison = std::clamp(p.unison, 1, 7);
    p.resonance = clampf(p.resonance, 0.0f, 0.98f);
    return p;
}

Json synthToJson(const SynthPatch& p) {
    Json j = Json::object();
    j.set("name", Json::string(p.name));
    for (const auto& f : kFields) j.set(f.key, Json::number(std::round(p.*f.f * 10000.0) / 10000.0));
    for (const auto& f : kIFields) j.set(f.key, Json::number(p.*f.f));
    return j;
}

std::unique_ptr<Sample> renderSynthNote(const SynthPatch& p, int note, float gateS, float sr, uint32_t seed) {
    const float total = gateS + p.release * 1.2f + 0.01f;
    const int n = static_cast<int>(total * sr);
    std::vector<float> L(n), R(n);
    uint32_t rng = seed * 2246822519u + 3u;
    const int uni = std::clamp(p.unison, 1, 7);
    float ph1[7], ph2[7], sub = 0.0f;
    for (int u = 0; u < 7; ++u) { rng = rng * 1664525u + 1013904223u; ph1[u] = (rng >> 8) / 16777216.0f; ph2[u] = ph1[u]; }
    Svf fl, fr;
    float lad[2][4] = {};
    Lfo lfo;
    float fenv = 1.0f;
    const float fdecay = std::exp(-1.0f / (std::max(p.filterDecay, 0.005f) * sr / 4.6f));
    float amp = 0.0f;
    int stage = 0;  // 0 attack, 1 decay/sustain, 2 release
    const float atkInc = 1.0f / std::max(1.0f, p.attack * sr);
    const float decCoef = std::exp(-1.0f / (std::max(p.decay, 0.001f) * sr / 4.6f));
    const float relCoef = std::exp(-1.0f / (std::max(p.release, 0.001f) * sr / 4.6f));
    const int gateN = static_cast<int>(gateS * sr);
    const float glideCoef = p.glide > 0.0f ? std::exp(-1.0f / (p.glide * sr / 4.6f)) : 0.0f;
    float glide = p.glide > 0.0f ? p.glideFrom : 0.0f;
    // mode presets tweak behaviour
    const bool acid = p.mode == SM_ACID, screech = p.mode == SM_SCREECH;
    for (int i = 0; i < n; ++i) {
        // envelopes
        if (i == gateN) stage = 2;
        if (stage == 0) { amp += atkInc; if (amp >= 1.0f) { amp = 1.0f; stage = 1; } }
        else if (stage == 1) amp = p.sustain + (amp - p.sustain) * decCoef;
        else amp *= relCoef;
        fenv *= fdecay;
        glide *= glideCoef;
        const float t = static_cast<float>(i) / sr;
        const float lfoV = lfo.tick(p.lfoRate / sr, screech ? LFO_TRIANGLE : LFO_SINE, false);
        float semis = static_cast<float>(note) + glide + p.pitchEnv * std::exp(-t / std::max(p.pitchEnvDecay, 0.001f));
        if (p.lfoDest == LD_PITCH) semis += lfoV * p.lfoDepth * 12.0f;
        const float f = 440.0f * std::exp2((semis - 69.0f) / 12.0f);
        float sl = 0.0f, srr = 0.0f;
        const float fmIdx = p.fmAmount * 8.0f * (p.lfoDest == LD_FM ? (1.0f + lfoV * p.lfoDepth) : 1.0f);
        for (int u = 0; u < uni; ++u) {
            const float spread = uni == 1 ? 0.0f : (static_cast<float>(u) / (uni - 1) * 2.0f - 1.0f);
            const float fu = f * std::exp2(spread * p.unisonDetune / 12.0f);
            const float f2 = fu * std::exp2((p.osc2Semis + p.osc2Cents / 100.0f) / 12.0f) * (p.fmAmount > 0 ? p.fmRatio / std::exp2((p.osc2Semis + p.osc2Cents / 100.0f) / 12.0f) : 1.0f);
            const float o2 = wave(p.osc2, ph2[u], f2 / sr, rng);
            float pm = ph1[u] + fmIdx * o2 / kTwoPi;
            pm -= std::floor(pm);
            const float o1 = wave(p.osc1, pm, fu / sr, rng);
            const float v = o1 * (1.0f - p.oscMix) + (p.fmAmount > 0 ? 0.0f : o2 * p.oscMix);
            const float pan = uni == 1 ? 0.0f : spread * 0.8f;
            sl += v * (1.0f - pan) * 0.5f;
            srr += v * (1.0f + pan) * 0.5f;
            ph1[u] += fu / sr; ph1[u] -= std::floor(ph1[u]);
            ph2[u] += f2 / sr; ph2[u] -= std::floor(ph2[u]);
        }
        const float un = 1.0f / std::sqrt(static_cast<float>(uni));
        sl *= un * 2.0f; srr *= un * 2.0f;
        sub += f * 0.5f / sr; sub -= std::floor(sub);
        const float subV = std::sin(kTwoPi * sub) * p.subLevel;
        rng = rng * 1664525u + 1013904223u;
        const float nz = (static_cast<float>(rng >> 8) / 8388608.0f - 1.0f) * p.noiseLevel;
        sl += subV + nz; srr += subV + nz;
        // filter
        float cut = p.cutoff + p.filterEnv * fenv;
        if (p.lfoDest == LD_CUTOFF) cut *= std::exp2(lfoV * p.lfoDepth * 3.0f);
        cut = clampf(cut, 20.0f, sr * 0.45f);
        if (p.filter == SF_LADDER || acid) {
            const float fc = clampf(cut / sr * 1.16f, 0.0f, 0.95f);
            const float fb = 4.0f * p.resonance * (1.0f - 0.15f * fc * fc);
            const float g = 0.35013f * fc * fc * fc * fc;
            float* chans[2] = {&sl, &srr};
            for (int c = 0; c < 2; ++c) {
                float in = fastTanh(*chans[c]) - lad[c][3] * fb;
                in *= g;
                lad[c][0] = in + (1 - fc) * lad[c][0];
                lad[c][1] = lad[c][0] + (1 - fc) * lad[c][1];
                lad[c][2] = lad[c][1] + (1 - fc) * lad[c][2];
                lad[c][3] = fastTanh(lad[c][2] + (1 - fc) * lad[c][3]);
                *chans[c] = lad[c][3] * 6.0f;
            }
        } else {
            if ((i & 15) == 0) { fl.set(cut, p.resonance, sr); fr.copyCoeffs(fl); }
            const int mode = p.filter == SF_HP ? 1 : (p.filter == SF_BP ? 2 : 0);
            sl = fl.process(sl, mode);
            srr = fr.process(srr, mode);
        }
        float a = amp;
        if (p.lfoDest == LD_AMP) a *= 1.0f - p.lfoDepth * (0.5f - 0.5f * lfoV);
        sl *= a; srr *= a;
        if (p.drive > 0.0f || screech) {
            const float d = 1.0f + 12.0f * (screech ? std::max(p.drive, 0.5f) : p.drive);
            sl = fastTanh(sl * d); srr = fastTanh(srr * d);
        }
        L[i] = sl; R[i] = srr;
    }
    // normalise to -1 dBFS (+volume), fade out end
    float pk = 1e-9f;
    for (int i = 0; i < n; ++i) pk = std::max(pk, std::max(std::fabs(L[i]), std::fabs(R[i])));
    const float g = dbToGain(-1.0f + std::min(0.0f, p.volume)) / pk;
    const int fo = std::min(n, static_cast<int>(0.01f * sr));
    auto s = std::make_unique<Sample>();
    s->frames = n;
    s->sampleRate = sr;
    s->left.resize(n);
    const bool mono = uni == 1;
    if (!mono) s->right.resize(n);
    for (int i = 0; i < n; ++i) {
        float gg = g;
        if (i >= n - fo) gg *= static_cast<float>(n - 1 - i) / fo;
        s->left[i] = mono ? (L[i] + R[i]) * 0.5f * gg : L[i] * gg;
        if (!mono) s->right[i] = R[i] * gg;
    }
    s->rootNote = note;
    s->name = p.name;
    return s;
}

}  // namespace e2
