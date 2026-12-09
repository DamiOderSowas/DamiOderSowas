// Engine tests: sequencer timing, swing, pitch, voice handling, motion sequencing,
// pattern changes, song mode, clipping protection, real-time safety.
#include <algorithm>
#include <cmath>
#include <memory>
#include <vector>

#include "TestFramework.h"
#include "e2/Engine.h"
#include "e2/Offline.h"

using namespace e2;

namespace {
constexpr float SR = 44100.0f;

std::unique_ptr<Sample> clickSample(int frames = 64) {
    auto s = std::make_unique<Sample>();
    s->frames = frames;
    s->left.assign(frames, 0.0f);
    for (int i = 0; i < 8; ++i) s->left[i] = 0.9f * (1.0f - i / 8.0f);
    return s;
}

std::unique_ptr<Sample> sineSample(float hz, float seconds) {
    auto s = std::make_unique<Sample>();
    s->frames = static_cast<int>(seconds * SR);
    s->left.resize(s->frames);
    for (int i = 0; i < s->frames; ++i) s->left[i] = 0.5f * std::sin(2.0f * kPi * hz * i / SR);
    return s;
}

std::unique_ptr<Engine> makeEngine() {
    auto e = std::make_unique<Engine>();
    e->init(SR, 256);
    e->samples().set(1, clickSample(), 0);
    e->samples().set(2, sineSample(440.0f, 2.0f), 0);
    return e;
}

std::vector<float> run(Engine& e, double seconds) {
    std::vector<float> out(static_cast<size_t>(seconds * SR) * 2);
    const size_t frames = out.size() / 2;
    for (size_t i = 0; i < frames; i += 256) e.render(out.data() + i * 2, static_cast<int>(std::min<size_t>(256, frames - i)));
    return out;
}

std::vector<size_t> onsets(const std::vector<float>& st, float thr = 0.05f) {
    std::vector<size_t> on;
    bool above = false;
    for (size_t i = 0; i < st.size() / 2; ++i) {
        const float v = std::fabs(st[2 * i]) + std::fabs(st[2 * i + 1]);
        if (!above && v > thr) { on.push_back(i); above = true; }
        else if (above && v < thr * 0.2f) {
            // require a little silence before re-arming
            above = false;
        }
    }
    return on;
}

double zeroCrossFreq(const std::vector<float>& st, size_t from, size_t to) {
    int zc = 0;
    size_t first = 0, last = 0;
    for (size_t i = from + 1; i < to; ++i)
        if (st[2 * (i - 1)] < 0.0f && st[2 * i] >= 0.0f) { if (!zc) first = i; last = i; ++zc; }
    return zc > 1 ? (zc - 1) * SR / static_cast<double>(last - first) : 0.0;
}

void setAllSteps(Pattern& p, int part, int every, int gate = 48) {
    for (int s = 0; s < kMaxSteps; s += every) {
        p.parts[part].steps[s].on = 1;
        p.parts[part].steps[s].gate = static_cast<uint8_t>(gate);
    }
}
}  // namespace

TEST(sequencer_step_timing_is_sample_accurate) {
    auto e = makeEngine();
    Pattern& p = e->patternUnsafe(0);
    p.p.tempo = 120.0f;
    p.parts[0].params.v[P_SAMPLE] = 1;
    setAllSteps(p, 0, 1);
    e->play();
    auto out = run(*e, 2.2);
    auto on = onsets(out);
    CHECK(on.size() >= 16);
    const double step = 60.0 / 120.0 / 4.0 * SR;  // 5512.5 samples
    for (size_t i = 0; i < 16 && i < on.size(); ++i) CHECK_NEAR(static_cast<double>(on[i]), i * step, 1.01);
}

TEST(step_jump_restarts_at_given_step) {
    auto e = makeEngine();
    Pattern& p = e->patternUnsafe(0);
    p.p.tempo = 120.0f;
    p.parts[0].params.v[P_SAMPLE] = 1;
    p.parts[0].steps[9].on = true;   // only step 10 has a note
    e->play();
    run(*e, 0.05);
    e->jumpToStep(9);
    auto out = run(*e, 0.3);
    auto on = onsets(out);
    CHECK(!on.empty());
    if (!on.empty()) CHECK(on[0] < 300);  // fires right after the jump, not 9 steps later
}

