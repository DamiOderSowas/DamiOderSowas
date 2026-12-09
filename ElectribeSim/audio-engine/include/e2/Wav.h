// WAV (RIFF) reading and writing: PCM 8/16/24/32 bit and IEEE float 32, mono/stereo.
#pragma once

#include <cstdint>
#include <memory>
#include <string>
#include <vector>

#include "Sample.h"

namespace e2 {

std::unique_ptr<Sample> decodeWav(const uint8_t* data, size_t size, std::string* error = nullptr);
std::unique_ptr<Sample> loadWavFile(const std::string& path, std::string* error = nullptr);

enum class WavFormat { Pcm16, Pcm24, Float32 };
// interleaved input, channels 1 or 2
bool writeWavFile(const std::string& path, const float* interleaved, size_t frames, int channels, int sampleRate,
                  WavFormat fmt, std::string* error = nullptr);
std::vector<uint8_t> encodeWav(const float* interleaved, size_t frames, int channels, int sampleRate, WavFormat fmt);

}  // namespace e2
