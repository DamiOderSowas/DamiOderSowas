// JNI bridge: de.electribesim.engine.NativeEngine <-> e2::Engine.
// All functions are called from one control thread (the UI / firmware thread);
// the audio thread only runs Engine::render().
#include <jni.h>

#include <algorithm>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <memory>
#include <string>
#include <thread>
#include <vector>

#include "AudioOutput.h"
#include "e2/Engine.h"
#include "e2/KickDesigner.h"
#include "e2/Offline.h"
#include "e2/PatternIO.h"
#include "e2/Synth.h"
#include "e2/Wav.h"

#ifdef __ANDROID__
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#endif

using namespace e2;

namespace {

struct Handle {
    std::unique_ptr<Engine> engine = std::make_unique<Engine>();
    std::unique_ptr<AudioOutput> out;
    bool lowLatency = true;
    int bursts = 2;
    std::string lastError;
};

Handle* H(jlong h) { return reinterpret_cast<Handle*>(h); }

std::string str(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string r(c);
    env->ReleaseStringUTFChars(s, c);
    return r;
}

bool streamRunning(Handle* h) { return h->out && h->out->running(); }

// Without a running audio thread commands are applied synchronously.
void flush(Handle* h) {
    if (!streamRunning(h)) h->engine->drainCommands();
}

// Pauses the audio stream for offline work (export, bulk loads); resumes on destruction.
struct OfflineScope {
    Handle* h;
    bool wasRunning;
    explicit OfflineScope(Handle* hh) : h(hh), wasRunning(streamRunning(hh)) {
        if (wasRunning) h->out->stop();
        h->engine->drainCommands();
    }
    ~OfflineScope() {
        h->engine->collectGarbage();
        if (wasRunning) h->out->start(*h->engine);
    }
};

bool writePcm(const std::string& path, const std::vector<float>& pcm, int sr, int fmt, std::string* err) {
    const WavFormat f = fmt == 2 ? WavFormat::Float32 : fmt == 1 ? WavFormat::Pcm24 : WavFormat::Pcm16;
    return writeWavFile(path, pcm.data(), pcm.size() / 2, 2, sr, f, err);
}

}  // namespace

#define JF(ret, name) extern "C" JNIEXPORT ret JNICALL Java_de_electribesim_engine_NativeEngine_##name

JF(jlong, nCreate)(JNIEnv*, jclass, jint sampleRate) {
    auto* h = new Handle();
    h->engine->init(static_cast<float>(sampleRate));
    return reinterpret_cast<jlong>(h);
}

JF(void, nDestroy)(JNIEnv*, jclass, jlong hh) {
    Handle* h = H(hh);
    if (h->out) h->out->stop();
    delete h;
}

JF(jboolean, nStart)(JNIEnv*, jclass, jlong hh, jboolean lowLatency, jint bursts) {
    Handle* h = H(hh);
    if (streamRunning(h)) return JNI_TRUE;
    h->out.reset(AudioOutput::create(lowLatency, bursts));
    if (!h->out) { h->lastError = "no audio output on this platform"; return JNI_FALSE; }
    return h->out->start(*h->engine) ? JNI_TRUE : JNI_FALSE;
}

JF(void, nStop)(JNIEnv*, jclass, jlong hh) {
    Handle* h = H(hh);
    if (h->out) h->out->stop();
}

JF(jint, nLoadSoundbankDir)(JNIEnv* env, jclass, jlong hh, jstring dir) {
    Handle* h = H(hh);
    OfflineScope s(h);
    return loadSoundbank(*h->engine, str(env, dir), nullptr, &h->lastError);
}

#ifdef __ANDROID__
JF(jint, nLoadSoundbankAssets)(JNIEnv* env, jclass, jlong hh, jobject assetManager, jstring dir) {
    Handle* h = H(hh);
    AAssetManager* am = AAssetManager_fromJava(env, assetManager);
    FileReader reader = [am](const std::string& path, std::vector<uint8_t>& out) {
        AAsset* a = AAssetManager_open(am, path.c_str(), AASSET_MODE_BUFFER);
        if (!a) return false;
        const size_t n = static_cast<size_t>(AAsset_getLength(a));
        out.resize(n);
        const bool ok = AAsset_read(a, out.data(), n) == static_cast<int>(n);
        AAsset_close(a);
        return ok;
    };
    OfflineScope s(h);
    return loadSoundbank(*h->engine, str(env, dir), nullptr, &h->lastError, reader);
}
#else
JF(jint, nLoadSoundbankAssets)(JNIEnv*, jclass, jlong hh, jobject, jstring) {
    H(hh)->lastError = "asset loading needs Android";
    return -1;
}
#endif