TEST(tempo_175_bpm_bar_length) {
    auto e = makeEngine();
    Pattern& p = e->patternUnsafe(0);
    p.p.tempo = 175.0f;
    p.parts[0].params.v[P_SAMPLE] = 1;
    setAllSteps(p, 0, 4);
    e->play();
    auto out = run(*e, 3.0);
    auto on = onsets(out);
    CHECK(on.size() >= 8);
    const double beat = 60.0 / 175.0 * SR;
    for (size_t i = 0; i < 8 && i < on.size(); ++i) CHECK_NEAR(static_cast<double>(on[i]), i * beat, 1.01);
}

TEST(swing_delays_odd_steps) {
    auto e = makeEngine();
    Pattern& p = e->patternUnsafe(0);
    p.p.tempo = 120.0f;
    p.p.swing = 25;
    p.parts[0].params.v[P_SAMPLE] = 1;
    setAllSteps(p, 0, 1);
    e->play();
    auto on = onsets(run(*e, 1.0));
    const double step = 60.0 / 120.0 / 4.0 * SR;
    CHECK(on.size() >= 4);
    CHECK_NEAR(static_cast<double>(on[0]), 0.0, 1.01);
    CHECK_NEAR(static_cast<double>(on[1]), step + std::floor(0.25 * step), 1.51);
    CHECK_NEAR(static_cast<double>(on[2]), 2 * step, 1.01);
}

TEST(pitch_follows_note_and_pitch_knob) {
    auto e = makeEngine();
    Pattern& p = e->patternUnsafe(0);
    p.parts[0].params.v[P_SAMPLE] = 2;
    e->noteOn(0, 72, 127);  // one octave up -> 880 Hz
    auto out = run(*e, 0.5);
    CHECK_NEAR(zeroCrossFreq(out, 2000, 20000), 880.0, 3.0);
    e->send(Command{C_ALL_NOTES_OFF});
    run(*e, 0.05);
    e->setParam(0, P_PITCH, -12);
    e->noteOn(0, 60, 127);  // pitch knob -12 -> 220 Hz
    out = run(*e, 0.5);
    CHECK_NEAR(zeroCrossFreq(out, 2000, 20000), 220.0, 2.0);
}

TEST(lowpass_filter_attenuates) {
    auto e = makeEngine();
    auto s = std::make_unique<Sample>();
    s->frames = static_cast<int>(SR);
    s->left.resize(s->frames);
    for (int i = 0; i < s->frames; ++i) s->left[i] = 0.4f * std::sin(2 * kPi * 8000.0f * i / SR);
    e->samples().set(3, std::move(s), 0);
    e->patternUnsafe(0).parts[0].params.v[P_SAMPLE] = 3;
    e->noteOn(0, 60, 127);
    auto open = run(*e, 0.3);
    e->send(Command{C_ALL_NOTES_OFF});
    run(*e, 0.05);
    e->setParam(0, P_CUTOFF, 40);  // ~180 Hz
    e->noteOn(0, 60, 127);
    auto closed = run(*e, 0.3);
    auto rms = [](const std::vector<float>& v) { double a = 0; for (size_t i = 4000; i < v.size(); ++i) a += v[i] * v[i]; return std::sqrt(a / (v.size() - 4000)); };
    CHECK(rms(open) > 0.03);  // after -8 dB bus headroom
    CHECK(rms(closed) < rms(open) * 0.05);
    // high pass at the same cutoff passes 8 kHz
    e->send(Command{C_ALL_NOTES_OFF});
    run(*e, 0.05);
    e->setParam(0, P_FILTER_TYPE, 1);
    e->noteOn(0, 60, 127);
    auto hp = run(*e, 0.3);
    CHECK(rms(hp) > rms(open) * 0.7);
}

TEST(amp_eg_gate_release) {
    auto e = makeEngine();
    Pattern& p = e->patternUnsafe(0);
    p.parts[0].params.v[P_SAMPLE] = 2;
    p.parts[0].params.v[P_AMP_EG] = 1;
    p.parts[0].params.v[P_DECAY] = 30;  // short release
    e->noteOn(0, 60, 127);
    auto held = run(*e, 0.3);
    e->noteOff(0, 60);
    auto rel = run(*e, 0.5);
    float tailPeak = 0;
    for (size_t i = rel.size() / 2; i < rel.size(); ++i) tailPeak = std::max(tailPeak, std::fabs(rel[i]));
    float heldPeak = 0;
    for (float v : held) heldPeak = std::max(heldPeak, std::fabs(v));
    CHECK(heldPeak > 0.05f);
    CHECK(tailPeak < 0.001f);
}

