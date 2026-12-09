# Notes for coding agents

Project: ElectribeSim – unofficial electribe sampler simulator. Read `README.md` and `docs/ARCHITECTURE.md` first.

## Hard rules
- No KORG firmware code, KORG samples, KORG logo, copied melodies, song excerpts or cloned voices.
- Keep the app marked as an unofficial simulator.
- Never mark a feature as done/tested unless it is implemented and a test ran. Never claim device tests without a device.
- No placeholder buttons, empty WAVs or invented paths. No paid services.
- Mark behaviour that is not verified against the manual as unverified in `docs/FIRMWARE_REFERENCE.md`.

## Consistency contracts (tests enforce them)
- `firmware-simulator/.../Params.kt` ⇔ `audio-engine/include/e2/Params.h` (order, ranges) – `ContentTest.paramsMatchCppHeader`.
- `NativeEngine.COMMAND_NAMES` ⇔ `e2::CmdType` – `NativeEngineTest.commandCodesMatchCpp`. Append new commands at the end on both sides.
- `Tables.kt` names ⇔ `Effects.cpp` / `Tables.cpp`.
- Pattern JSON format shared by `tools/generate_content.py`, `PatternIO.cpp`, `Model.kt`.
- Lesson control keys must exist in `ControlId`.

## Commands
- `./gradlew test` – all JVM tests (builds the host JNI library with CMake).
- `cmake -S audio-engine -B build-host -DCMAKE_BUILD_TYPE=Release && cmake --build build-host -j && build-host/e2tests`
- `python3 tools/validate_samples.py --dir app/src/main/assets/soundbank`
- Content changes: edit the generators, rerun them, commit generated files.

## Real-time rules (audio thread)
No allocation, locks, logging or file I/O in `Engine::render()`; communicate through the command queue and `EngineStatus` atomics.

## UI
Shared UI code (`ui/src/main/kotlin`) must only use `androidx.compose.*` APIs available in both Jetpack Compose and
Compose Desktop 1.5; Android-only code belongs in `app/`.
