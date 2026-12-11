# ElectribeSim

**Unofficial** simulator of a red electribe sampler (FW 2.0 behaviour) for **Android** and the **web browser**
(laptop/desktop) – Kotlin, Compose, C++ audio engine (NDK/Oboe/JNI on Android, WebAssembly/AudioWorklet in the browser).

> ElectribeSim is not affiliated with or endorsed by KORG. It contains no KORG firmware code, no KORG
> samples and no KORG logo. All 500 sounds are synthesised by this project's own scripts (CC0).

![Original mode](docs/screenshots/01_original_default.png)

## Status (honest)

| Part | State |
|---|---|
| C++ audio engine (sequencer, 16 parts × 64 steps, sampler voices, filters, 72 modulations, 38 IFX, 32 MFX, motion seq, song mode, export) | ✅ 41 host tests |
| Firmware state machine (all panel controls, pad modes, record, motion, write, menus, FW 2.0 undo/chain/original value) | ✅ JVM tests |
| JNI bridge | ✅ tested on the host JVM against the real engine |
| Compose UI (device panel + 10 extended screens) | ✅ compiled and tested with Compose Desktop (screenshots, pointer input) |
| Content: 500 CC0 WAVs, 60 demo patterns, 12 songs, 54 kick + 56 synth presets, 30 lessons DE/EN | ✅ validated |
| **Web version** (Kotlin/Wasm + Compose Multiplatform 1.7, engine via Emscripten, AudioWorklet) | ✅ builds and passes a headless-Chromium smoke test (pad sound, sequencer, demo song, WAV/MIDI export, storage); published by `.github/workflows/electribesim-web.yml` to the `gh-pages` branch. Tested only in headless Chromium (current version passes, Chromium 131 does not), not in Firefox/Safari or on a real laptop |
| **Android APK** | ✅ builds on GitHub Actions (`.github/workflows/electribesim-android.yml`, artifact `ElectribeSim-debug-apk`); ⚠️ **not yet run on a device** |

Details: [Feature matrix](docs/FEATURE_MATRIX.md) · [Test report](docs/TEST_REPORT.md) · [Performance](docs/PERFORMANCE_REPORT.md)

## Quick start

```bash
./gradlew test                       # JVM + JNI + UI tests (no Android SDK needed)
cmake -S audio-engine -B build-host -DCMAKE_BUILD_TYPE=Release && cmake --build build-host -j && build-host/e2tests
# Android (needs SDK + NDK): echo "sdk.dir=/path/to/sdk" > local.properties && ./gradlew :app:assembleDebug
# Web (needs Emscripten 7.0.5 on PATH): ./gradlew -p web wasmJsBrowserDistribution  -> web/build/dist/wasmJs/productionExecutable
```

See [BUILD.md](docs/BUILD.md).

## Repository layout

| Path | Content |
|---|---|
| `audio-engine/` | C++17 engine, JNI bridge (`jni/`), host tests and tools |
| `hardware-simulator/` | control ids + measured panel layout |
| `firmware-simulator/` | device logic, project model, lessons |
| `engine-jni/` | Kotlin side of the JNI bridge |
| `ui/` | shared Compose UI (Android + desktop test build) |
| `app/` | Android application, assets (soundbank, patterns, songs, presets, lessons) |
| `web/` | browser build (separate Gradle build): Kotlin/Wasm entry point, JS bridge + AudioWorklet, Emscripten build of the engine, smoke test |
| `tools/` | Python sound + content generators and validators |
| `docs/` | documentation |

## Documentation

[Architecture](docs/ARCHITECTURE.md) · [Build](docs/BUILD.md) · [Benutzerhandbuch](docs/USER_GUIDE_DE.md) ·
[User guide](docs/USER_GUIDE_EN.md) · [Hardware reference](docs/HARDWARE_REFERENCE.md) ·
[Firmware reference](docs/FIRMWARE_REFERENCE.md) · [Feature matrix](docs/FEATURE_MATRIX.md) ·
[Implementation plan](docs/IMPLEMENTATION_PLAN.md) · [Sound licences](docs/SOUND_LICENSES.md) ·
[Soundbank index](docs/SOUNDBANK_INDEX.md) · [Tests](docs/TEST_REPORT.md) ·
[Performance](docs/PERFORMANCE_REPORT.md) · [Changelog](docs/CHANGELOG.md)
