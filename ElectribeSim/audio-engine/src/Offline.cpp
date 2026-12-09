#include "e2/Offline.h"

#include <algorithm>
#include <cmath>
#include <fstream>
#include <iterator>

#include "e2/Wav.h"

namespace e2 {

bool readTextFile(const std::string& path, std::string& out) {
    std::ifstream in(path, std::ios::binary);
    if (!in) return false;
    out.assign((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
    return true;
}

int loadSoundbank(Engine& e, const std::string& dir, std::vector<BankEntryInfo>* entries, std::string* error,
                  FileReader reader) {
    if (!reader) {
        reader = [](const std::string& p, std::vector<uint8_t>& out) {
            std::ifstream in(p, std::ios::binary);
            if (!in) return false;
            out.assign((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
            return true;
        };
    }
    std::vector<uint8_t> raw;
    if (!reader(dir + "/index.json", raw)) { if (error) *error = "missing index.json in " + dir; return 0; }
    std::string err;
    const Json idx = Json::parse(std::string(raw.begin(), raw.end()), &err);
    if (!idx.isObject()) { if (error) *error = "index.json: " + err; return 0; }
    const Json& samples = idx["samples"];
    int loaded = 0;
    for (size_t i = 0; i < samples.size(); ++i) {
        const Json& s = samples[i];
        const int number = s["number"].integer(0);
        if (!reader(dir + "/" + s["file"].str(), raw)) { if (error) *error = "missing " + s["file"].str(); continue; }
        auto smp = decodeWav(raw.data(), raw.size(), &err);
        if (!smp) { if (error) *error = s["file"].str() + ": " + err; continue; }
        smp->name = s["name"].str();
        smp->rootNote = s["root_note"].integer(60);
        if (s["loop"].boolean(false)) {
            smp->loop = true;
            smp->loopStart = s["loop_start"].integer(0);
            smp->loopEnd = s["loop_end"].integer(smp->frames);
        }
        e.samples().set(number, std::move(smp), e.status().epoch.load());
        if (entries) {
            BankEntryInfo b;
            b.number = number;
            b.id = s["id"].str();
            b.name = s["name"].str();
            b.category = s["category"].str();
            b.subcategory = s["subcategory"].str();
            b.file = s["file"].str();
            b.rootNote = s["root_note"].integer(60);
            entries->push_back(b);
        }
        ++loaded;
    }
    return loaded;
}

namespace {
void renderSeconds(Engine& e, std::vector<float>& out, double seconds) {
    const int block = 256;
    const size_t frames = static_cast<size_t>(seconds * e.sampleRate());
    const size_t start = out.size();
    out.resize(start + frames * 2);
    size_t done = 0;
    while (done < frames) {
        const int n = static_cast<int>(std::min<size_t>(block, frames - done));
        e.render(out.data() + start + done * 2, n);
        done += static_cast<size_t>(n);
    }
}
}  // namespace

std::vector<float> renderPattern(Engine& e, int slot, const RenderOptions& opt) {
    std::vector<float> out;
    Command sel{C_SELECT_PATTERN};
    sel.a = static_cast<int16_t>(slot);
    sel.b = 1;
    e.send(Command{C_STOP});
    e.send(sel);
    Command solo{C_SET_SOLO};
    solo.a = static_cast<int16_t>(opt.soloPart);
    e.send(solo);
    e.send(Command{C_PLAY});
    // render block by block until the requested number of loops completed
    const uint32_t startLoops = e.status().loops.load();
    const int block = 256;
    std::vector<float> buf(block * 2);
    const size_t maxFrames = static_cast<size_t>(e.sampleRate() * 600.0f);
    while (e.status().loops.load() - startLoops < static_cast<uint32_t>(opt.loops) && out.size() / 2 < maxFrames) {
        e.render(buf.data(), block);
        out.insert(out.end(), buf.begin(), buf.end());
    }
    e.send(Command{C_STOP});
    renderSeconds(e, out, opt.tailSeconds);
    Command unsolo{C_SET_SOLO};
    unsolo.a = -1;
    e.send(unsolo);
    e.drainCommands();
    return out;
}

std::vector<float> renderSong(Engine& e, const RenderOptions& opt, float maxSeconds) {
    std::vector<float> out;
    e.send(Command{C_STOP});
    Command solo{C_SET_SOLO};
    solo.a = static_cast<int16_t>(opt.soloPart);
    e.send(solo);
    e.send(Command{C_PLAY_SONG});
    const int block = 256;
    std::vector<float> buf(block * 2);
    e.render(buf.data(), block);
    out.insert(out.end(), buf.begin(), buf.end());
    const size_t maxFrames = static_cast<size_t>(e.sampleRate() * maxSeconds);
    while (e.status().playing.load() && out.size() / 2 < maxFrames) {
        e.render(buf.data(), block);
        out.insert(out.end(), buf.begin(), buf.end());
    }
    renderSeconds(e, out, opt.tailSeconds);
    Command unsolo{C_SET_SOLO};
    unsolo.a = -1;
    e.send(unsolo);
    e.drainCommands();
    return out;
}

namespace {
void varLen(std::vector<uint8_t>& v, uint32_t x) {
    uint8_t buf[5];
    int n = 0;
    buf[n++] = x & 0x7F;
    while ((x >>= 7) != 0) buf[n++] = static_cast<uint8_t>(0x80 | (x & 0x7F));
    while (n--) v.push_back(buf[n]);
}
void be32(std::vector<uint8_t>& v, uint32_t x) { for (int i = 3; i >= 0; --i) v.push_back(static_cast<uint8_t>(x >> (8 * i))); }
void be16(std::vector<uint8_t>& v, uint16_t x) { v.push_back(static_cast<uint8_t>(x >> 8)); v.push_back(static_cast<uint8_t>(x)); }
}  // namespace

std::vector<uint8_t> patternToMidi(const Pattern& p, int loops) {
    constexpr int ppq = 96;
    const int ticksPerStep = p.p.beat == BEAT_32 ? ppq / 8 : (p.p.beat == BEAT_8TRI ? ppq / 3 : (p.p.beat == BEAT_16TRI ? ppq / 6 : ppq / 4));
    std::vector<std::vector<uint8_t>> tracks;
    // tempo track
    {
        std::vector<uint8_t> t;
        varLen(t, 0);
        t.insert(t.end(), {0xFF, 0x51, 0x03});
        const uint32_t us = static_cast<uint32_t>(60000000.0 / p.p.tempo);
        t.push_back(static_cast<uint8_t>(us >> 16)); t.push_back(static_cast<uint8_t>(us >> 8)); t.push_back(static_cast<uint8_t>(us));
        varLen(t, 0);
        t.insert(t.end(), {0xFF, 0x58, 0x04, 0x04, 0x02, 0x18, 0x08});
        varLen(t, 0);
        t.insert(t.end(), {0xFF, 0x2F, 0x00});
        tracks.push_back(t);
    }
    const int total = p.totalSteps();
    for (int part = 0; part < kNumParts; ++part) {
        struct Ev { uint32_t tick; uint8_t status, note, vel; };
        std::vector<Ev> ev;
        for (int loop = 0; loop < loops; ++loop)
            for (int s = 0; s < total; ++s) {
                const Step& st = p.parts[part].steps[s];
                if (!st.on) continue;
                int swing = 0;
                if (p.p.swing > 0 && (s & 1)) swing = p.p.swing * ticksPerStep / 100;
                const uint32_t on = static_cast<uint32_t>((loop * total + s) * ticksPerStep + swing);
                const uint32_t len = st.gate >= kGateTie ? static_cast<uint32_t>(ticksPerStep)
                                                        : std::max<uint32_t>(1, static_cast<uint32_t>(st.gate * ticksPerStep / 96));
                const int nc = st.noteCount == 0 ? 1 : st.noteCount;
                for (int k = 0; k < nc; ++k) {
                    const uint8_t note = st.noteCount == 0 ? static_cast<uint8_t>(kDefaultNote) : st.notes[k];
                    ev.push_back({on, static_cast<uint8_t>(0x90 | (part & 15)), note, st.velocity});
                    ev.push_back({on + len, static_cast<uint8_t>(0x80 | (part & 15)), note, 0});
                }
            }
        if (ev.empty()) continue;
        std::stable_sort(ev.begin(), ev.end(), [](const Ev& a, const Ev& b) {
            return a.tick < b.tick || (a.tick == b.tick && (a.status & 0xF0) < (b.status & 0xF0));
        });
        std::vector<uint8_t> t;
        // track name
        const std::string name = "Part " + std::to_string(part + 1);
        varLen(t, 0);
        t.insert(t.end(), {0xFF, 0x03});
        varLen(t, static_cast<uint32_t>(name.size()));
        t.insert(t.end(), name.begin(), name.end());
        uint32_t last = 0;
        for (const Ev& e : ev) {
            varLen(t, e.tick - last);
            last = e.tick;
            t.push_back(e.status);
            t.push_back(e.note);
            t.push_back(e.vel);
        }
        varLen(t, 0);
        t.insert(t.end(), {0xFF, 0x2F, 0x00});
        tracks.push_back(t);
    }
    std::vector<uint8_t> out;
    out.insert(out.end(), {'M', 'T', 'h', 'd'});
    be32(out, 6);
    be16(out, 1);
    be16(out, static_cast<uint16_t>(tracks.size()));
    be16(out, ppq);
    for (const auto& t : tracks) {
        out.insert(out.end(), {'M', 'T', 'r', 'k'});
        be32(out, static_cast<uint32_t>(t.size()));
        out.insert(out.end(), t.begin(), t.end());
    }
    return out;
}

}  // namespace e2
