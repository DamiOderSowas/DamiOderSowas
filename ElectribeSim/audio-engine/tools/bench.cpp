// e2bench - measures render cost (real-time factor) of a heavy configuration:
// 16 parts with insert effects, master effect engaged, 24 voices.
#include <chrono>
#include <cstdio>
#include <vector>

#include "e2/Offline.h"

using namespace e2;

int main(int argc, char** argv) {
    const std::string bank = argc > 1 ? argv[1] : "../app/src/main/assets/soundbank";
    Engine e;
    e.init(48000.0f, 256);
    std::string err;
    loadSoundbank(e, bank, nullptr, &err);
    Pattern& p = e.patternUnsafe(0);
    p.p.tempo = 180.0f;
    for (int part = 0; part < kNumParts; ++part) {
        p.parts[part].params.v[P_SAMPLE] = 1 + part * 30;
        p.parts[part].params.v[P_IFX_ON] = 1;
        p.parts[part].params.v[P_IFX_TYPE] = 1 + (part * 5) % 38;
        p.parts[part].params.v[P_CUTOFF] = 90;
        p.parts[part].params.v[P_RESONANCE] = 40;
        p.parts[part].params.v[P_MOD_TYPE] = 1 + part * 4;
        p.parts[part].params.v[P_MOD_DEPTH] = 60;
        p.parts[part].params.v[P_MFX_SEND] = 1;
        for (int s = part % 2; s < 64; s += 2) p.parts[part].steps[s].on = 1;
    }
    p.p.length = 4;
    Command t{C_MFX_TOUCH};
    t.f1 = 0.5f; t.f2 = 0.5f; t.b = 1;
    e.send(t);
    e.play();
    std::vector<float> buf(512);
    const int blocks = 48000 * 20 / 256;  // 20 s of audio
    const auto t0 = std::chrono::steady_clock::now();
    int maxVoices = 0;
    for (int i = 0; i < blocks; ++i) { e.render(buf.data(), 256); maxVoices = std::max(maxVoices, e.status().activeVoices.load()); }
    const double s = std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count();
    std::printf("rendered 20.0 s in %.3f s -> real-time factor %.1fx, CPU per 256-frame block %.1f us (budget 5333 us), max voices %d\n",
                s, 20.0 / s, s / blocks * 1e6, maxVoices);
    return 0;
}
