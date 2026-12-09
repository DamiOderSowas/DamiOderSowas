// File format tests: JSON, WAV, pattern JSON, MIDI.
#include <cmath>
#include <cstdio>
#include <cstring>

#include "TestFramework.h"
#include "e2/Json.h"
#include "e2/Offline.h"
#include "e2/PatternIO.h"
#include "e2/Wav.h"

using namespace e2;

TEST(json_parse_and_dump) {
    std::string err;
    Json j = Json::parse(R"({"a":1,"b":[true,false,null,"x\"y"],"c":{"d":-2.5e1}})", &err);
    CHECK(err.empty());
    CHECK(j["a"].integer() == 1);
    CHECK(j["b"].size() == 4);
    CHECK(j["b"][3].str() == "x\"y");
    CHECK_NEAR(j["c"]["d"].num(), -25.0, 1e-9);
    Json k = Json::parse(j.dump(), &err);
    CHECK(err.empty());
    CHECK(k.dump() == j.dump());
    Json bad = Json::parse("{\"a\":", &err);
    CHECK(bad.isNull());
    CHECK(!err.empty());
}

TEST(wav_roundtrip_16_24_float) {
    std::vector<float> x(2000);
    for (size_t i = 0; i < x.size(); ++i) x[i] = 0.7f * std::sin(i * 0.05f);
    for (WavFormat f : {WavFormat::Pcm16, WavFormat::Pcm24, WavFormat::Float32}) {
        auto bytes = encodeWav(x.data(), 1000, 2, 48000, f);
        auto s = decodeWav(bytes.data(), bytes.size());
        CHECK(s != nullptr);
        if (!s) continue;
        CHECK(s->frames == 1000);
        CHECK(s->stereo());
        CHECK_NEAR(s->sampleRate, 48000.0, 0.1);
        const double tol = f == WavFormat::Pcm16 ? 1e-4 : 1e-6;
        for (int i = 0; i < 1000; i += 37) {
            CHECK_NEAR(s->left[i], x[2 * i], tol);
            CHECK_NEAR(s->right[i], x[2 * i + 1], tol);
        }
    }
    uint8_t junk[20] = {'R', 'I', 'F', 'F'};
    CHECK(decodeWav(junk, sizeof junk) == nullptr);
}

TEST(pattern_json_roundtrip) {
    Pattern p;
    p.reset();
    std::snprintf(p.p.name, sizeof p.p.name, "Roundtrip");
    p.p.tempo = 175.5f;
    p.p.swing = -12;
    p.p.length = 4;
    p.p.mfxType = 19;
    p.p.chainTo = 7;
    p.parts[3].params.v[P_CUTOFF] = 55;
    p.parts[3].params.v[P_FILTER_TYPE] = 2;
    p.parts[3].params.v[P_VOICE_ASSIGN] = 0;
    p.parts[3].steps[17].on = 1;
    p.parts[3].steps[17].noteCount = 3;
    p.parts[3].steps[17].notes[0] = 60;
    p.parts[3].steps[17].notes[1] = 63;
    p.parts[3].steps[17].notes[2] = 67;
    p.parts[3].steps[17].gate = kGateTie;
    p.parts[3].steps[17].velocity = 90;
    p.p.muteMask = 0x0008;
    p.motion[0].part = 3;
    p.motion[0].param = P_CUTOFF;
    p.motion[0].values[5] = 99;
    Pattern q;
    std::string err;
    CHECK(patternFromJson(Json::parse(patternToJson(p).dump()), q, &err));
    CHECK(std::string(q.p.name) == "Roundtrip");
    CHECK_NEAR(q.p.tempo, 175.5, 0.01);
    CHECK(q.p.swing == -12);
    CHECK(q.p.length == 4);
    CHECK(q.p.mfxType == 19);
    CHECK(q.p.chainTo == 7);
    CHECK(q.p.muteMask == 0x0008);
    CHECK(q.parts[3].params.v[P_CUTOFF] == 55);
    CHECK(q.parts[3].params.v[P_FILTER_TYPE] == 2);
    CHECK(q.parts[3].params.v[P_VOICE_ASSIGN] == 0);
    CHECK(q.parts[3].steps[17].on);
    CHECK(q.parts[3].steps[17].noteCount == 3);
    CHECK(q.parts[3].steps[17].notes[2] == 67);
    CHECK(q.parts[3].steps[17].gate == kGateTie);
    CHECK(q.motion[0].part == 3 && q.motion[0].values[5] == 99 && q.motion[0].values[4] == MotionLane::kEmpty);
}

TEST(midi_export_is_valid_smf) {
    Pattern p;
    p.reset();
    p.p.tempo = 180.0f;
    for (int s = 0; s < 16; s += 4) p.parts[0].steps[s].on = 1;
    p.parts[2].steps[2].on = 1;
    auto m = patternToMidi(p, 2);
    CHECK(m.size() > 22);
    CHECK(std::memcmp(m.data(), "MThd", 4) == 0);
    CHECK(m[10] == 0 && m[11] == 3);  // tempo track + 2 part tracks
    int noteOns = 0;
    for (size_t i = 0; i + 2 < m.size(); ++i) if (m[i] == 0x90 && m[i + 1] == 60) ++noteOns;
    CHECK(noteOns >= 8);
}
