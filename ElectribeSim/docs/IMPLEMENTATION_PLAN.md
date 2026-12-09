# Implementation plan and progress

| Phase | Content | State | Commit |
|---|---|---|---|
| 1 | Research (spec, FW 2.0), reference photo measurement, project structure | done (korg.com unreachable → unverified items marked) | 22fc4ba |
| 2 | DSP library + 500-sample soundbank, validator, index | done | 22fc4ba |
| 3 | C++ engine: sequencer, voices, filters, modulation, IFX/MFX, motion, song, offline render, MIDI export, tests, benchmark | done | 22fc4ba |
| 4 | Content: patterns, songs, presets, lessons | done | 22fc4ba |
| 5 | Kotlin hardware model + firmware state machine + lesson runner + tests | done | 977df4e |
| 6 | JNI bridge, Oboe output, host JNI tests | done (Oboe untested) | 0a7c974 |
| 7 | Compose UI (panel, extended screens), Android shell | done; Android not compiled | ed49f6c |
| 8 | Documentation, reports | done | this commit |

## Next steps (open)

1. Build the APK on a machine with the Android SDK; fix compile issues of the shared UI on Android if any.
2. Device tests on a Galaxy S8: latency, xruns, CPU, memory, touch ergonomics; record the results in PERFORMANCE_REPORT.md.
3. Instrumented UI tests (Compose UI test on Android) mirroring `PanelScreenshotTest`.
4. Memory: store samples as int16 instead of float (≈ −58 MB).
5. Verify the unverified (U) items against the owner's manual and adjust the shortcuts.
6. Optional: audio input, MIDI out/clock, sample slicing.
