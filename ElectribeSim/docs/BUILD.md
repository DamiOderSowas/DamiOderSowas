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