TEST(mono_voice_assign_keeps_one_voice) {
    auto e = makeEngine();
    Pattern& p = e->patternUnsafe(0);
    p.parts[0].params.v[P_SAMPLE] = 2;
    p.parts[0].params.v[P_VOICE_ASSIGN] = 0;
    for (int i = 0; i < 6; ++i) { e->noteOn(0, 60 + i, 100); run(*e, 0.02); }
    run(*e, 0.02);
    CHECK(e->status().activeVoices.load() == 1);
    p.parts[1].params.v[P_SAMPLE] = 2;
    p.parts[1].params.v[P_VOICE_ASSIGN] = 2;
    for (int i = 0; i < 6; ++i) { e->noteOn(1, 60 + i, 100); run(*e, 0.01); }
    CHECK(e->status().activeVoices.load() == 7);
}

TEST(polyphony_limit_24_in_training_mode) {
    auto e = makeEngine();
    Pattern& p = e->patternUnsafe(0);
    for (int part = 0; part < kNumParts; ++part) p.parts[part].params.v[P_SAMPLE] = 2;
    for (int i = 0; i < 40; ++i) { e->noteOn(i % kNumParts, 40 + i, 100); run(*e, 0.005); }
    run(*e, 0.02);
    CHECK(e->status().activeVoices.load() <= kHwPolyphony);
    CHECK(e->status().activeVoices.load() >= kHwPolyphony - 1);
}

TEST(mute_silences_part) {
    auto e = makeEngine();
    Pattern& p = e->patternUnsafe(0);
    p.parts[0].params.v[P_SAMPLE] = 1;
    setAllSteps(p, 0, 1);
    Command m{C_SET_MUTE};
    m.a = 0;
    m.b = 1;
    e->send(m);
    e->play();
    auto out = run(*e, 1.0);
    CHECK(onsets(out).empty());
}

TEST(pattern_switch_happens_at_pattern_end) {
    auto e = makeEngine();
    Pattern& a = e->patternUnsafe(0);
    Pattern& b = e->patternUnsafe(1);
    a.p.tempo = b.p.tempo = 120.0f;
    a.parts[0].params.v[P_SAMPLE] = 1;
    b.parts[0].params.v[P_SAMPLE] = 1;
    a.parts[0].steps[0].on = 1;              // A: one hit per bar
    for (int s = 0; s < 16; s += 2) b.parts[0].steps[s].on = 1;  // B: 8 hits per bar
    e->play();
    run(*e, 0.5);
    Command sel{C_SELECT_PATTERN};
    sel.a = 1;
    sel.b = 0;
    e->send(sel);
    auto out = run(*e, 1.45);  // rest of bar 1 (1.5 s) -> no hits until the bar ends
    CHECK(onsets(out).empty());
    out = run(*e, 2.0);
    CHECK(onsets(out).size() >= 8);
    CHECK(e->status().pattern.load() == 1);
}

TEST(motion_sequence_level_lane) {
    auto e = makeEngine();
    Pattern& p = e->patternUnsafe(0);
    p.p.tempo = 120.0f;
    p.parts[0].params.v[P_SAMPLE] = 1;
    setAllSteps(p, 0, 1);
    MotionLane& L = p.motion[0];
    L.part = 0;
    L.param = P_LEVEL;
    L.smooth = 0;
    for (int s = 0; s < 16; ++s) L.values[s] = s < 8 ? 127 : 0;
    e->play();
    auto out = run(*e, 2.0);
    const size_t half = static_cast<size_t>(1.0 * SR);
    float first = 0, second = 0;
    for (size_t i = 0; i < half; ++i) first = std::max(first, std::fabs(out[2 * i]));
    for (size_t i = half + 100; i < 2 * half - 100; ++i) second = std::max(second, std::fabs(out[2 * i]));
    CHECK(first > 0.1f);
    CHECK(second < 0.001f);
}

