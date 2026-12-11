// WebAssembly C API of the engine (Emscripten). Mirrors audio-engine/jni/e2jni.cpp, but in the
// browser each instance is single-threaded: the AudioWorklet instance applies commands and
// renders on the same thread, the main-thread instance never renders in real time (it serves
// exports, waveform views and sample rendering). So every command is applied immediately and
// the staging buffer of the Android build is not needed.
#include <emscripten/emscripten.h>

#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <map>
#include <memory>
#include <string>
#include <vector>

#include "e2/Engine.h"
#include "e2/KickDesigner.h"
#include "e2/Offline.h"
#include "e2/PatternIO.h"
#include "e2/Synth.h"
#include "e2/Wav.h"

using namespace e2;

namespace {

std::unique_ptr<Engine> gEngine;
std::string gError;
std::vector<float> gRenderBuf;

void apply() { gEngine->drainCommands(); }

bool writePcm(const std::string& path, const std::vector<float>& pcm, int sr, int fmt) {
    const WavFormat f = fmt == 2 ? WavFormat::Float32 : fmt == 1 ? WavFormat::Pcm24 : WavFormat::Pcm16;
    return writeWavFile(path, pcm.data(), pcm.size() / 2, 2, sr, f, &gError);
}

bool setSample(int number, std::unique_ptr<Sample> s) {
    if (!s) return false;
    gEngine->samples().set(number, std::move(s), gEngine->status().epoch.load());
    gEngine->collectGarbage();
    return true;
}

uint32_t rd32(const uint8_t* p) { return p[0] | (p[1] << 8) | (p[2] << 16) | (uint32_t(p[3]) << 24); }

}  // namespace

