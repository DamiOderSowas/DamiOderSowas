# ElectribeSim – User guide (English)

> **Unofficial simulator.** Not made by KORG; no KORG firmware, no KORG samples.
> Note: the Android app is built on GitHub Actions but has barely been tested on devices. The web version is
> checked by an automated Chromium test (see docs/TEST_REPORT.md).

## 1. Start

* The app opens in **original mode**: the device fills the landscape screen.
* The 500 sounds are loaded at start-up, then pattern 1 is active.
* **Extended ▶** (top left) switches to extended mode; **◀ Original** switches back.

## 2. Playing the device on a touch screen

| Element | Gesture |
|---|---|
| Buttons, pads | tap; hold to hold (e.g. Shift, Part Erase) |
| Pads | velocity from pressure (if the screen reports it), otherwise from position: the centre is loudest |
| Knobs | drag vertically (up = more); sensitivity in Settings |
| Value dial | drag; one detent per short movement |
| Touch pad | touch and move |
| Zoom | pinch on a free panel area, pan with one finger; double-tap a free area to reset |
| Multitouch | everything can be pressed at the same time (e.g. hold Shift + pad) |

Tip: Settings → **Shift lock** makes Shift latch: tap once for on, again for off.

### Web version on a laptop

* Open the page in a **current Chrome or Edge** (Firefox/Safari untested; very old browser versions do not work). The first visit downloads about 61 MB.
* **Sound starts after the first click** (a browser rule).
* Mouse: click buttons and pads, drag knobs vertically with the button held.
* A mouse presses one spot at a time, so turn on **Shift lock** in Settings for Shift combinations. Touch-screen
  laptops can use several fingers.
* Projects and user samples are stored in the browser (IndexedDB); clearing the site data deletes them.
* Exports (WAV, MIDI) go to the downloads folder. For stems the browser may ask whether to allow multiple downloads.

## 3. Basics

* **Parts**: 16 tracks. In Trigger mode, pad n plays part n and selects it. You can also use **< Part / Part >** or **Shift + pad**.
* **Knobs** always edit the selected part. The LCD shows the parameter and its value, and (as in firmware 2.0) a ▲ for the saved original value.
* **Sample** chooses the sound: 1–160 kicks, 161–240 basses, 241–330 drums, 331–430 synths, 431–500 FX, 501 and up your own samples.

## 4. Programming a pattern

1. Press **Sequencer**. Pads 1–16 are now the steps of the selected bar.
2. Select a part (**Shift + pad**) and tap the steps.
3. Number of bars: Menu → *Length*, or **Shift + Bar 1–4**. **Bar 1–4** selects the bar shown.
4. **Play** starts, **Stop** stops.
5. Tempo: **Shift + Value**, tap **Tap** in time, or Menu → *Tempo*.

### Live recording

Press **Rec** (it blinks), then **Play**. Pad hits are quantised to the nearest step. Knob movements are recorded as **motion sequences** (24 lanes at most).
To erase, hold **Part Erase** and tap a pad (that part's notes) or turn a knob (that motion lane). **Shift + Exit** undoes the last action.

## 5. Pad modes

| Button | Pads |
|---|---|
| Trigger | play parts |
| Sequencer | set steps |
| Keyboard | pattern scale (Menu *Key*, *Scale*); pads 9–16 are an octave higher; < > shift the octave |
| Chord | chords of the scale (Menu *Chord Set*) |
| Step Jump | jump to a step while playing |
| Pattern Set | a pad recalls its pattern; Shift + pad stores the current pattern on that pad |
| Part Mute | pads mute parts; Shift + Part Mute = solo |

## 6. Sound

* **Filter**: LPF/HPF/BPF buttons; Filter, Resonance and EG Int knobs.
* **Modulation**: type (72), Depth, Speed. **Shift + MFX Send** = BPM Sync.
* **Amp/EG**: Level, Pan, Attack, Decay/Release. With **Amp EG** on, the note holds while the pad is held.
* **Insert Fx**: type (38), Edit, **IFX On**.
* **Master Fx**: press **Master Fx**, then play the touch pad. **MFX Hold** keeps the effect after you let go; **MFX Send** chooses which parts feed it. The type is in Menu → *MFX Type*.
* **Touch Scale / Gate Arp**: the touch pad plays the selected part in the scale, or as an arpeggio.

## 7. Saving and switching patterns

* **Write** → choose the destination with Value or < > → **Write**. As on the hardware, unsaved changes are lost when you switch patterns.
* **Value** changes the pattern. While playing, the switch happens at the end of the pattern (the LCD shows "next: P…").
* **Pattern chaining (FW 2.0)**: Shift + Menu → turn on *Pattern Chain*, then set *Chain To* and *Chain Repeat* in the pattern menu.

## 8. Extended mode

| Screen | Function |
|---|---|
| Mixer | level, pan, cutoff, IFX, MFX send, mute, solo and meters for all 16 parts |
| Samples | categories, waveform, start point, reverse, preview, assign to part, WAV import |
| Song | load and play the 12 demo songs (Intro → Outro) |
| Projects | save, load and delete projects; load demo patterns into slots |
| Export | pattern as WAV (16/24/32 float), stems per part, song as WAV, pattern as MIDI → *Music/ElectribeSim* |
| Kick Designer | 54 presets, 29 parameters, random; render into a user slot (501+) and assign it |
| Synth | 56 presets, modes (Acid, Screech …); render a note into a user slot |
| Training | 30 lessons; the controls you need glow yellow and wrong input is flagged |
| MIDI | MIDI input: channel 1–16 = part 1–16, CC 7 level, CC 10 pan, CC 74 cutoff |
| Settings | language, pattern chain, metronome, shift lock, haptics, knob sensitivity, 48 voices, latency/buffer |

## 9. Differences from the hardware

There is no audio input, no SD card (app storage and WAV import instead) and no MIDI out. The effect and modulation types have the simulator's own names. Every deviation is listed in docs/HARDWARE_REFERENCE.md and docs/FIRMWARE_REFERENCE.md.
