# Feature matrix

Status values:

* **✅ tested**: implemented and covered by automated tests that ran in this environment (JVM and/or C++).
* **🟡 implemented, not run on Android**: the code exists and its logic is tested on the JVM, but the Android build (APK) could not be compiled here (no Android SDK; dl.google.com is blocked), and nothing has run on a device.
* **⛔ not implemented**: missing; says why.

Origin values:

* **Original**: a function of the hardware (see FIRMWARE_REFERENCE for how sure each detail is).
* **Extension**: an ElectribeSim extension that the hardware does not have.

## Original mode (device)

| Feature | Origin | Status | Evidence |
|---|---|---|---|
| Complete front panel, every control operable | Original | ✅ (Compose Desktop), 🟡 Android | `PanelScreenshotTest`, `HardwareLayoutTest` |
| Panel layout matches the reference photo | Original | ✅ | measured coordinates, overlay check, layout tests |
| Multitouch, velocity pads, knob drag, value encoder, touch pad | Original | ✅ (pointer events on desktop) | `pointerInputDrivesFirmware` |
| Pinch zoom / pan | Extension | 🟡 (code path not covered by a test) | `ElectribePanel.kt` |
| LCD content incl. FW 2.0 original-value marker | Original | ✅ | `FirmwareTest.knobsChangeParamsOfCurrentPart` |
| LEDs (modes, steps, playhead, bars, mute, rec blink) | Original | ✅ (logic), screenshots | `FirmwareTest`, screenshots |
| Pad modes Trigger/Sequencer/Keyboard/Chord/Step Jump/Pattern Set | Original | ✅ | `FirmwareTest` |
| Part Mute, Solo, Part Erase, Undo | Original (solo combination: extension) | ✅ | `FirmwareTest.muteAndSolo`, `partEraseWithUndo` |
| Real-time recording (quantised) | Original | ✅ | `realtimeRecordingQuantizes` |
| Motion sequencing (24 lanes, Smooth/TrigHold, erase) | Original | ✅ | `motionRecordingAndErase`, C++ motion tests |
| Write / pattern select at pattern end / discard unsaved | Original | ✅ | `writeAndPatternSwitch`, `patternChangeWhilePlayingWaitsForPatternEnd` |
| Pattern / part / global menus | Original (layout: own) | ✅ | `patternMenuSetsChain`, `globalMenuEnablesChain` |
| Pattern chaining (FW 2.0) | Original | ✅ | C++ `pattern_chain_fw2`, firmware tests |
| Tap tempo, Shift + Value tempo | Original | ✅ | `tapTempo`, `shiftValueChangesTempo` |
| Sequencer: 16 parts × 64 steps, sample-accurate timing, swing | Original | ✅ | C++ `sequencer_step_timing_is_sample_accurate`, `swing_delays_odd_steps` |
| Sampler voice: pitch, glide, start, reverse, filter LPF/HPF/BPF, EG int, amp EG, voice assign, choke | Original | ✅ | C++ engine tests |
| 72 modulation types | Original (names own) | ✅ table (72 unique names); not every type has its own audio test | C++ `mod_type_table_has_72_unique_names` |
| 38 IFX / 32 MFX, MFX Hold, XY | Original (names and algorithms own) | ✅ every type processes audio | C++ `all_ifx_and_mfx_types_process_audio` |
| Touch Scale / Gate Arp (50) | Original | ✅ | C++ `touch_scale_plays_scale_notes`, `gate_arp_retriggers_in_time` |
| 24-voice limit (optional 48) | Original / Extension | ✅ | C++ `polyphony_limit_24_in_training_mode` |
| Audio input | Original | ⛔ deviation (no input processing) | HARDWARE_REFERENCE |
| SD card / USB storage | Original | replaced by app storage and WAV import (🟡 Android picker) | — |
| Training: 30 lessons DE/EN with input validation | Extension | ✅ all lessons solvable | `LessonTest` |

