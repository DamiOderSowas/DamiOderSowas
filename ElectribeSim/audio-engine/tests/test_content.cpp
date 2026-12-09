// Content integrity: factory soundbank, demo patterns, demo songs, presets.
#include <algorithm>
#include <cmath>
#include <dirent.h>
#include <string>
#include <vector>

#include "TestFramework.h"
#include "e2/KickDesigner.h"
#include "e2/Offline.h"
#include "e2/PatternIO.h"
#include "e2/Synth.h"

using namespace e2;

namespace {
const std::string kAssets = std::string(E2_SOURCE_ROOT) + "/app/src/main/assets";

std::vector<std::string> listJson(const std::string& dir) {
    std::vector<std::string> out;
    if (DIR* d = opendir(dir.c_str())) {
        while (dirent* e = readdir(d)) {
            const std::string n = e->d_name;
            if (n.size() > 5 && n.substr(n.size() - 5) == ".json") out.push_back(dir + "/" + n);
        }
        closedir(d);
    }
    std::sort(out.begin(), out.end());
    return out;
}

Engine& sharedEngine() {
    static Engine* e = [] {
        auto* en = new Engine();
        en->init(44100.0f, 256);
        std::string err;
        loadSoundbank(*en, kAssets + "/soundbank", nullptr, &err);
        return en;
    }();
    return *e;
}

float peakOf(const std::vector<float>& v) {
    float p = 0;
    for (float x : v) p = std::max(p, std::fabs(x));
    return p;
}
}  // namespace

TEST(factory_soundbank_loads_500_samples) {
    Engine e;
    e.init(44100.0f, 256);
    std::vector<BankEntryInfo> info;
    std::string err;
    const int n = loadSoundbank(e, kAssets + "/soundbank", &info, &err);
    if (!err.empty()) std::printf("    %s\n", err.c_str());
    CHECK(n >= 500);
    CHECK(e.samples().count() == n);
    for (const auto& b : info) {
        const Sample* s = e.samples().get(b.number);
        CHECK(s && s->frames > 100);
    }
}

TEST(demo_patterns_load_and_produce_audio) {
    auto files = listJson(kAssets + "/patterns");
    CHECK(files.size() >= 50);
    Engine& e = sharedEngine();
    int slot = 0;
    for (const auto& f : files) {
        std::string txt, err;
        CHECK(readTextFile(f, txt));
        Pattern& p = e.patternUnsafe(slot);
        const bool ok = patternFromJson(Json::parse(txt, &err), p, &err);
        if (!ok) std::printf("    %s: %s\n", f.c_str(), err.c_str());
        CHECK(ok);
        RenderOptions o;
        o.tailSeconds = 0.2f;
        auto audio = renderPattern(e, slot, o);
        const float pk = peakOf(audio);
        if (pk < 0.05f) std::printf("    silent pattern: %s\n", f.c_str());
        CHECK(pk > 0.05f);
        CHECK(pk <= 0.999f);
        slot = (slot + 1) % 200;
    }
}

TEST(demo_songs_have_all_sections_and_render) {
    auto files = listJson(kAssets + "/songs");
    CHECK(files.size() >= 10);
    Engine& e = sharedEngine();
    for (const auto& f : files) {
        std::string txt, err;
        CHECK(readTextFile(f, txt));
        Json j = Json::parse(txt, &err);
        CHECK(songFromJson(j, e.stagedSong(), &e.patternUnsafe(0), 200, 50, &err));
        std::vector<std::string> names;
        for (int i = 0; i < e.stagedSong().sectionCount; ++i) names.push_back(e.stagedSong().sections[i].name);
        for (const char* need : {"Intro", "Build-up", "Drop 1", "Break", "Build-up 2", "Drop 2", "Outro"})
            CHECK(std::find(names.begin(), names.end(), std::string(need)) != names.end());
        RenderOptions o;
        o.tailSeconds = 0.0f;
        auto audio = renderSong(e, o, 400.0f);
        const double secs = audio.size() / 2 / 44100.0;
        CHECK(secs > 60.0);
        CHECK(peakOf(audio) > 0.1f && peakOf(audio) <= 0.999f);
    }
}

TEST(kick_and_synth_presets_render) {
    std::string txt, err;
    CHECK(readTextFile(kAssets + "/presets/kick_presets.json", txt));
    Json k = Json::parse(txt, &err);
    CHECK(k["presets"].size() >= 50);
    for (size_t i = 0; i < k["presets"].size(); ++i) {
        auto s = renderKick(kickFromJson(k["presets"][i]["params"]));
        CHECK(s && s->frames > 1000);
    }
    CHECK(readTextFile(kAssets + "/presets/synth_presets.json", txt));
    Json sj = Json::parse(txt, &err);
    CHECK(sj["presets"].size() >= 50);
    for (size_t i = 0; i < sj["presets"].size(); ++i) {
        auto s = renderSynthNote(synthFromJson(sj["presets"][i]), 48, 0.3f);
        float pk = 0;
        for (float v : s->left) pk = std::max(pk, std::fabs(v));
        CHECK(pk > 0.3f && std::isfinite(pk));
    }
}