extern "C" {

EMSCRIPTEN_KEEPALIVE void e2_init(int sampleRate) {
    gEngine = std::make_unique<Engine>();
    gEngine->init(static_cast<float>(sampleRate));
}

EMSCRIPTEN_KEEPALIVE const char* e2_last_error() { return gError.c_str(); }

// Soundbank pack (built by web/build.gradle.kts): repeated [u32 nameLen][name][u32 size][bytes],
// names relative to the soundbank directory ("index.json", "kick/....wav").
EMSCRIPTEN_KEEPALIVE int e2_load_soundbank_pack(const uint8_t* data, int len) {
    std::map<std::string, std::pair<const uint8_t*, uint32_t>> files;
    int pos = 0;
    while (pos + 8 <= len) {
        const uint32_t nl = rd32(data + pos); pos += 4;
        if (pos + static_cast<int>(nl) + 4 > len) break;
        std::string name(reinterpret_cast<const char*>(data + pos), nl); pos += nl;
        const uint32_t sz = rd32(data + pos); pos += 4;
        if (pos + static_cast<int64_t>(sz) > len) break;
        files["soundbank/" + name] = {data + pos, sz};
        pos += sz;
    }
    FileReader reader = [&files](const std::string& path, std::vector<uint8_t>& out) {
        auto it = files.find(path);
        if (it == files.end()) return false;
        out.assign(it->second.first, it->second.first + it->second.second);
        return true;
    };
    apply();
    const int n = loadSoundbank(*gEngine, "soundbank", nullptr, &gError, reader);
    gEngine->collectGarbage();
    return n;
}

EMSCRIPTEN_KEEPALIVE int e2_load_sample_file(int number, const char* path) {
    return setSample(number, loadWavFile(path, &gError)) ? 1 : 0;
}

EMSCRIPTEN_KEEPALIVE int e2_render_kick(int number, const char* json, int seed) {
    Json j = Json::parse(json, &gError);
    if (!j.isObject()) return 0;
    return setSample(number, renderKick(kickFromJson(j), 44100.0f, static_cast<uint32_t>(seed))) ? 1 : 0;
}

EMSCRIPTEN_KEEPALIVE int e2_render_synth(int number, const char* json, int note, float gate) {
    Json j = Json::parse(json, &gError);
    if (!j.isObject()) return 0;
    return setSample(number, renderSynthNote(synthFromJson(j), note, gate)) ? 1 : 0;
}

EMSCRIPTEN_KEEPALIVE int e2_save_sample(int number, const char* path) {
    const Sample* s = gEngine->samples().get(number);
    if (!s) { gError = "empty sample slot"; return 0; }
    std::vector<float> inter(static_cast<size_t>(s->frames) * 2);
    for (int i = 0; i < s->frames; ++i) {
        inter[2 * i] = s->left[i];
        inter[2 * i + 1] = s->stereo() ? s->right[i] : s->left[i];
    }
    return writeWavFile(path, inter.data(), s->frames, 2, static_cast<int>(s->sampleRate), WavFormat::Pcm16, &gError) ? 1 : 0;
}

// out[5] = frames, channels, sampleRate, rootNote, loop
EMSCRIPTEN_KEEPALIVE void e2_sample_info(int number, int* out) {
    const Sample* s = gEngine->samples().get(number);
    int v[5] = {0, 0, 0, 60, 0};
    if (s) { v[0] = s->frames; v[1] = s->stereo() ? 2 : 1; v[2] = static_cast<int>(s->sampleRate); v[3] = s->rootNote; v[4] = s->loop; }
    std::memcpy(out, v, sizeof v);
}

// out[2*buckets] = min/max pairs
EMSCRIPTEN_KEEPALIVE void e2_sample_waveform(int number, int buckets, float* out) {
    const Sample* s = gEngine->samples().get(number);
    std::fill(out, out + 2 * buckets, 0.0f);
    if (!s || s->frames <= 0) return;
    for (int b = 0; b < buckets; ++b) {
        const int a0 = static_cast<int>(static_cast<int64_t>(s->frames) * b / buckets);
        const int a1 = std::max(a0 + 1, static_cast<int>(static_cast<int64_t>(s->frames) * (b + 1) / buckets));
        float lo = 1.0f, hi = -1.0f;
        for (int i = a0; i < a1 && i < s->frames; ++i) {
            const float x = s->stereo() ? 0.5f * (s->left[i] + s->right[i]) : s->left[i];
            lo = std::min(lo, x);
            hi = std::max(hi, x);
        }
        out[2 * b] = lo;
        out[2 * b + 1] = hi;
    }
}

EMSCRIPTEN_KEEPALIVE int e2_command(int type, int a, int b, int c, int d, int i1, float f1, float f2) {
    Command cmd{static_cast<CmdType>(type)};
    cmd.a = static_cast<int16_t>(a);
    cmd.b = static_cast<int16_t>(b);
    cmd.c = static_cast<int16_t>(c);
    cmd.d = static_cast<int16_t>(d);
    cmd.i1 = i1;
    cmd.f1 = f1;
    cmd.f2 = f2;
    const bool ok = gEngine->send(cmd);
    apply();
    return ok ? 1 : 0;
}

EMSCRIPTEN_KEEPALIVE int e2_set_step(int part, int step, int on, const int* notes, int noteCount, int vel, int gate) {
    Command c{C_SET_STEP};
    c.a = static_cast<int16_t>(part);
    c.b = static_cast<int16_t>(step);
    c.c = on ? 1 : 0;
    c.d = static_cast<int16_t>(vel);
    c.i1 = gate;
    if (noteCount <= 0) {
        c.noteCount = 1;
        c.notes[0] = kDefaultNote;
    } else {
        const int m = std::min(noteCount, kMaxNotesPerStep);
        c.noteCount = static_cast<uint8_t>(m);
        for (int i = 0; i < m; ++i) c.notes[i] = static_cast<uint8_t>(std::clamp(notes[i], 0, 127));
    }
    const bool ok = gEngine->send(c);
    apply();
    return ok ? 1 : 0;
}

EMSCRIPTEN_KEEPALIVE int e2_load_pattern(int slot, const char* json) {
    if (slot < 0 || slot >= kNumPatterns) return 0;
    Json j = Json::parse(json, &gError);
    apply();
    return patternFromJson(j, gEngine->patternUnsafe(slot), &gError) ? 1 : 0;
}

EMSCRIPTEN_KEEPALIVE int e2_load_song(const char* json, int firstSlot) {
    Json j = Json::parse(json, &gError);
    apply();
    std::vector<Pattern> tmp(kNumPatterns - firstSlot);
    Song song;
    if (!songFromJson(j, song, tmp.data(), 0, static_cast<int>(tmp.size()), &gError)) return 0;
    const int n = static_cast<int>(j["patterns"].size());
    for (int i = 0; i < n; ++i) std::memcpy(static_cast<void*>(&gEngine->patternUnsafe(firstSlot + i)), &tmp[i], sizeof(Pattern));
    for (int i = 0; i < song.sectionCount; ++i) song.sections[i].pattern = static_cast<int16_t>(song.sections[i].pattern + firstSlot);
    gEngine->stagedSong() = song;
    return 1;
}

// ints[6+16] = step, pattern, playing, songSection, activeVoices, loops, part triggers 1..16
// floats[3+16] = stepFraction, masterPeakL, masterPeakR, part peaks 1..16
EMSCRIPTEN_KEEPALIVE void e2_status(int* ints, float* floats) {
    const EngineStatus& s = gEngine->status();
    ints[0] = s.step.load(); ints[1] = s.pattern.load(); ints[2] = s.playing.load() ? 1 : 0;
    ints[3] = s.songSection.load(); ints[4] = s.activeVoices.load(); ints[5] = static_cast<int>(s.loops.load());
    for (int p = 0; p < kNumParts; ++p) ints[6 + p] = static_cast<int>(s.partTrig[p].load());
    floats[0] = s.stepFraction.load(); floats[1] = s.masterPeakL.load(); floats[2] = s.masterPeakR.load();
    for (int p = 0; p < kNumParts; ++p) floats[3 + p] = s.partPeak[p].load();
}

// Real-time rendering (AudioWorklet): returns a pointer to `frames` interleaved stereo floats.
EMSCRIPTEN_KEEPALIVE float* e2_render(int frames) {
    if (static_cast<int>(gRenderBuf.size()) < frames * 2) gRenderBuf.resize(static_cast<size_t>(frames) * 2);
    for (int pos = 0; pos < frames; pos += 128) gEngine->render(gRenderBuf.data() + 2 * pos, std::min(128, frames - pos));
    return gRenderBuf.data();
}

// Export: mode 0 = pattern (slot, loops), 1 = song; soloPart >= 0 renders a stem.
EMSCRIPTEN_KEEPALIVE int e2_export_wav(int mode, int slot, int loops, int soloPart, const char* path, int fmt) {
    apply();
    RenderOptions opt;
    opt.loops = std::max(1, loops);
    opt.soloPart = soloPart;
    const int prevPattern = gEngine->status().pattern.load();
    std::vector<float> pcm = mode == 1 ? renderSong(*gEngine, opt) : renderPattern(*gEngine, slot, opt);
    Command back{C_SELECT_PATTERN};
    back.a = static_cast<int16_t>(prevPattern);
    back.b = 1;
    gEngine->send(back);
    apply();
    gEngine->collectGarbage();
    if (pcm.empty()) { gError = "nothing rendered"; return 0; }
    return writePcm(path, pcm, static_cast<int>(gEngine->sampleRate()), fmt) ? 1 : 0;
}

EMSCRIPTEN_KEEPALIVE int e2_export_midi(int slot, int loops, const char* path) {
    apply();
    auto bytes = patternToMidi(gEngine->patternUnsafe(slot), std::max(1, loops));
    FILE* f = std::fopen(path, "wb");
    if (!f) { gError = "cannot open file"; return 0; }
    const bool ok = std::fwrite(bytes.data(), 1, bytes.size(), f) == bytes.size();
    std::fclose(f);
    return ok ? 1 : 0;
}

EMSCRIPTEN_KEEPALIVE void e2_collect_garbage() { gEngine->collectGarbage(); }

}  // extern "C"
