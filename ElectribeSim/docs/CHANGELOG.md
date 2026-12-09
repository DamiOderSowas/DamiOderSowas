# Changelog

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
