# ElectribeSim – Benutzerhandbuch (Deutsch)

> **Inoffizieller Simulator.** Nicht von KORG, keine KORG-Firmware, keine KORG-Samples.
> Hinweis: Die Android-App wird auf GitHub Actions gebaut, ist aber noch kaum auf Geräten getestet. Die Web-Version
> ist in einem automatisierten Chromium-Test geprüft (siehe docs/TEST_REPORT.md).

## 1. Start

* Die App startet im **Originalmodus**: Bildschirmfüllend siehst du nur das Gerät im Querformat.
* Die 500 Sounds werden beim Start geladen. Danach ist Pattern 1 aktiv.
* Oben links schaltet **Erweitert ▶** in den erweiterten Modus um, **◀ Original** zurück.

## 2. Bedienung des Geräts auf dem Touchscreen

| Element | Geste |
|---|---|
| Taster, Pads | antippen (gedrückt halten = gedrückt halten, z. B. Shift oder Part Erase) |
| Pads | Anschlagdynamik: Druck (falls vom Display gemeldet), sonst Position – Mitte = laut |
| Drehregler | senkrecht ziehen (hoch = mehr). Empfindlichkeit: Einstellungen |
| Value-Rad | ziehen, eine Rastung pro kurzer Bewegung |
| Touchpad | berühren und bewegen |
| Zoom | mit zwei Fingern auf freier Gerätefläche aufziehen, verschieben mit einem Finger; Doppeltipp auf freie Fläche = zurücksetzen |
| Mehrere Finger | alles gleichzeitig möglich (z. B. Shift halten + Pad) |

Tipp: In den Einstellungen gibt es **Shift einrastend**. Dann schaltet ein Tipp Shift ein, ein zweiter wieder aus.

### Web-Version am Laptop

* Seite in einem **aktuellen Chrome oder Edge** öffnen (Firefox/Safari ungetestet, sehr alte Browserversionen laufen nicht). Beim ersten Mal werden ca. 61 MB geladen.
* Der **Ton startet nach dem ersten Klick** (Vorgabe der Browser).
* Maus: Taster und Pads anklicken, Drehregler mit gedrückter Maustaste senkrecht ziehen.
* Mit einer Maus kann man nur eine Stelle gleichzeitig drücken. Für Shift-Kombinationen deshalb in den
  Einstellungen **Shift einrastend** einschalten. Ein Touchscreen-Laptop kann mehrere Finger gleichzeitig nutzen.
* Projekte und eigene Samples werden im Browser gespeichert (IndexedDB). Löschen der Website-Daten löscht sie.
* Exporte (WAV, MIDI) landen im Download-Ordner. Bei „Stems“ fragt der Browser eventuell, ob mehrere Downloads
  erlaubt sind.

## 3. Grundlagen

* **Parts**: 16 Spuren. Im Trigger-Modus spielt Pad n den Part n und wählt ihn aus. Alternativ: **< Part / Part >** oder **Shift + Pad**.
* **Regler** bearbeiten immer den gewählten Part. Das Display zeigt Parameter, Wert und – wie Firmware 2.0 – mit ▲ den gespeicherten Originalwert.
* **Sample** wählt den Klang: 1–160 Kicks, 161–240 Bässe, 241–330 Drums, 331–430 Synths, 431–500 FX, ab 501 eigene Samples.

## 4. Pattern programmieren

1. **Sequencer** drücken. Die Pads 1–16 sind jetzt die Schritte des gewählten Takts.
2. Part wählen (**Shift + Pad**), Schritte antippen.
3. Taktanzahl: Menü → *Length* oder **Shift + Bar 1–4**. Mit **Bar 1–4** wählst du den angezeigten Takt.
4. **Play** startet, **Stop** stoppt.
5. Tempo: **Shift + Value**, **Tap** mehrmals im Takt oder Menü → *Tempo*.

### Live aufnehmen

