# Hardware reference: front panel of the simulated device

ElectribeSim is an **unofficial** simulator. This document says what the on-screen
panel is based on and how sure each detail is.

## Sources and confidence levels

| Mark | Meaning |
|---|---|
| **P** | Read from the user's reference photo of the red model (ES2-RD). Positions were measured in photo pixels. |
| **S** | Confirmed by a web search during development: the manufacturer's spec summary and firmware 2.0 notes. |
| **U** | Widely published or remembered spec, **not re-verified** in this project (korg.com was not reachable from the build environment). |
| **E** | ElectribeSim extension or assumption. It is not a claim about the hardware. |

The reference photo itself is **not** in the repository because of copyright. Only the
measured coordinates are (`hardware-simulator/.../HardwareLayout.kt`).

## Geometry

* Device outline: 340 × 187.5 mm. The aspect ratio is 1.813 (U). The photo crop (640 × 370 px) is mapped onto that ratio with a small vertical correction (`VERTICAL_CORRECTION`).
* All controls are stored as normalised rectangles: x and width are in panel widths, y and height also in panel widths. One coordinate set therefore serves every screen size.
* Check: `docs/screenshots/01_original_default.png` is the rendered panel. A 50 % blend of the render with the reference photo (made locally, not committed) shows that pads, knobs, buttons and the LCD land on the photo positions to within a few pixels. The LCD bezel is drawn slightly larger than the photo's.

## Controls (all of them are operable in the app)

| Key (lessons/tests) | Label | Kind | Position source | Function in ElectribeSim |
|---|---|---|---|---|
| `power` | ⏻ | button | P | power on/off (LCD blank, input ignored) |
| `volume` | Volume | knob (red) | P | master volume |
| `input_level` | Input Level | knob (red) | P | stored and shown; **no audio input** (deviation, see below) |
| `lcd` | – | display | P | dot-matrix style display (pattern, part, tempo, parameter, FW 2.0 original-value marker) |
| `value` | – | endless encoder (red) | P | pattern select, menu values, write destination; Shift = tempo |
| `left` / `right` | < / > | buttons | P | menu page, write destination, keyboard octave |
| `menu_enter` | Menu/Enter | button | P | pattern menu → part menu; Shift = global menu |
| `exit` | Exit | button | P | leave menu / popup; Shift + Exit = undo (U) |
| `shift` | Shift | button | P | modifier (optional latching: setting "Shift lock", E) |
| `write` | Write | button | P | write the pattern (Write → choose slot → Write) |
| `rec` `stop` `play` `tap` | ● ■ ▶/❚❚ Tap | transport | P | record, stop, play, tap tempo (Shift + Tap = metronome, E) |
| `gate_arp` `touch_scale` `master_fx` | Gate Arp, Touch Scale, Master Fx | buttons | P | touch pad mode |
| `mfx_hold` | MFX Hold | button | P | holds the master effect after release (S) |
| `touchpad` | – | XY pad | P | MFX X/Y, Touch Scale (X = note, Y = velocity), Gate Arp (X = note, Y = gate) |
| `sample` | Sample | large knob | P | sample of the part (1–500 factory, 501–999 user) |
| `pitch_glide` | Pitch/Glide | knob | P | pitch; Shift = glide |
| `edit` | Edit (oscillator) | knob | P | start point; Shift = reverse |
| `filter` `resonance` `eg_int` | Filter, Resonance, EG Int | knobs | P | cutoff, resonance, filter EG amount |
| `lpf` `hpf` `bpf` | LPF HPF BPF | buttons | P + S | filter type (3 types, S) |
| `modulation` `depth` `speed` | Modulation, Depth, Speed | knobs | P | modulation type (72, U), depth, speed |
| `mfx_send` | MFX Send | button | P | send part to master FX; Shift = BPM Sync of the modulation (E, shortcut unverified) |
| `level` `pan` | Level, Pan | knobs | P | part level and pan |
| `attack` `decay_release` | Attack, Decay/Release | knobs | P | amp envelope |
| `amp_eg` | Amp EG | button | P | gated ASR (on) / one-shot AD (off) |
| `insert_fx` `ifx_edit` | Insert Fx, Edit | knobs | P + S | IFX type (38, S), IFX edit |
| `ifx_on` | IFX On | button | P | insert effect on/off |
| `part_prev` `part_next` | < Part, Part > | buttons | P | part select |
| `part_mute` | Part Mute | button | P | pads mute/unmute parts; Shift = solo (E) |
| `part_erase` | Part Erase | button (hold) | P | + pad: clear that part's steps; + knob: erase that motion lane; Shift: erase the part's motion (U) |
| `trigger` `sequencer` `keyboard` `chord` `step_jump` `pattern_set` | … | buttons | P | pad modes |
| `bar1`–`bar4` | 1 2 3 4 | buttons | P | bar of the sequencer view; Shift = pattern length (E) |
| `pad1`–`pad16` | – | pads (velocity) | P | depend on the pad mode |

The photo shows the button between the Speed knob and Amp EG labelled **"MFX Send"**.
An earlier draft of the layout called it "BPM Sync". The draft was corrected and the
change documented.

## Visual design decisions

* Colours were sampled from the photo: red body, grey knobs, red Volume/Input/Value controls, a blue LCD with white text, and dark rubber buttons and pads with LEDs.
* **No KORG logo.** The brand area shows the plain text "electribe sampler" and "MUSIC PRODUCTION STATION" in a generic font, plus "UNOFFICIAL SIMULATOR". A unit test (`HardwareLayoutTest.unofficialMarkingPresentAndNoBrandLogo`) checks this.
* Touch targets on a Galaxy S8 (2220 × 1080, density 3): pads are 136 px (≈ 45 dp). The small buttons are 87 × 39 px (≈ 29 × 13 dp), below the 48 dp guideline, because the device's proportions are kept. Mitigations: a hit-test slop that picks the nearest control, and pinch zoom (up to 3.5×; double-tap on a free area resets it). The numbers are computed in `PanelScreenshotTest.everyControlIsReachableByTouch`.

## Known deviations from the hardware

| Hardware | ElectribeSim | Reason |
|---|---|---|
| Audio input (Input Level, resampling from the input) | knob only, no input processing | phone input latency and permissions; marked in the LCD ("no audio input") |
| SD card, sample import over USB | WAV import through the Android file picker (extended mode) | platform |
| Physical knobs have absolute positions | relative drag on the touch screen | touch screen |
| MIDI DIN / USB-MIDI out, sync | MIDI **input** only (extended mode, Android MIDI API) | scope; not tested on a device |
| Factory samples / factory patterns | own CC0 sounds and own demo patterns | licence (no KORG content) |