TEST(song_mode_plays_sections_and_stops) {
    auto e = makeEngine();
    for (int s = 0; s < 3; ++s) {
        Pattern& p = e->patternUnsafe(10 + s);
        p.p.tempo = 240.0f;
        p.parts[0].params.v[P_SAMPLE] = 1;
        p.parts[0].steps[0].on = 1;
    }
    Song& song = e->stagedSong();
    song.sectionCount = 3;
    for (int s = 0; s < 3; ++s) { song.sections[s].pattern = static_cast<int16_t>(10 + s); song.sections[s].repeats = static_cast<uint8_t>(s + 1); }
    RenderOptions o;
    o.tailSeconds = 0.0f;
    auto out = renderSong(*e, o, 60.0f);
    // 1+2+3 = 6 bars at 240 BPM = 6 s
    CHECK_NEAR(out.size() / 2 / SR, 6.0, 0.02);
    CHECK(onsets(out).size() == 6);
}

TEST(pattern_chain_fw2) {
    auto e = makeEngine();
    Pattern& a = e->patternUnsafe(0);
    Pattern& b = e->patternUnsafe(5);
    a.p.tempo = b.p.tempo = 240.0f;
    a.p.chainTo = 5;
    a.p.chainRepeat = 2;
    Command c{C_SET_CHAIN_ENABLED};
    c.b = 1;
    e->send(c);
    e->play();
    run(*e, 1.9);
    CHECK(e->status().pattern.load() == 0);
    run(*e, 0.3);
    CHECK(e->status().pattern.load() == 5);
}

TEST(output_never_clips) {
    auto e = makeEngine();
    auto loud = std::make_unique<Sample>();
    loud->frames = static_cast<int>(SR);
    loud->left.assign(loud->frames, 0.99f);
    for (int i = 0; i < loud->frames; ++i) loud->left[i] = (i / 50) % 2 ? 0.99f : -0.99f;
    e->samples().set(4, std::move(loud), 0);
    Pattern& p = e->patternUnsafe(0);
    for (int part = 0; part < kNumParts; ++part) { p.parts[part].params.v[P_SAMPLE] = 4; p.parts[part].params.v[P_LEVEL] = 127; }
    for (int part = 0; part < kNumParts; ++part) e->noteOn(part, 60, 127);
    auto out = run(*e, 0.5);
    float pk = 0;
    for (float v : out) pk = std::max(pk, std::fabs(v));
    CHECK(pk <= 0.999f);
    CHECK(pk > 0.5f);
}

TEST(stop_is_click_free_and_starts_silent) {
    auto e = makeEngine();
    auto out = run(*e, 0.1);
    float pk = 0;
    for (float v : out) pk = std::max(pk, std::fabs(v));
    CHECK(pk == 0.0f);
    Pattern& p = e->patternUnsafe(0);
    p.parts[0].params.v[P_SAMPLE] = 2;
    p.parts[0].params.v[P_AMP_EG] = 1;
    p.parts[0].params.v[P_DECAY] = 20;
    p.parts[0].steps[0].on = 1;
    p.parts[0].steps[0].gate = kGateTie;
    e->play();
    run(*e, 0.05);
    e->stop();
    out = run(*e, 0.2);
    // largest sample-to-sample jump after stop stays small (no hard cut)
    float jump = 0;
    for (size_t i = 1; i < out.size() / 2; ++i) jump = std::max(jump, std::fabs(out[2 * i] - out[2 * (i - 1)]));
    CHECK(jump < 0.1f);
}

TEST(render_path_is_allocation_free) {
    auto e = makeEngine();
    Pattern& p = e->patternUnsafe(0);
    for (int part = 0; part < 8; ++part) {
        p.parts[part].params.v[P_SAMPLE] = part % 2 ? 2 : 1;
        p.parts[part].params.v[P_IFX_ON] = 1;
        p.parts[part].params.v[P_IFX_TYPE] = 1 + part * 4;
        p.parts[part].params.v[P_MFX_SEND] = 1;
        p.parts[part].params.v[P_MOD_TYPE] = 1 + part * 9;
        p.parts[part].params.v[P_MOD_DEPTH] = 80;
        setAllSteps(p, part, 1 + part % 3);
    }
    std::vector<float> buf(512);
    e->play();
    e->render(buf.data(), 256);
    g_allocCount = 0;
    g_countAllocs = true;
    for (int i = 0; i < 2000; ++i) {
        if (i % 50 == 0) { Command c{C_MFX_TOUCH}; c.f1 = (i % 7) / 7.0f; c.f2 = 0.5f; c.b = 1; e->send(c); }
        if (i % 120 == 0) { Command c{C_MFX_TYPE}; c.a = static_cast<int16_t>(1 + (i / 120) % 32); e->send(c); }
        e->render(buf.data(), 256);
    }
    g_countAllocs = false;
    CHECK(g_allocCount == 0);
}

