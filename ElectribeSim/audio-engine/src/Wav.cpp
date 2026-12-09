#include "e2/Wav.h"

#include <cmath>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iterator>

namespace e2 {

namespace {
uint32_t rd32(const uint8_t* p) { return p[0] | (p[1] << 8) | (p[2] << 16) | (static_cast<uint32_t>(p[3]) << 24); }
uint16_t rd16(const uint8_t* p) { return static_cast<uint16_t>(p[0] | (p[1] << 8)); }
void wr32(std::vector<uint8_t>& v, uint32_t x) { for (int i = 0; i < 4; ++i) v.push_back(static_cast<uint8_t>(x >> (8 * i))); }
void wr16(std::vector<uint8_t>& v, uint16_t x) { v.push_back(static_cast<uint8_t>(x)); v.push_back(static_cast<uint8_t>(x >> 8)); }
}  // namespace

std::unique_ptr<Sample> decodeWav(const uint8_t* d, size_t n, std::string* error) {
    auto fail = [&](const char* m) { if (error) *error = m; return std::unique_ptr<Sample>(); };
    if (n < 12 || std::memcmp(d, "RIFF", 4) != 0 || std::memcmp(d + 8, "WAVE", 4) != 0) return fail("not a RIFF/WAVE file");
    size_t p = 12;
    int fmtTag = 0, channels = 0, bits = 0;
    uint32_t rate = 0;
    const uint8_t* pcm = nullptr;
    size_t pcmBytes = 0;
    int smplLoopStart = -1, smplLoopEnd = -1;
    while (p + 8 <= n) {
        const uint32_t sz = rd32(d + p + 4);
        const uint8_t* body = d + p + 8;
        const size_t avail = n - (p + 8);
        const size_t len = sz > avail ? avail : sz;
        if (std::memcmp(d + p, "fmt ", 4) == 0 && len >= 16) {
            fmtTag = rd16(body);
            channels = rd16(body + 2);
            rate = rd32(body + 4);
            bits = rd16(body + 14);
            if (fmtTag == 0xFFFE && len >= 26) fmtTag = rd16(body + 24);  // WAVE_FORMAT_EXTENSIBLE sub format
        } else if (std::memcmp(d + p, "data", 4) == 0) {
            pcm = body;
            pcmBytes = len;
        } else if (std::memcmp(d + p, "smpl", 4) == 0 && len >= 36 + 24 && rd32(body + 28) > 0) {
            smplLoopStart = static_cast<int>(rd32(body + 36 + 8));
            smplLoopEnd = static_cast<int>(rd32(body + 36 + 12));
        }
        p += 8 + sz + (sz & 1);
    }
    if (!pcm) return fail("no data chunk");
    if (channels < 1 || channels > 8) return fail("unsupported channel count");
    if (!((fmtTag == 1 && (bits == 8 || bits == 16 || bits == 24 || bits == 32)) || (fmtTag == 3 && bits == 32)))
        return fail("unsupported sample format");
    const int bps = bits / 8;
    const size_t frames = pcmBytes / static_cast<size_t>(bps * channels);
    if (frames == 0) return fail("empty audio");
    auto s = std::make_unique<Sample>();
    s->frames = static_cast<int>(frames);
    s->sampleRate = static_cast<float>(rate);
    s->left.resize(frames);
    if (channels >= 2) s->right.resize(frames);
    for (size_t f = 0; f < frames; ++f) {
        for (int c = 0; c < (channels >= 2 ? 2 : 1); ++c) {
            const uint8_t* q = pcm + (f * channels + c) * bps;
            float v;
            if (fmtTag == 3) { std::memcpy(&v, q, 4); }
            else if (bits == 8) v = (static_cast<int>(q[0]) - 128) / 128.0f;
            else if (bits == 16) v = static_cast<int16_t>(rd16(q)) / 32768.0f;
            else if (bits == 24) { int32_t x = (q[0] << 8) | (q[1] << 16) | (q[2] << 24); v = static_cast<float>(x >> 8) / 8388608.0f; }
            else v = static_cast<float>(static_cast<int32_t>(rd32(q))) / 2147483648.0f;
            if (!std::isfinite(v)) v = 0.0f;
            (c == 0 ? s->left : s->right)[f] = v;
        }
    }
    if (smplLoopEnd > smplLoopStart && smplLoopStart >= 0 && smplLoopEnd <= s->frames) {
        s->loop = true;
        s->loopStart = smplLoopStart;
        s->loopEnd = smplLoopEnd;
    }
    return s;
}

std::unique_ptr<Sample> loadWavFile(const std::string& path, std::string* error) {
    std::ifstream in(path, std::ios::binary);
    if (!in) { if (error) *error = "cannot open " + path; return nullptr; }
    std::vector<uint8_t> buf((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
    return decodeWav(buf.data(), buf.size(), error);
}

std::vector<uint8_t> encodeWav(const float* x, size_t frames, int channels, int rate, WavFormat fmt) {
    const int bits = fmt == WavFormat::Pcm16 ? 16 : (fmt == WavFormat::Pcm24 ? 24 : 32);
    const int bps = bits / 8;
    const uint32_t dataBytes = static_cast<uint32_t>(frames * channels * bps);
    std::vector<uint8_t> v;
    v.reserve(44 + dataBytes);
    v.insert(v.end(), {'R', 'I', 'F', 'F'});
    wr32(v, 36 + dataBytes);
    v.insert(v.end(), {'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
    wr32(v, 16);
    wr16(v, fmt == WavFormat::Float32 ? 3 : 1);
    wr16(v, static_cast<uint16_t>(channels));
    wr32(v, static_cast<uint32_t>(rate));
    wr32(v, static_cast<uint32_t>(rate * channels * bps));
    wr16(v, static_cast<uint16_t>(channels * bps));
    wr16(v, static_cast<uint16_t>(bits));
    v.insert(v.end(), {'d', 'a', 't', 'a'});
    wr32(v, dataBytes);
    uint32_t dither = 0x1234567u;
    for (size_t i = 0; i < frames * static_cast<size_t>(channels); ++i) {
        float s = x[i];
        if (!std::isfinite(s)) s = 0.0f;
        if (fmt == WavFormat::Float32) {
            uint8_t b[4];
            std::memcpy(b, &s, 4);
            v.insert(v.end(), b, b + 4);
            continue;
        }
        s = s > 1.0f ? 1.0f : (s < -1.0f ? -1.0f : s);
        if (fmt == WavFormat::Pcm16) {
            // TPDF dither for 16 bit
            dither = dither * 1664525u + 1013904223u;
            const float r1 = static_cast<float>(dither >> 8) / 16777216.0f;
            dither = dither * 1664525u + 1013904223u;
            const float r2 = static_cast<float>(dither >> 8) / 16777216.0f;
            long q = std::lround(s * 32767.0f + (r1 - r2));
            q = q > 32767 ? 32767 : (q < -32768 ? -32768 : q);
            wr16(v, static_cast<uint16_t>(static_cast<int16_t>(q)));
        } else {
            long q = std::lround(s * 8388607.0f);
            q = q > 8388607 ? 8388607 : (q < -8388608 ? -8388608 : q);
            v.push_back(static_cast<uint8_t>(q));
            v.push_back(static_cast<uint8_t>(q >> 8));
            v.push_back(static_cast<uint8_t>(q >> 16));
        }
    }
    return v;
}

bool writeWavFile(const std::string& path, const float* x, size_t frames, int channels, int rate, WavFormat fmt,
                  std::string* error) {
    const auto v = encodeWav(x, frames, channels, rate, fmt);
    FILE* f = std::fopen(path.c_str(), "wb");
    if (!f) { if (error) *error = "cannot write " + path; return false; }
    const bool ok = std::fwrite(v.data(), 1, v.size(), f) == v.size();
    std::fclose(f);
    if (!ok && error) *error = "short write";
    return ok;
}

}  // namespace e2
