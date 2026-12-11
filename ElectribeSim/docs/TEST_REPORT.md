# Test report

Date: 2026-12-09. Environment: Linux x86-64 container (Intel Xeon 2.1 GHz, 4 cores), JDK 21, GCC 13.3, Gradle 8.14.3.
**No Android device and no Android SDK were available.** Nothing in this report ran on Android.

## Summary

| Suite | Tests | Result | What it covers |
|---|---|---|---|
| C++ `e2tests` (`audio-engine/tests`) | 41 | ✅ 41 passed | engine, DSP, I/O, content |
| JVM `hardware-simulator` | 7 | ✅ | panel layout |
| JVM `firmware-simulator` | 34 | ✅ | device logic (27), content/consistency (4), lessons (3) |
| JVM `engine-jni` | 5 | ✅ | Kotlin → JNI → real C++ engine (host build) |
| JVM `ui` (Compose Desktop) | 4 | ✅ | rendering, pointer input, extended screens with the real engine |
| Python `validate_samples.py` | 500 files | ✅ "OK: 500 samples validated" | soundbank |
| `firmware-simulator` `TextTest` | 2 | ✅ | platform-neutral number formatting matches `String.format` |
| **Web** `web/tools/smoke_test.js` (headless Chromium, production bundle) | 8 checks | ✅ ALL PASSED (2026-12-11; locally and on GitHub Actions with Chromium 153); ❌ Chromium 131: UI throws at start-up, informational CI step | page loads; pad 1 sounds (voices > 0, peak > 0.01); Play/Stop run/stop the sequencer; demo song plays with audio; song WAV (17.6 MB, `RIFF`) and pattern MIDI (`MThd`) download; `/storage` survives a reload (IndexedDB); no console errors |
| **Android (`:app`)** | build | ✅ `assembleDebug` on GitHub Actions (run 48490050590, Ubuntu runner, SDK 35, NDK 27.2) | compiles incl. shared UI, JNI + Oboe; **not run on a device** |

Run commands: `./gradlew test`, `build-host/e2tests`, `python3 tools/validate_samples.py --dir app/src/main/assets/soundbank`.

## C++ engine tests (41)

* **Sequencer**: sample-accurate step timing (±1 sample at 120 BPM), bar length at 175 BPM, swing, step jump, pattern switch at the pattern end, FW 2.0 pattern chain, song sections, staged pattern commit.
* **Voices**: pitch follows note and knob, LPF attenuation, amp EG gate/release, mono voice assign, the 24-voice limit, mute, motion lane.
* **Effects**: all 38 IFX and 32 MFX types produce finite, non-silent audio; touch scale; gate arp timing.
* **Safety**: the output never clips, stop is click-free, and the **render path is allocation-free** (`operator new` counter = 0 during `render()`).
* **DSP units**: SVF responses, resonance, envelopes, `fastTanh` accuracy, cutoff mapping, 72 unique modulation names, scale quantisation.
* **I/O**: JSON, WAV round trip (16/24/float), pattern JSON round trip, valid MIDI file.
* **Content**: the 500 factory samples load; the 60 demo patterns render non-silent; the 12 songs render > 60 s and contain all sections; the kick and synth presets render.

## JVM tests

* `FirmwareTest` (27): pad modes, Shift functions, filter and toggle buttons, mute/solo, erase plus undo/redo, keyboard scale and octave, chord mode, step jump, real-time recording quantisation, motion recording (24-lane limit and erase), write, pattern switch while playing (incl. discarding unsaved edits), tap tempo, menus (chain, global), touch modes, pattern set, power, project JSON round trip.
* `ContentTest` (4): all 60 patterns parse, stay at 150–220 BPM and survive a round trip; the Kotlin parameter table **equals the C++ header** (parsed); the pattern fields are equal; IFX/MFX/scale names exist in the C++ sources; there are ≥ 50 presets each.
* `LessonTest` (3): 30 bilingual lessons with valid control keys; **every lesson is solved with simulated panel input only, without one wrong input**; wrong input gives feedback and does not advance.
* `HardwareLayoutTest` (7): every control has exactly one element, everything lies inside the panel, nothing overlaps, the pad grid is 2 × 8 with regular spacing, the hit test finds every element, the aspect ratio is 340 : 187.5, and the "UNOFFICIAL SIMULATOR" marking is present with no KORG text.
* `NativeEngineTest` (5): the Kotlin command codes equal the C++ enum (parsed); the firmware drives the real engine (kick pattern RMS > 0.02, mute → silence); demo pattern export (WAV at least 98 % of the pattern length plus at most 3 s of tail, plus a MIDI header); the Kick Designer renders into slot 501 (waveform, preview audible); a song loads and plays.
* `PanelScreenshotTest` (4): screenshots of the original and extended modes; **pointer events** on the pad, the mode buttons, a knob drag, a value-encoder drag and the touch pad change the firmware state as expected; every control is reachable by touch at 4 screen sizes; all 10 extended screens render with the real engine; kick render, WAV/stem/MIDI export and a project save → new → load round trip.

## Layout comparison with the reference photo

`docs/screenshots/01_original_default.png` was blended at 50 % with the user's reference photo, scaled to the same panel rectangle. Pads, knobs, buttons, transport, touch pad and texts coincide within a few pixels at 1280 px width; only the LCD bezel is drawn somewhat larger. The overlay is not committed because it contains the copyrighted photo. The automated part of this check is `HardwareLayoutTest` (geometry) plus the pointer tests (hit areas).

## Web version: not tested

* Firefox, Safari and real laptops (only headless Chromium on Linux). Old Chromium 131 fails (see above), so older
  browsers are not supported. Audio output was checked through the engine's
  status (voices, peak level), not by listening.
* Audio latency in the browser (depends on browser and OS; AudioWorklet with 128-frame blocks).

## Not tested

* Android compilation, APK, Oboe output, latency, xruns, MediaStore export, MIDI input, haptics, the file picker, immersive mode, lifecycle (pause/resume).
* Pinch zoom (no automated test).
* Listening tests on a device. On the host, a demo song was rendered and listened to as an MP3 during development.
