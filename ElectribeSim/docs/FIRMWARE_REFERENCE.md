# Firmware reference: device logic (target behaviour: firmware 2.0)

The device logic lives in `firmware-simulator/src/main/kotlin/de/electribesim/firmware/Firmware.kt`,
a pure Kotlin state machine. It contains **no KORG code**: it was written from the published
feature descriptions and common knowledge of how the instrument is used.

Marks: **S** = confirmed by a web search during development, **U** = believed correct but not
verified against the owner's manual (unreachable from the build environment), **E** = ElectribeSim
extension or design decision.

## Core numbers

| Item | Value | Mark |
|---|---|---|
| Parts | 16 | U |
| Steps per pattern | 16 per bar, 1–4 bars (64) | U |
| Pattern slots | 250 | U |
| Polyphony | 24 voices (extension: 48 in settings) | U / E |
| Filter types | LPF, HPF, BPF | S |
| Insert effect types | 38 | S (count), names: E |
| Master effect types | 32, plus MFX Hold | S (count), names: E |
| Modulation types | 72 | U (count), names: E |
| Gate arp patterns | 50 | U (count), patterns: E |
| Scales | 36: 33 common scales (list U) + 3 own additions ("Hardtekk Minor", "Phrygian Dominant", "Hungarian Minor") | U / E |
| Motion sequence lanes | 24 per pattern | U |
| FW 2.0: one-level undo | Shift + Exit | S (feature), button combination U |
| FW 2.0: pattern chaining | Global menu "Pattern Chain" + pattern menu "Chain To / Chain Repeat" | S (feature), menu layout E |
| FW 2.0: original value display | marker ▲ under the value bar shows the saved value | S (feature), drawing E |

The official names of the IFX, MFX and modulation types could not be verified. ElectribeSim therefore
uses its **own descriptive names** (`Tables.kt`, `audio-engine/src/Effects.cpp`), and a test checks that
the Kotlin and C++ tables are identical.

## Modes and screens

```
                 ┌────────────── Menu/Enter ─────────────┐
MAIN ──Menu──> PATTERN_MENU ──Menu──> PART_MENU ──Menu──> MAIN
  │  └Shift+Menu──> GLOBAL_MENU                           Exit: back to MAIN from every menu
  └─Write──> WRITE (Value/< > choose slot) ──Write──> saved, MAIN
```

* **MAIN**: the LCD shows pattern number (* = edited), part, tempo, pattern name, pad mode or the queued pattern, and the sample of the part. Turning a knob shows a 1.5 s popup with parameter, value, value bar and the FW 2.0 original-value marker.
* **PATTERN_MENU**: Tempo, Swing, Length, Beat, Key, Scale, Chord Set, Gate Arp, MFX Type, Groove Type/Depth, Alt 13-14, Alt 15-16, Chain To, Chain Repeat.
* **PART_MENU**: Voice Assign (Mono1/Mono2/Poly1/Poly2), Motion Seq (Off/Smooth/TrigHold), Part Priority, BPM Sync, MFX Send, Pad Velocity, Scale Mode, Glide, Reverse, Start Point.
* **GLOBAL_MENU**: Pattern Chain (FW 2.0), Metronome, Shift Lock (E), 48 Voices (E).

## Pad modes

| Mode | Pad function |
|---|---|
| Trigger | plays the part with the pad's number and selects it; Shift + pad selects without sound |
| Sequencer | toggles steps of the selected part in the selected bar (Bar 1–4); Shift + pad selects a part |
| Keyboard | pads 1–8 = scale degrees from the pattern key, pads 9–16 = one octave higher; < > shift the octave |
| Chord | diatonic chords from the pattern scale (chord set 1–5: triad, 7th, 5th, sus, triad + octave) |
| Step Jump | while playing, jumps to the pad's step in the selected bar |
| Pattern Set | pad recalls the assigned pattern; Shift + pad assigns the current pattern (assignment combination U) |
| Part Mute (latching) | pads mute/unmute; Shift + Part Mute = solo |
| Part Erase (held) | pad = clear the steps of that part (undoable) |

## Transport and recording

* **Play** starts. While playing it restarts from step 1 (U). **Stop** stops; a second Stop sends all-notes-off.
* **Rec** while stopped arms recording (LED blinks) and Play starts it. Rec while playing toggles recording.
* Real-time recording quantises to the nearest step: the current step, or the next one if more than half of it has passed.
* **Motion recording**: while recording, every knob turn on a motion-capable parameter writes the value at the current step into a lane (part + parameter). At most 24 lanes. Part Erase + knob deletes that lane.
* **Tap**: tempo from the average of the last taps (a reset after 2 s without a tap).
* **Pattern change while playing** happens at the end of the running pattern (LCD: "next: P…"). Unsaved edits of the old pattern are discarded, as on the hardware.

## Shortcuts summary

| Combination | Function | Mark |
|---|---|---|
| Shift + Value | tempo ±1 BPM | U |
| Shift + Exit | undo / redo (one level) | S feature, U combination |
| Shift + Menu/Enter | global menu | U |
| Shift + Pitch/Glide | glide | U |
| Shift + Edit (osc) | reverse | E |
| Shift + MFX Send | BPM Sync | E |
| Shift + Part Mute | solo mode | E |
| Shift + Part Erase | erase all motion of the part | U |
| Shift + Bar n | pattern length n bars | E |
| Shift + Tap | metronome on/off | E |
| Shift + pad (Pattern Set) | assign current pattern | U |

## Engine semantics (audio-engine)

* Notes are relative: MIDI note 60 plays the sample at its original pitch. The pitch knob adds ±63 semitones.
* Amp EG off = one-shot AD (decay 127 = hold to the end of the sample); on = gated ASR.
* Mono1 cuts the previous note, Mono2 glides legato, Poly1 is normal polyphony, and Poly2 retriggers the same note.
* Alt 13-14 and Alt 15-16 choke each other's part.
* Swing delays the odd steps (positive) or the even steps (negative).
* Motion: Smooth interpolates between steps; TrigHold holds the value. Turning a knob overrides its motion until the loop ends.
* The mix bus has 0.4 headroom, master volume 0.8, and a safety limiter before the output.

## How lessons are validated

Each lesson step expects one of these:

* a button press (with or without Shift);
* a knob turn, optionally ending in a value range;
* a state condition (steps set, tempo range, part muted, pattern saved/changed, chain set, motion recorded, touch pad used).

`LessonTest.everyLessonIsSolvableWithPanelInput` solves all 30 lessons with simulated panel input only, i.e. with the same button and knob sequences a user of the hardware would use.