## Extended mode

| Feature | Status | Evidence |
|---|---|---|
| Mixer (level, pan, cutoff, IFX, MFX send, mute/solo, meters) | ✅ renders and uses the firmware API; meters need the live engine | screenshot `10_extended_mixer` |
| Sample browser and editor (categories, waveform, start point, reverse, preview, assign) | ✅ | screenshot `11_extended_samples` |
| WAV import (8/16/24/32/float, smpl loop) | ✅ C++ decoder; 🟡 Android file picker | `test_io` |
| Song mode (12 demo songs, sections Intro…Outro) | ✅ | `songLoadsAndPlays`, C++ `demo_songs_*` |
| Project manager (save/load/delete, demo patterns into slots) | ✅ | `extendedScreens` (save → new → load round trip) |
| Export WAV 16/24/32f, stems per part, song WAV, MIDI file | ✅ on the host; 🟡 MediaStore copy on Android | `demoPatternRendersAndExports`, `extendedScreens` |
| Kick Designer (29 parameters, 54 presets, random, render into a user slot) | ✅ | `kickDesignerAndWaveform`, C++ `kick_and_synth_presets_render` |
| Synthesizer (56 presets, modes, render a note into a user slot) | ✅ (rendering), UI screenshot | C++ preset test, screenshot |
| MIDI input (notes per channel = part, CC 7/10/74) | 🟡 Android MidiManager code, never run | `AndroidPlatform.kt` |
| Settings (language, shift lock, haptics, knob sensitivity, 48 voices, latency, buffer) | ✅ UI, 🟡 haptics/latency on Android | screenshot `19_extended_settings` |
| German / English UI | ✅ | `Strings.kt`, lessons test |

## Content

| Item | Required | Delivered | Status |
|---|---|---|---|
| Self-synthesised CC0 samples | ≥ 500 | 500 (kick 160, bass 80, drum 90, synth 100, fx 70) | ✅ `validate_samples.py`, C++ `factory_soundbank_loads_500_samples` |
| Demo patterns, 150–220 BPM | ≥ 50 | 60 in 12 styles | ✅ `ContentTest`, C++ renders all of them non-silent |
| Demo songs Intro → Outro | ≥ 10 | 12 | ✅ every song renders > 60 s with all sections |
| Kick presets | ≥ 50 | 54 | ✅ |
| Synth presets | ≥ 50 | 56 | ✅ |
| Lessons DE/EN | 30 | 30 | ✅ |

## Web version (extension: platform)

| Feature | Status | Evidence |
|---|---|---|
| Whole app in the browser (same firmware + UI sources, Kotlin/Wasm, Compose Multiplatform 1.7) | ✅ headless Chromium | `web/tools/smoke_test.js` |
| C++ engine as WebAssembly, real-time audio in an AudioWorklet | ✅ voices/peak checked via engine status | smoke test "pad 1 plays a sound", "demo song plays" |
| Exports (WAV, MIDI) as downloads | ✅ | smoke test downloads + checks file headers |
| Projects / user samples stored in IndexedDB | ✅ | smoke test "storage persists across reload" |
| WAV import via file picker, Web MIDI input | 🟡 implemented, not exercised by a test | `WebPlatform.kt`, `e2bridge.mjs` |
| Firefox, Safari, real laptops, audio latency | ❓ not tested | — |

## Not done / limits (honest list)

* **The APK compiles** (GitHub Actions, all tests green there too), but **nothing has run on an Android device yet**. The Oboe output, `AndroidPlatform` (MediaStore, MIDI, haptics, file picker) and the UI on Android are therefore **untested at runtime**.
* Performance on a Galaxy S8 is **not measured**; PERFORMANCE_REPORT.md contains host measurements and an estimate only.
* Audio input / resampling, MIDI output and clock sync are not implemented.
* The official names of the effect and modulation types are not used (they could not be verified).
