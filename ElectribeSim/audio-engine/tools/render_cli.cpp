// e2render - offline renderer for patterns and songs (host tool, same engine as the app).
//   e2render --bank DIR --pattern FILE.json --out OUT.wav [--loops N] [--stems DIR] [--midi OUT.mid]
//   e2render --bank DIR --song FILE.json --out OUT.wav
#include <cstdio>
#include <cstring>
#include <string>

#include "e2/Offline.h"
#include "e2/PatternIO.h"
#include "e2/Wav.h"

using namespace e2;

int main(int argc, char** argv) {
    std::string bank, pattern, song, out, stems, midi;
    int loops = 2;
    for (int i = 1; i + 1 < argc; i += 2) {
        const std::string k = argv[i], v = argv[i + 1];
        if (k == "--bank") bank = v;
        else if (k == "--pattern") pattern = v;
        else if (k == "--song") song = v;
        else if (k == "--out") out = v;
        else if (k == "--loops") loops = std::atoi(v.c_str());
        else if (k == "--stems") stems = v;
        else if (k == "--midi") midi = v;
    }
    if (bank.empty() || out.empty() || (pattern.empty() && song.empty())) {
        std::fprintf(stderr, "usage: e2render --bank DIR (--pattern F|--song F) --out OUT.wav [--loops N] [--stems DIR] [--midi F]\n");
        return 2;
    }
    Engine e;
    e.init(44100.0f, 256);
    std::string err;
    const int n = loadSoundbank(e, bank, nullptr, &err);
    std::printf("loaded %d samples\n", n);
    std::string txt;
    if (!readTextFile(pattern.empty() ? song : pattern, txt)) { std::fprintf(stderr, "cannot read input\n"); return 1; }
    const Json j = Json::parse(txt, &err);
    std::vector<float> audio;
    RenderOptions o;
    o.loops = loops;
    if (!pattern.empty()) {
        if (!patternFromJson(j, e.patternUnsafe(0), &err)) { std::fprintf(stderr, "%s\n", err.c_str()); return 1; }
        audio = renderPattern(e, 0, o);
        if (!stems.empty()) {
            for (int p = 0; p < kNumParts; ++p) {
                bool used = false;
                for (const Step& s : e.patternUnsafe(0).parts[p].steps) used = used || s.on;
                if (!used) continue;
                o.soloPart = p;
                auto st = renderPattern(e, 0, o);
                const std::string f = stems + "/part" + std::to_string(p + 1) + ".wav";
                writeWavFile(f, st.data(), st.size() / 2, 2, 44100, WavFormat::Pcm24);
                std::printf("stem %s\n", f.c_str());
            }
        }
        if (!midi.empty()) {
            auto m = patternToMidi(e.patternUnsafe(0), loops);
            FILE* f = std::fopen(midi.c_str(), "wb");
            if (f) { std::fwrite(m.data(), 1, m.size(), f); std::fclose(f); }
        }
    } else {
        if (!songFromJson(j, e.stagedSong(), &e.patternUnsafe(0), 0, 200, &err)) { std::fprintf(stderr, "%s\n", err.c_str()); return 1; }
        audio = renderSong(e, o);
    }
    if (!writeWavFile(out, audio.data(), audio.size() / 2, 2, 44100, WavFormat::Pcm16, &err)) { std::fprintf(stderr, "%s\n", err.c_str()); return 1; }
    float pk = 0;
    for (float v : audio) pk = std::max(pk, std::fabs(v));
    std::printf("wrote %s: %.2f s, peak %.3f\n", out.c_str(), audio.size() / 2 / 44100.0, pk);
    return 0;
}