JF(jboolean, nLoadSampleFile)(JNIEnv* env, jclass, jlong hh, jint number, jstring path) {
    Handle* h = H(hh);
    auto s = loadWavFile(str(env, path), &h->lastError);
    if (!s) return JNI_FALSE;
    h->engine->samples().set(number, std::move(s), h->engine->status().epoch.load());
    h->engine->collectGarbage();
    return JNI_TRUE;
}

JF(jboolean, nRenderKick)(JNIEnv* env, jclass, jlong hh, jint number, jstring json, jint seed) {
    Handle* h = H(hh);
    Json j = Json::parse(str(env, json), &h->lastError);
    if (!j.isObject()) return JNI_FALSE;
    auto s = renderKick(kickFromJson(j), 44100.0f, static_cast<uint32_t>(seed));
    if (!s) return JNI_FALSE;
    h->engine->samples().set(number, std::move(s), h->engine->status().epoch.load());
    return JNI_TRUE;
}

JF(jboolean, nRenderSynth)(JNIEnv* env, jclass, jlong hh, jint number, jstring json, jint note, jfloat gate) {
    Handle* h = H(hh);
    Json j = Json::parse(str(env, json), &h->lastError);
    if (!j.isObject()) return JNI_FALSE;
    auto s = renderSynthNote(synthFromJson(j), note, gate);
    if (!s) return JNI_FALSE;
    h->engine->samples().set(number, std::move(s), h->engine->status().epoch.load());
    return JNI_TRUE;
}

JF(jboolean, nSaveSample)(JNIEnv* env, jclass, jlong hh, jint number, jstring path) {
    Handle* h = H(hh);
    const Sample* s = h->engine->samples().get(number);
    if (!s) { h->lastError = "empty sample slot"; return JNI_FALSE; }
    std::vector<float> inter(static_cast<size_t>(s->frames) * 2);
    for (int i = 0; i < s->frames; ++i) {
        inter[2 * i] = s->left[i];
        inter[2 * i + 1] = s->stereo() ? s->right[i] : s->left[i];
    }
    return writeWavFile(str(env, path), inter.data(), s->frames, 2, static_cast<int>(s->sampleRate), WavFormat::Pcm16, &h->lastError);
}

// [frames, channels, sampleRate, rootNote, loop]
JF(jintArray, nSampleInfo)(JNIEnv* env, jclass, jlong hh, jint number) {
    const Sample* s = H(hh)->engine->samples().get(number);
    jint v[5] = {0, 0, 0, 60, 0};
    if (s) { v[0] = s->frames; v[1] = s->stereo() ? 2 : 1; v[2] = static_cast<jint>(s->sampleRate); v[3] = s->rootNote; v[4] = s->loop; }
    jintArray a = env->NewIntArray(5);
    env->SetIntArrayRegion(a, 0, 5, v);
    return a;
}

// min/max pairs per bucket for the waveform view
JF(jfloatArray, nSampleWaveform)(JNIEnv* env, jclass, jlong hh, jint number, jint buckets) {
    const Sample* s = H(hh)->engine->samples().get(number);
    std::vector<float> v(static_cast<size_t>(buckets) * 2, 0.0f);
    if (s && s->frames > 0 && buckets > 0) {
        for (int b = 0; b < buckets; ++b) {
            const int a0 = static_cast<int>(static_cast<int64_t>(s->frames) * b / buckets);
            const int a1 = std::max(a0 + 1, static_cast<int>(static_cast<int64_t>(s->frames) * (b + 1) / buckets));
            float lo = 1.0f, hi = -1.0f;
            for (int i = a0; i < a1 && i < s->frames; ++i) {
                const float x = s->stereo() ? 0.5f * (s->left[i] + s->right[i]) : s->left[i];
                lo = std::min(lo, x);
                hi = std::max(hi, x);
            }
            v[2 * b] = lo;
            v[2 * b + 1] = hi;
        }
    }
    jfloatArray a = env->NewFloatArray(buckets * 2);
    env->SetFloatArrayRegion(a, 0, buckets * 2, v.data());
    return a;
}

