# Build

## Requirements

| Part | Needs |
|---|---|
| JVM modules + tests (hardware, firmware, engine-jni, ui) | JDK 17+ (tested with 21), CMake ≥ 3.18, a C++17 compiler (tested with GCC 13), internet for Maven Central on first run |
| C++ engine tests and tools | CMake, C++17 compiler |
| Soundbank / content regeneration | Python 3.10+, `numpy`, `scipy`, `soundfile` |
| Android app | Android SDK 35, NDK 27.2.12479018, CMake 3.22.1 (SDK package), Android Studio Ladybug or newer, plus internet for Google Maven |

## 1. JVM modules and tests (no Android SDK needed)

```bash
cd ElectribeSim
./gradlew test          # hardware, firmware, engine-jni (builds the host JNI lib via CMake), ui
```

* `engine-jni:test` builds `engine-jni/build/host-native/libe2jni.so` (no Oboe) and drives the real C++ engine from Kotlin.
* `ui:test` renders the UI headless (software rendering) and writes PNGs to `ui/build/screenshots/`.

## 2. C++ engine (host)

```bash
cmake -S audio-engine -B build-host -DCMAKE_BUILD_TYPE=Release
cmake --build build-host -j
./build-host/e2tests                                     # 41 engine tests
./build-host/e2bench app/src/main/assets/soundbank       # worst-case benchmark
./build-host/e2render --bank app/src/main/assets/soundbank --song app/src/main/assets/songs/01_schwarzwald_tekk.json --out song.wav
```

## 3. Content (optional, already committed)

```bash
pip install numpy scipy soundfile
python3 tools/build_soundbank.py      # 500 WAVs + index + LICENSE + docs/SOUNDBANK_INDEX.md, then validates
python3 tools/generate_content.py     # patterns, songs, presets, lessons
python3 tools/validate_samples.py --dir app/src/main/assets/soundbank
```

Generation is deterministic (seed 2026), so a rebuild gives identical files (same sha1).

## 4. Android APK

**CI:** every push that touches `ElectribeSim/` builds the debug APK on GitHub Actions (`.github/workflows/electribesim-android.yml`) and attaches it as the artifact `ElectribeSim-debug-apk`. Locally, on a machine with the SDK:

1. Create `local.properties` with `sdk.dir=/path/to/Android/sdk`. `settings.gradle.kts` then includes `:app`.
2. Install the NDK `27.2.12479018` and CMake `3.22.1` with the SDK manager.
3. Build:
   ```bash
   ./gradlew :app:assembleDebug
   adb install app/build/outputs/apk/debug/app-debug.apk
   ```
4. ABIs: `arm64-v8a` (main target, Galaxy S8) and `armeabi-v7a`. Oboe 1.9.0 comes in as a prefab package.

Expected first-time problems, which can't be checked here:

* Version alignment between AGP 8.7.3, Kotlin 2.0.21 and the Compose BOM 2024.10.01. All three are published together, but the combination is not tested.
* The shared UI was compiled against Compose Desktop 1.5. An API that behaves differently on Android would show up as a compile error in `:app:compileDebugKotlin`.

The APK is about 60 MB (57 MB uncompressed WAV assets, `noCompress` for fast loading).

## 5. Web version (browser, laptop)

A separate Gradle build in `web/` (it needs Kotlin 2.1 + Compose Multiplatform 1.7.3, the Android/JVM build stays on
Kotlin 2.0). It compiles the shared sources of `hardware-simulator`, `firmware-simulator` and `ui` for Kotlin/Wasm.

Requirements: JDK 17+, Python 3, Node.js (Gradle downloads its own for webpack), **Emscripten 7.0.5** (`em++` on `PATH`).

```bash
./gradlew -p web wasmJsBrowserDistribution        # production; ...DevelopmentExecutableDistribution for a debug build
# output: web/build/dist/wasmJs/productionExecutable  (serve it with any static web server)
NODE_PATH=$(npm root -g) node web/tools/smoke_test.js web/build/dist/wasmJs/productionExecutable /tmp/shot   # needs playwright
```

The build runs two helper tasks: `packContent` (`web/tools/pack_content.py`: `assets.json` with all text assets,
`soundbank.pack` with the 500 WAVs) and `buildEngine` (`web/engine/build_engine.sh`: `e2engine.mjs`, the C++ engine as
WebAssembly, embedded in one ES module).

How it runs in the browser (`web/src/wasmJsMain/resources/`):

* `index.html` shows a loading bar, `e2bridge.mjs` downloads the content (≈ 61 MB) and starts **two engine instances**:
  one on the main thread (exports, waveforms, kick/synth rendering, virtual file system persisted in IndexedDB under
  `/storage`) and one in an **AudioWorklet** (`e2worklet.mjs`, real-time audio, 128-frame blocks). State changes go to
  both, real-time-only commands (play, notes, …) only to the worklet; the transport status comes back from the worklet.
* Browsers start audio only after a user gesture: the first click or key press resumes the `AudioContext`.
* Exports become browser downloads; WAV import uses the file picker; MIDI input uses Web MIDI (Chrome/Edge).
* Needs a **current browser**. Tested in CI: headless Chromium 153 passes the smoke test; Chromium 131 (Nov 2024)
  loads but the UI throws at start-up (cause not found yet). Firefox and Safari are not tested.

**CI:** `.github/workflows/electribesim-web.yml` builds the production bundle, runs the smoke test in headless
Chromium and force-pushes the site to the branch `gh-pages` (a single commit holding only the generated files).
To serve it, the repository owner enables GitHub Pages once: *Settings → Pages → Build and deployment → Source:
Deploy from a branch → `gh-pages` / `(root)`*. URL: `https://<owner>.github.io/<repo>/`.