TEST(all_ifx_and_mfx_types_process_audio) {
    for (int bank = 0; bank < 2; ++bank) {
        const int count = bank == 0 ? kNumIfxTypes : kNumMfxTypes;
        for (int t = 0; t < count; ++t) {
            FxUnit fx;
            fx.init(SR, 2.0f);
            fx.setType(bank == 0 ? &kIfxTypes[t] : &kMfxTypes[t]);
            std::vector<float> l(256), r(256);
            double diff = 0.0;
            bool finite = true;
            uint32_t rng = 1;
            for (int blk = 0; blk < 200; ++blk) {
                for (int i = 0; i < 256; ++i) {
                    rng = rng * 1664525u + 1013904223u;
                    const float n = (rng >> 8) / 8388608.0f - 1.0f;
                    const float s = 0.3f * std::sin(2 * kPi * 110.0f * (blk * 256 + i) / SR) + 0.2f * n;
                    l[i] = s;
                    r[i] = s * 0.9f;
                }
                std::vector<float> l0 = l, r0 = r;
                const float x = bank == 0 ? 0.8f : 0.7f;
                const float y = bank == 0 ? kIfxTypes[t].p2 : 0.6f;
                fx.process(l.data(), r.data(), 256, x, y, 175.0f, true);
                for (int i = 0; i < 256; ++i) {
                    if (!std::isfinite(l[i]) || !std::isfinite(r[i])) finite = false;
                    diff += std::fabs(l[i] - l0[i]) + std::fabs(r[i] - r0[i]);
                }
            }
            if (!finite || diff < 1.0) std::printf("    %s type %d (%s): finite=%d diff=%.3f\n", bank ? "MFX" : "IFX", t + 1,
                                                    bank ? kMfxTypes[t].name : kIfxTypes[t].name, finite, diff);
            CHECK(finite);
            CHECK(diff > 1.0);
        }
    }
}

TEST(staged_pattern_commit) {
    auto e = makeEngine();
    e->staging().reset();
    std::snprintf(e->staging().p.name, sizeof e->staging().p.name, "Staged");
    e->staging().p.tempo = 199.0f;
    e->markStagingBusy();
    Command c{C_COMMIT_STAGED};
    c.a = 42;
    e->send(c);
    run(*e, 0.01);
    CHECK(!e->stagingBusy());
    CHECK_NEAR(e->patternUnsafe(42).p.tempo, 199.0, 0.01);
}

TEST(touch_scale_plays_scale_notes) {
    auto e = makeEngine();
    Pattern& p = e->patternUnsafe(0);
    p.parts[0].params.v[P_SAMPLE] = 2;
    p.p.key = 9;   // A
    p.p.scale = 6; // Aeolian
    Command m{C_SET_TOUCH_MODE};
    m.a = 1;
    e->send(m);
    Command t{C_TOUCH_KEY};
    t.a = 0;
    t.f1 = 0.0f;
    t.f2 = 1.0f;
    t.b = 1;
    e->send(t);
    auto out = run(*e, 0.4);
    // root note A3 (57) relative to 60 -> 440 * 2^(-3/12) = 370 Hz
    CHECK_NEAR(zeroCrossFreq(out, 3000, 15000), 440.0 * std::pow(2.0, -3.0 / 12.0), 3.0);
}

TEST(gate_arp_retriggers_in_time) {
    auto e = makeEngine();
    Pattern& p = e->patternUnsafe(0);
    p.p.tempo = 120.0f;
    p.parts[0].params.v[P_SAMPLE] = 1;
    p.p.gateArp = 2;  // Gate 16-02: every 1/16
    Command m{C_SET_TOUCH_MODE};
    m.a = 2;
    e->send(m);
    Command t{C_TOUCH_KEY};
    t.f1 = 0.5f;
    t.f2 = 0.5f;
    t.b = 1;
    e->send(t);
    auto on = onsets(run(*e, 1.0));
    CHECK(on.size() >= 7);
    const double cell = 60.0 / 120.0 / 4.0 * SR;
    for (size_t i = 1; i < on.size() && i < 6; ++i) CHECK_NEAR(static_cast<double>(on[i] - on[i - 1]), cell, 33.0);
}