JF(jboolean, nCommand)(JNIEnv*, jclass, jlong hh, jint type, jint a, jint b, jint c, jint d, jint i1, jfloat f1, jfloat f2) {
    Handle* h = H(hh);
    Command cmd{static_cast<CmdType>(type)};
    cmd.a = static_cast<int16_t>(a);
    cmd.b = static_cast<int16_t>(b);
    cmd.c = static_cast<int16_t>(c);
    cmd.d = static_cast<int16_t>(d);
    cmd.i1 = i1;
    cmd.f1 = f1;
    cmd.f2 = f2;
    const bool ok = h->engine->send(cmd);
    flush(h);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JF(jboolean, nSetStep)(JNIEnv* env, jclass, jlong hh, jint part, jint step, jboolean on, jintArray notes, jint vel, jint gate) {
    Handle* h = H(hh);
    Command c{C_SET_STEP};
    c.a = static_cast<int16_t>(part);
    c.b = static_cast<int16_t>(step);
    c.c = on ? 1 : 0;
    c.d = static_cast<int16_t>(vel);
    c.i1 = gate;
    const jsize n = notes ? env->GetArrayLength(notes) : 0;
    if (n == 0) {
        c.noteCount = 1;
        c.notes[0] = kDefaultNote;
    } else {
        jint tmp[kMaxNotesPerStep];
        const jsize m = std::min<jsize>(n, kMaxNotesPerStep);
        env->GetIntArrayRegion(notes, 0, m, tmp);
        c.noteCount = static_cast<uint8_t>(m);
        for (int i = 0; i < m; ++i) c.notes[i] = static_cast<uint8_t>(std::clamp<jint>(tmp[i], 0, 127));
    }
    const bool ok = h->engine->send(c);
    flush(h);
    return ok ? JNI_TRUE : JNI_FALSE;
}

// Replace a whole pattern slot (JSON in the shared electribesim-pattern format).
JF(jboolean, nLoadPattern)(JNIEnv* env, jclass, jlong hh, jint slot, jstring json) {
    Handle* h = H(hh);
    if (slot < 0 || slot >= kNumPatterns) return JNI_FALSE;
    Json j = Json::parse(str(env, json), &h->lastError);
    if (!streamRunning(h)) {
        h->engine->drainCommands();
        return patternFromJson(j, h->engine->patternUnsafe(slot), &h->lastError) ? JNI_TRUE : JNI_FALSE;
    }
    // running: fill the staging buffer, the audio thread commits it between blocks
    for (int i = 0; i < 200 && h->engine->stagingBusy(); ++i) std::this_thread::sleep_for(std::chrono::milliseconds(1));
    if (h->engine->stagingBusy()) { h->lastError = "staging busy"; return JNI_FALSE; }
    if (!patternFromJson(j, h->engine->staging(), &h->lastError)) return JNI_FALSE;
    h->engine->markStagingBusy();
    Command c{C_COMMIT_STAGED};
    c.a = static_cast<int16_t>(slot);
    return h->engine->send(c) ? JNI_TRUE : JNI_FALSE;
}

// Song: patterns go to slots firstSlot.., sections to the staged song.
JF(jboolean, nLoadSong)(JNIEnv* env, jclass, jlong hh, jstring json, jint firstSlot) {
    Handle* h = H(hh);
    Json j = Json::parse(str(env, json), &h->lastError);
    OfflineScope s(h);
    std::vector<Pattern> tmp(kNumPatterns - firstSlot);
    Song song;
    if (!songFromJson(j, song, tmp.data(), 0, static_cast<int>(tmp.size()), &h->lastError)) return JNI_FALSE;
    const int n = static_cast<int>(j["patterns"].size());
    for (int i = 0; i < n; ++i) std::memcpy(static_cast<void*>(&h->engine->patternUnsafe(firstSlot + i)), &tmp[i], sizeof(Pattern));
    for (int i = 0; i < song.sectionCount; ++i) song.sections[i].pattern = static_cast<int16_t>(song.sections[i].pattern + firstSlot);
    h->engine->stagedSong() = song;
    return JNI_TRUE;
}

// [step, pattern, playing, songSection, activeVoices, loops]
JF(void, nStatus)(JNIEnv* env, jclass, jlong hh, jintArray out, jfloatArray outF) {
    const EngineStatus& s = H(hh)->engine->status();
    jint v[6] = {s.step.load(), s.pattern.load(), s.playing.load() ? 1 : 0, s.songSection.load(), s.activeVoices.load(),
                 static_cast<jint>(s.loops.load())};
    env->SetIntArrayRegion(out, 0, 6, v);
    // [stepFraction, masterPeakL, masterPeakR, peak part 1..16]
    jfloat f[3 + kNumParts];
    f[0] = s.stepFraction.load();
    f[1] = s.masterPeakL.load();
    f[2] = s.masterPeakR.load();
    for (int p = 0; p < kNumParts; ++p) f[3 + p] = s.partPeak[p].load();
    env->SetFloatArrayRegion(outF, 0, 3 + kNumParts, f);
}

JF(void, nPartTriggers)(JNIEnv* env, jclass, jlong hh, jintArray out) {
    const EngineStatus& s = H(hh)->engine->status();
    jint v[kNumParts];
    for (int p = 0; p < kNumParts; ++p) v[p] = static_cast<jint>(s.partTrig[p].load());
    env->SetIntArrayRegion(out, 0, kNumParts, v);
}

// [sampleRate, framesPerBurst, xruns, latency*10]
JF(jintArray, nOutputInfo)(JNIEnv* env, jclass, jlong hh) {
    Handle* h = H(hh);
    jint v[4] = {0, 0, 0, 0};
    if (h->out) { v[0] = h->out->sampleRate(); v[1] = h->out->framesPerBurst(); v[2] = h->out->xruns(); v[3] = static_cast<jint>(h->out->latencyMs() * 10); }
    jintArray a = env->NewIntArray(4);
    env->SetIntArrayRegion(a, 0, 4, v);
    return a;
}

// Offline rendering into an interleaved stereo buffer (host tests, previews).
JF(jfloatArray, nRenderOffline)(JNIEnv* env, jclass, jlong hh, jint frames) {
    Handle* h = H(hh);
    if (streamRunning(h)) return nullptr;
    std::vector<float> buf(static_cast<size_t>(frames) * 2);
    for (int pos = 0; pos < frames; pos += 256) h->engine->render(buf.data() + 2 * pos, std::min(256, frames - pos));
    jfloatArray a = env->NewFloatArray(frames * 2);
    env->SetFloatArrayRegion(a, 0, frames * 2, buf.data());
    return a;
}

// Export: mode 0 = pattern (slot, loops), 1 = song; soloPart >= 0 renders a stem.
JF(jboolean, nExportWav)(JNIEnv* env, jclass, jlong hh, jint mode, jint slot, jint loops, jint soloPart, jstring path, jint fmt) {
    Handle* h = H(hh);
    OfflineScope s(h);
    RenderOptions opt;
    opt.loops = std::max(1, static_cast<int>(loops));
    opt.soloPart = soloPart;
    const int prevPattern = h->engine->status().pattern.load();
    std::vector<float> pcm = mode == 1 ? renderSong(*h->engine, opt) : renderPattern(*h->engine, slot, opt);
    Command back{C_SELECT_PATTERN};
    back.a = static_cast<int16_t>(prevPattern);
    back.b = 1;
    h->engine->send(back);
    h->engine->drainCommands();
    if (pcm.empty()) { h->lastError = "nothing rendered"; return JNI_FALSE; }
    return writePcm(str(env, path), pcm, static_cast<int>(h->engine->sampleRate()), fmt, &h->lastError) ? JNI_TRUE : JNI_FALSE;
}

JF(jboolean, nExportMidi)(JNIEnv* env, jclass, jlong hh, jint slot, jint loops, jstring path) {
    Handle* h = H(hh);
    OfflineScope s(h);
    auto bytes = patternToMidi(h->engine->patternUnsafe(slot), std::max(1, static_cast<int>(loops)));
    FILE* f = std::fopen(str(env, path).c_str(), "wb");
    if (!f) { h->lastError = "cannot open file"; return JNI_FALSE; }
    const bool ok = std::fwrite(bytes.data(), 1, bytes.size(), f) == bytes.size();
    std::fclose(f);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JF(jstring, nLastError)(JNIEnv* env, jclass, jlong hh) { return env->NewStringUTF(H(hh)->lastError.c_str()); }

JF(void, nCollectGarbage)(JNIEnv*, jclass, jlong hh) { H(hh)->engine->collectGarbage(); }
