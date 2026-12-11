# Architecture

```
┌──────────────────────────── Android app (:app) ─────────────────────────────┐
│ MainActivity (immersive landscape) · AndroidPlatform (assets, MediaStore,  │
│ haptics, MIDI in, WAV picker)                                               │
│        │ compiles the shared UI sources ../ui/src/main/kotlin               │
│        ▼                                                                    │
│ ┌──────────────── shared Compose UI (:ui) ────────────────┐                 │
│ │ AppRoot ─ ElectribePanel (Canvas + multitouch)          │  Compose Desktop │
│ │        └ ExtendedPane (mixer, samples, song, projects,  │  build of the    │
│ │          export, kick, synth, training, MIDI, settings) │  same code for   │
│ │ AppController (glue, projects, export, lessons)         │  tests/screens   │
│ └──────────────┬──────────────────────────────────────────┘                 │
│                ▼                                                            │
│ ┌──── :firmware-simulator ────┐   ┌──── :hardware-simulator ───┐            │
│ │ Firmware (state machine),   │──>│ ControlId, HardwareLayout   │            │
│ │ Project/Pattern model, JSON │   │ (measured panel geometry)   │            │
│ │ Lessons + LessonRunner      │   └─────────────────────────────┘            │
│ │ EngineBridge (interface)    │                                              │
│ └──────────────┬──────────────┘                                              │
│                ▼ implements EngineBridge                                     │
│ ┌──── :engine-jni ────────────┐   JNI    ┌──── audio-engine (C++17) ──────┐  │
│ │ NativeEngine (Kotlin)       │────────> │ e2jni.cpp · OboeOutput.cpp     │  │
│ └─────────────────────────────┘          │ Engine (sequencer, voices,     │  │
│                                          │ filters, mod, IFX/MFX, mixer)  │  │
│                                          │ SampleBank, WAV, JSON, MIDI,   │  │
│                                          │ KickDesigner, Synth, Offline   │  │
│                                          └────────────────────────────────┘  │
└─────────────────────────────────────────────────────────────────────────────┘
tools/*.py: generate the soundbank (500 WAV + index.json) and all JSON content
```

## Modules

| Module | Language | Depends on | Builds without the Android SDK |
|---|---|---|---|
| `audio-engine` | C++17 / CMake | – (Oboe on Android) | yes (host lib, tests, tools) |
| `hardware-simulator` | Kotlin/JVM | – | yes |
| `firmware-simulator` | Kotlin/JVM | hardware | yes |
| `engine-jni` | Kotlin/JVM + JNI | firmware, host `libe2jni.so` for tests | yes |
| `ui` | Kotlin + Compose (Desktop 1.5 on JVM, Jetpack Compose on Android) | engine-jni | yes (desktop) |
| `app` | Kotlin Android | all of the above, Oboe 1.9 | **no**, needs the SDK and NDK |
| `web` (separate Gradle build) | Kotlin/Wasm + Compose Multiplatform 1.7, JS, C++ via Emscripten | sources of hardware, firmware, ui | yes (needs Emscripten) |

The firmware and the shared UI use no JVM-only APIs (formatting via `Text.kt`, files via path strings in
`Platform`, the engine via the `E2Engine` interface), so the same sources compile for the JVM and for WebAssembly.
`E2Engine` is implemented by `NativeEngine` (JNI) and `WebEngine` (JS bridge to the WebAssembly engine).

`settings.gradle.kts` includes `:app` only when an SDK is configured (`ANDROID_HOME` or `local.properties`).

## Threads

| Thread | Work | Rules |
|---|---|---|
| UI / main | Compose, Firmware, AppController, JNI commands | single writer of all state; `onFrame()` once per frame (poll status, `Firmware.tick()`, lesson check) |
| Audio (Oboe callback) | `Engine::render()` | no allocation, no locks, no file I/O (`render_path_is_allocation_free` counts `operator new`) |
| Loader (startup) | soundbank decoding | before the stream starts; samples are published atomically (`SampleBank`) |

UI → audio: lock-free SPSC command queue (1024 entries). Audio → UI: atomics in `EngineStatus` (step, pattern, playing, song section, voices, peaks, trigger counters).

## Real-time safety

* Fixed-size `Pattern` structs, 250 slots allocated in `Engine::init()`.
* Bulk pattern changes use a staging buffer plus `C_COMMIT_STAGED`. The audio thread copies the pattern between blocks.
* Replaced samples go to a graveyard and are freed after the audio thread has completed two more render calls (epoch-based reclamation).
* Parameter changes are smoothed over 32-sample control sub-blocks. Step triggers are sample-accurate.
* After the mix bus (headroom 0.4) and master volume (0.8) comes a safety limiter: the output never clips (`output_never_clips`).

## Data formats

* **Pattern** (`electribesim-pattern` v1): written by `tools/generate_content.py`, read and written by `PatternIO.cpp` and `Model.kt` (round-trip tested on both sides). It holds tempo, swing, length 1–4, beat, key, scale, chordSet, gateArp, mfxType/Hold, alt1314/1516, groove, chainTo/chainRepeat, 16 parts (27 parameters each; steps `{s, n[], v, g|"TIE"}`, mute) and up to 24 motion lanes (`{part, param, smooth, values[64]}`).
* **Song**: `{name, style, tempo, patterns[], sections[{name, pattern, repeats, mute[]}]}`.
* **Project** (`.e2sim`): non-initial pattern slots, pattern set and global settings.
* **Soundbank**: `assets/soundbank/index.json` (number, name, category, subcategory, file, root note, sha1 …) plus WAV files (44.1 kHz, 16 bit).

## Why the UI is shared with Compose Desktop

The Android SDK could not be downloaded in the development environment. So that the UI code would be compiled, rendered and tested anyway, all of it except the activity and the platform services lives in `ui/src/main/kotlin`. It uses only `androidx.compose.*` APIs that exist in both Jetpack Compose and Compose Desktop 1.5. The `app` module adds this directory as a source set. The risk that remains is the Android compilation itself (API differences), which is why the Android build is marked untested.
