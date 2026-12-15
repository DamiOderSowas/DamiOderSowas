# Changelog

## 0.2.0 – 2026-12-11

### Added
- **Web version** for laptops/desktops (`web/`): the same firmware and Compose UI compiled to Kotlin/Wasm, the C++
  engine compiled to WebAssembly with Emscripten, real-time audio in an AudioWorklet, storage in IndexedDB, exports
  as downloads, WAV import via file picker, Web MIDI input. Headless-Chromium smoke test; CI publishes the site to
  the `gh-pages` branch.

### Changed
- Panel look closer to the reference photo (colours measured from it): darker matte red body with top-edge light,
  LCD recessed in the body with steel-blue backlight and a dark inverted middle band, knobs with dark skirt and thin
  light indicator, smooth red value dial, dark rubber buttons that glow when lit, pad LEDs diffused under the rubber,
  black touch pad without grid.
- Shared code made platform-neutral: `Text.kt` (number formatting, monotonic clock), `E2Engine` interface,
  `EngineCommands`, path-based storage in `Platform` (`JvmFiles` on Android/desktop).
- Extended mode: tab and filter rows wrap instead of scrolling sideways (reachable with a mouse).

## 0.1.1 – 2026-12-10

### Fixed
- App closed on every touch on Android 9 (Galaxy S8): haptic feedback called
  `VibrationEffect.createPredefined`, which exists only from Android 10 (API 29). Android 9 now uses
  `createOneShot`; haptics can no longer end the app. Diagnosed from the code (no device log was
  available); fixed on a device only once the user confirms.

### Added
- Crash reports: uncaught Kotlin exceptions, native signals (backtrace via a signal handler) and, on
  Android 11+, the system exit record (ANR, low-memory kill) are shown on the next start with
  Copy/Share buttons, including the build commit.
- CI runs Android Lint (`NewApi`) so calls above minSdk 28 fail the build.

## 0.1.0 – 2026-12-09 (first development version, not released)

### Added
- Soundbank pipeline (`tools/`), 500 self-synthesised CC0 WAVs with index and validator.
- C++17 audio engine: 16-part / 64-step sequencer, sampler voices, LPF/HPF/BPF, 72 modulation types,
  38 IFX, 32 MFX with XY + hold, motion sequencing (24 lanes), touch scale, gate arp (50), song mode,
  FW 2.0 pattern chain, step jump, WAV/stem/MIDI export, Kick Designer, synthesizer; 41 tests, benchmark.
- 60 demo patterns (12 styles, 150–220 BPM), 12 demo songs, 54 kick presets, 56 synth presets, 30 lessons DE/EN.
- Kotlin hardware model (measured panel layout) and firmware state machine with lesson runner; JVM tests.
- JNI bridge with Oboe output (Android) and host build for tests.
- Shared Compose UI: interactive device panel and extended mode (mixer, samples, song, projects, export,
  kick designer, synth, training, MIDI, settings); desktop tests with screenshots and pointer input.
- Android app shell (activity, platform services, Gradle/CMake/Oboe configuration) – not yet compiled.
- Documentation.

### Changed
- The button between Speed and Amp EG is "MFX Send" (was "BPM Sync" in the first layout draft); BPM Sync moved to Shift + MFX Send and the part menu.
