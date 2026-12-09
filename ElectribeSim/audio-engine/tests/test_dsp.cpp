// DSP unit tests: filters, envelopes, distortion, kick designer, synth.
#include <cmath>
#include <vector>

#include "TestFramework.h"
#include "e2/Dsp.h"
#include "e2/KickDesigner.h"
#include "e2/Synth.h"
#include "e2/Tables.h"

using namespace e2;

namespace {
double toneGain(Svf& f, int mode, float hz) {
    f.reset();
    double inE = 0, outE = 0;
    for (int i = 0; i < 44100; ++i) {
        const float x = std::sin(2 * kPi * hz * i / 44100.0f);
        const float y = f.process(x, mode);
        if (i > 4410) { inE += x * x; outE += y * y; }
    }
    return std::sqrt(outE / inE);
}
double dominantHz(const std::vector<float>& x, size_t from, size_t to) {
    int zc = 0;
    size_t a = 0, b = 0;
    for (size_t i = from + 1; i < to && i < x.size(); ++i)
        if (x[i - 1] < 0 && x[i] >= 0) { if (!zc) a = i; b = i; ++zc; }
    return zc > 1 ? (zc - 1) * 44100.0 / (b - a) : 0;
}
}  // namespace

TEST(svf_lowpass_highpass_bandpass_response) {
    Svf f;
    f.set(1000.0f, 0.0f, 44100.0f);
    CHECK(toneGain(f, 0, 100.0f) > 0.95);
    CHECK(toneGain(f, 0, 10000.0f) < 0.02);
    CHECK(toneGain(f, 1, 100.0f) < 0.02);
    CHECK(toneGain(f, 1, 10000.0f) > 0.95);
    CHECK_NEAR(toneGain(f, 2, 1000.0f), 1.0, 0.05);
    CHECK(toneGain(f, 2, 100.0f) < 0.3);
}

TEST(svf_resonance_boosts_cutoff) {
    Svf f;
    f.set(1000.0f, 0.9f, 44100.0f);
    CHECK(toneGain(f, 0, 1000.0f) > 3.0);
}

TEST(envelope_oneshot_decay_time) {
    Envelope e;
    e.start(44100.0f, 0.0f, 0.5f, false);
    int n = 0;
    while (e.active() && n < 44100 * 2) { e.next(); ++n; }
    // decays to -80 dB in roughly 2 * (decay / 4.6 * 9.2) ~ 1.0 s
    CHECK(n > 44100 * 0.8 && n < 44100 * 1.2);
}

TEST(envelope_hold_when_decay_max) {
    Envelope e;
    e.start(44100.0f, 0.0f, knobToSeconds(127.0f, 0.01f, 10.0f), false);
    for (int i = 0; i < 44100 * 3; ++i) e.next();
    CHECK(e.active());
    CHECK_NEAR(e.value, 1.0, 1e-6);
}

TEST(envelope_kill_is_fast_but_smooth) {
    Envelope e;
    e.start(44100.0f, 0.0f, 1.0f, true);
    for (int i = 0; i < 100; ++i) e.next();
    e.kill(44100.0f);
    float prev = e.value, maxStep = 0;
    int n = 0;
    while (e.active()) { const float v = e.next(); maxStep = std::max(maxStep, prev - v); prev = v; ++n; }
    CHECK(n < 200);
    CHECK(maxStep < 0.01f);
}

TEST(fast_tanh_accuracy) {
    for (float x = -5; x <= 5; x += 0.01f) CHECK_NEAR(fastTanh(x), std::tanh(x), 0.025);
}

TEST(cutoff_mapping_monotonic) {
    float prev = 0;
    for (int k = 0; k <= 127; ++k) { const float hz = cutoffToHz(k); CHECK(hz > prev); prev = hz; }
    CHECK_NEAR(cutoffToHz(0), 20.0, 0.01);
    CHECK_NEAR(cutoffToHz(127), 20000.0, 1.0);
}

TEST(mod_type_table_has_72_unique_names) {
    for (int i = 1; i <= kNumModTypes; ++i) {
        CHECK(modType(i).name[0] != 0);
        CHECK(modType(i).dest != 0);
        for (int j = 1; j < i; ++j) CHECK(std::string(modType(i).name) != modType(j).name);
    }
}

TEST(scale_quantisation) {
    // A aeolian from A3 (57): degrees A B C D E F G
    CHECK(scaleNote(57, 6, 0.0f, 2) == 57);
    CHECK(scaleNote(57, 6, 0.999f, 2) == 57 + 24);
    CHECK(scaleNote(48, 0, 0.5f, 1) == 48 + 6);
}

TEST(kick_designer_renders_valid_kick) {
    for (int style = 0; style < 7; ++style) {
        for (uint32_t seed = 1; seed <= 3; ++seed) {
            const KickParams p = randomKick(seed, style);
            auto s = renderKick(p, 44100.0f, seed);
            CHECK(s->frames == static_cast<int>(p.length * 44100.0f));
            float pk = 0;
            bool finite = true;
            for (float v : s->left) { pk = std::max(pk, std::fabs(v)); finite = finite && std::isfinite(v); }
            CHECK(finite);
            CHECK_NEAR(pk, std::pow(10.0, -1.0 / 20.0), 0.01);
        }
    }
    KickParams p;
    p.tail = 0.9f;
    p.tailPitch = 50.0f;
    p.endFreq = 50.0f;
    p.distortion = 0.0f;
    p.saturation = 0.0f;
    p.click = 0.0f;
    p.punch = 0.0f;
    p.drive = 1.0f;
    p.softClip = 0.0f;
    p.length = 0.8f;
    auto s = renderKick(p);
    CHECK_NEAR(dominantHz(s->left, 6000, 25000), 50.0, 4.0);
}

TEST(kick_json_roundtrip) {
    KickParams p = randomKick(77, 1);
    KickParams q = kickFromJson(kickToJson(p));
    CHECK_NEAR(q.tailPitch, p.tailPitch, 0.001);
    CHECK_NEAR(q.drive, p.drive, 0.001);
    CHECK_NEAR(q.hardClip, p.hardClip, 0.001);
}

TEST(synth_renders_correct_pitch_and_stereo_unison) {
    SynthPatch p;
    p.osc1 = SW_SINE;
    p.oscMix = 0.0f;
    p.cutoff = 18000.0f;
    p.sustain = 1.0f;
    auto s = renderSynthNote(p, 57, 0.5f);  // A3 = 220 Hz
    CHECK(!s->stereo());
    CHECK_NEAR(dominantHz(s->left, 2000, 20000), 220.0, 1.5);
    p.unison = 5;
    p.osc1 = SW_SAW;
    auto u = renderSynthNote(p, 45, 0.3f);
    CHECK(u->stereo());
    for (int mode = 0; mode <= SM_LEAD; ++mode) {
        SynthPatch m;
        m.mode = mode;
        m.filter = mode == SM_ACID ? SF_LADDER : SF_LP;
        m.resonance = 0.8f;
        m.filterEnv = 3000.0f;
        auto r = renderSynthNote(m, 48, 0.2f);
        float pk = 0;
        bool finite = true;
        for (float v : r->left) { pk = std::max(pk, std::fabs(v)); finite = finite && std::isfinite(v); }
        CHECK(finite);
        CHECK(pk > 0.5f && pk < 1.0f);
    }
}
