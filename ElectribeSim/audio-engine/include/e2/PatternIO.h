// JSON (de)serialisation of patterns and songs - shared format with the Kotlin app
// and the Python content generator (see docs/ARCHITECTURE.md "File formats").
#pragma once

#include <string>

#include "Json.h"
#include "Pattern.h"

namespace e2 {

bool patternFromJson(const Json& j, Pattern& out, std::string* error = nullptr);
Json patternToJson(const Pattern& p);
// Song file: {"name", "patterns":[pattern...], "sections":[{"pattern":idx,"repeats":n,"mute":[parts],"name","tempo"}]}
// Patterns are loaded into slots firstSlot.. ; sections reference them relative to that slot.
bool songFromJson(const Json& j, Song& song, Pattern* slots, int firstSlot, int maxSlots, std::string* error = nullptr);

}  // namespace e2