**Rec** drücken (blinkt) → **Play**. Pad-Schläge werden auf den nächsten Schritt quantisiert. Reglerbewegungen werden als **Motion Sequence** aufgenommen (max. 24 Spuren).
Löschen: **Part Erase** halten + Pad (Noten des Parts) bzw. + Regler (diese Motion-Spur).
**Shift + Exit** macht den letzten Schritt rückgängig.

## 5. Pad-Modi

| Taste | Pads |
|---|---|
| Trigger | Parts spielen |
| Sequencer | Schritte setzen |
| Keyboard | Tonleiter des Patterns (Menü *Key*, *Scale*); Pad 9–16 eine Oktave höher, < > Oktave |
| Chord | Akkorde der Tonleiter (Menü *Chord Set*) |
| Step Jump | während der Wiedergabe zu Schritt springen |
| Pattern Set | Pad ruft Pattern ab; Shift + Pad speichert aktuelles Pattern auf das Pad |
| Part Mute | Pads schalten Parts stumm; Shift + Part Mute = Solo |

## 6. Klang

* **Filter**: LPF/HPF/BPF-Taste, Filter-, Resonance-, EG-Int-Regler.
* **Modulation**: Typ (72), Depth, Speed; **Shift + MFX Send** = BPM Sync.
* **Amp/EG**: Level, Pan, Attack, Decay/Release; **Amp EG** an = Halten solange gedrückt.
* **Insert Fx**: Typ (38), Edit, **IFX On**.
* **Master Fx**: Taste **Master Fx**, dann auf dem Touchpad spielen; **MFX Hold** hält den Effekt; **MFX Send** bestimmt, welche Parts hineingehen. Typ: Menü → *MFX Type*.
* **Touch Scale / Gate Arp**: Touchpad spielt den gewählten Part in der Tonleiter bzw. als Arpeggio.

## 7. Speichern und Patterns wechseln

* **Write** → mit Value oder < > Ziel wählen → **Write**. Ohne Speichern gehen Änderungen beim Pattern-Wechsel verloren – wie am Original.
* **Value** wechselt das Pattern. Läuft die Wiedergabe, wechselt es am Ende des Patterns (Display „next: P…“).
* **Pattern-Verkettung (FW 2.0)**: Shift + Menu → *Pattern Chain* einschalten, dann im Pattern-Menü *Chain To* und *Chain Repeat* setzen.

## 8. Erweiterter Modus

| Bildschirm | Funktion |
|---|---|
| Mixer | Level, Pan, Cutoff, IFX, MFX Send, Mute, Solo, Pegel aller 16 Parts |
| Samples | Kategorien, Wellenform, Startpunkt, Reverse, Vorhören, auf Part legen, WAV importieren |
| Song | 12 Demo-Songs (Intro → Outro) laden und abspielen |
| Projekte | Projekte speichern/laden/löschen, Demo-Patterns in Slots laden |
| Export | Pattern als WAV (16/24/32 float), Stems je Part, Song als WAV, Pattern als MIDI → *Musik/ElectribeSim* |
| Kick Designer | 54 Presets, 29 Parameter, Zufall, Rendern in einen User-Slot (ab 501) und auf den Part legen |
| Synth | 56 Presets, Modi (Acid, Screech …), Note rendern in einen User-Slot |
| Training | 30 Lektionen; die geforderten Bedienelemente leuchten gelb, falsche Eingaben werden angezeigt |
| MIDI | MIDI-Eingang: Kanal 1–16 = Part 1–16, CC 7 Level, CC 10 Pan, CC 74 Cutoff |
| Einstellungen | Sprache, Pattern Chain, Metronom, Shift einrastend, Haptik, Regler-Empfindlichkeit, 48 Stimmen, Latenz/Puffer |

## 9. Unterschiede zum Original

Kein Audio-Eingang, keine SD-Karte (stattdessen App-Speicher und WAV-Import), kein MIDI-Ausgang. Eigene Namen für Effekt- und Modulationstypen. Alle Abweichungen stehen in docs/HARDWARE_REFERENCE.md und docs/FIRMWARE_REFERENCE.md.
