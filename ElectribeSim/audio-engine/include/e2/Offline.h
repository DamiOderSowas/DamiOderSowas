// Soundbank loading, offline rendering (export) and MIDI file export.
#pragma once

#include <functional>
#include <string>
#include <vector>

#include "Engine.h"
#include "Json.h"

namespace e2 {

struct BankEntryInfo {
    int number = 0;
    std::string id, name, category, subcategory, file;
    int rootNote = 60;
};

// Loads <dir>/index.json and every WAV it lists into the engine's sample bank.
// readFile lets Android supply asset bytes; default reads from the filesystem.
using FileReader = std::function<bool(const std::string& path, std::vector<uint8_t>& out)>;
int loadSoundbank(Engine& e, const std::string& dir, std::vector<BankEntryInfo>* entries = nullptr,
                  std::string* error = nullptr, FileReader reader = nullptr);

bool readTextFile(const std::string& path, std::string& out);

struct RenderOptions {
    int loops = 1;              // pattern repeats
    float tailSeconds = 1.5f;   // ring out after the last loop
    int soloPart = -1;          // stem export: render only this part
};

// Renders the pattern in slot `slot` (engine must be initialised, not running in real time).
std::vector<float> renderPattern(Engine& e, int slot, const RenderOptions& opt);
// Renders the staged song (Engine::stagedSong) from the first section to the end.
std::vector<float> renderSong(Engine& e, const RenderOptions& opt, float maxSeconds = 900.0f);

// Standard MIDI File (format 1) of a pattern: one track per used part, channel = part.
std::vector<uint8_t> patternToMidi(const Pattern& p, int loops = 1);

}  // namespace e2
