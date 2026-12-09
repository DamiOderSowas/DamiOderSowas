// ElectribeSim audio engine - global constants.
// Values marked [HW] follow the documented limits of the electribe sampler
// (see docs/HARDWARE_REFERENCE.md); values marked [EXT] are extensions.
#pragma once

#include <cstdint>

namespace e2 {

constexpr int kNumParts = 16;            // [HW] 16 parts per pattern
constexpr int kStepsPerBar = 16;         // [HW]
constexpr int kMaxBars = 4;              // [HW] pattern length 1..4 bars
constexpr int kMaxSteps = kStepsPerBar * kMaxBars;  // 64
constexpr int kMaxNotesPerStep = 4;      // [HW] up to 4 notes per step (chord)
constexpr int kNumPatterns = 250;        // [HW] 250 pattern memory slots
constexpr int kMaxMotionLanes = 24;      // [HW] 24 motion sequences per pattern
constexpr int kHwPolyphony = 24;         // [HW] 24 voices (training mode)
constexpr int kExtPolyphony = 48;        // [EXT] performance mode
constexpr int kVoicePool = kExtPolyphony + 8;  // spare slots for click-free stealing
constexpr int kGateTie = 97;             // gate 0..96 (1/96 step), 97 = TIE
constexpr int kTicksPerStep = 96;
constexpr int kMaxBlock = 4096;          // largest render block
constexpr int kMaxSongSections = 64;
constexpr int kDefaultNote = 60;         // note played by a pad in trigger mode
constexpr float kMinTempo = 20.0f;       // [HW]
constexpr float kMaxTempo = 300.0f;      // [HW]

}  // namespace e2
