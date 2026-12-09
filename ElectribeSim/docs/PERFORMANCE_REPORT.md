# Performance report

**Measured on the development host only** (Intel Xeon 2.1 GHz, x86-64, GCC 13, CMake Release build, one thread).
No measurements on a Galaxy S8 or any other Android device exist yet.

## Audio engine: worst case

`build-host/e2bench app/src/main/assets/soundbank`:

* 48 kHz, 256-frame blocks, 180 BPM, all 16 parts playing every other step for 4 bars;
* every part has IFX on (different types), filter, resonance, modulation, MFX send;
* MFX is active (touch held).

| Run | Real-time factor | CPU per 256-frame block | Budget (5.33 ms) used | Max voices |
|---|---|---|---|---|
| 1 | 29.5× | 181 µs | 3.4 % | 24 |
| 2 | 29.0× | 184 µs | 3.5 % | 24 |
| 3 | 29.3× | 182 µs | 3.4 % | 24 |

Idle (no soundbank loaded, nothing playing): about 16–22 µs per block.

### Estimate for the Galaxy S8 (not measured)

The S8 (Exynos 8895 / Snapdragon 835, big cores at about 2.3 GHz) is commonly estimated at roughly 2–4× slower per core than this Xeon for scalar float DSP. Applied to the worst case, that gives about 0.4–0.8 ms per 256-frame block, i.e. 7–15 % of the budget. That would leave room for small buffers (2 bursts of 192 frames). **This is an estimate, not a measurement.** It must be checked with the `xruns` and latency display in Settings → Audio on the device.

## Real-time properties (tested)

* There are no allocations in `render()`: an `operator new` counter is checked in `render_path_is_allocation_free`.
* No locks and no file access on the audio thread; commands go through a lock-free SPSC queue.
* Sample swaps (Kick Designer, imports) use epoch-based reclamation, so the audio thread never frees memory.

## Memory

* Soundbank: 57 MB of WAV (16 bit) is decoded to float, about 115 MB of native heap. This fits the S8 (4 GB RAM), but it is the largest consumer. A possible optimisation, not implemented: keep the samples as int16.
* Patterns: 250 fixed slots plus staging, a few MB.
* Export renders offline on the same engine: the audio stream is paused during an export.

## Startup

Decoding the 500 WAVs on the host takes well under 1 s (the 5 JNI tests, which load the bank several times, run in 0.84 s). On the phone it runs on a background thread while a loading screen is shown; the time there is unmeasured.

## UI

The panel is one Canvas that is redrawn every frame (about 90 elements, cached text layouts). Frame times are **not measured**, neither on the host (software rendering in tests) nor on Android (GPU).
