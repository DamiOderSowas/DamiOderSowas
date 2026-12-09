package de.electribesim.firmware

import de.electribesim.hardware.ControlId
import de.electribesim.hardware.ControlKind
import de.electribesim.hardware.LedColor
import de.electribesim.hardware.LedState
import kotlin.math.roundToInt

/** What the 16 pads do. Selected with the six mode buttons of the function row. */
enum class PadMode { TRIGGER, SEQUENCER, KEYBOARD, CHORD, STEP_JUMP, PATTERN_SET }

/** Touch pad assignment (mirrors the engine's touch mode). */
enum class TouchMode { MASTER_FX, TOUCH_SCALE, GATE_ARP }

/** Events emitted for the training system and for haptics/tests. */
sealed class FirmwareEvent {
    data class Press(val control: ControlId, val shift: Boolean) : FirmwareEvent()
    data class Knob(val control: ControlId, val param: Param?, val value: Int) : FirmwareEvent()
    data class Touch(val x: Float, val y: Float, val down: Boolean) : FirmwareEvent()
    object StateChanged : FirmwareEvent()
}

/** Content of the dot-matrix display. */
data class LcdContent(
    val header: String,          // top line: pattern number / part / tempo
    val title: String,           // big line
    val value: String,           // value line
    val footer: String = "",     // hint line
    val bar: Float = -1f,        // 0..1 value bar, -1 = none
    val originalMark: Float = -1f, // FW 2.0: position of the saved (original) value, -1 = none
    val blank: Boolean = false,
)

/**
 * The device logic ("firmware") as a state machine. Pure Kotlin, no Android
 * dependencies: the UI forwards raw control input, polls [lcd] and [led] and
 * calls [tick] once per frame.
 *
 * Behaviour marked "(unverified)" follows the published feature list of the
 * electribe sampler but could not be checked against the owner's manual; see
 * docs/FIRMWARE_REFERENCE.md.
 */
class Firmware(
    val project: Project,
    private val engine: EngineBridge,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    // ------------------------------------------------------------------ state
    var powered = true; private set
    var slot = 0; private set
    /** Edit buffer: the pattern currently being played/edited (not saved until Write). */
    var pattern: PatternData = project.patterns[0].copy(); private set
    var part = 0; private set
    var padMode = PadMode.TRIGGER; private set
    var touchMode = TouchMode.MASTER_FX; private set
    var bar = 0; private set
    var shift = false; private set
    var muteMode = false; private set
    var soloMode = false; private set
    var eraseHeld = false; private set
    var recArmed = false; private set
    var recording = false; private set
    var mfxHold = false; private set
    var keyboardOctave = 0; private set
    var masterVolume = 100; private set
    var inputLevel = 64; private set
    var pendingSlot = -1; private set
    var touchCount = 0; private set
    val writtenSlots = LinkedHashSet<Int>()
    var lastPlayedNote = 60; private set
    var dirty = false; private set

    private var undoBuffer: PatternData? = null
    private val padsDown = BooleanArray(16)
    private val padNotes = Array(16) { IntArray(0) }
    private val tapTimes = ArrayList<Long>()

    // menus
    enum class Screen { MAIN, PATTERN_MENU, PART_MENU, GLOBAL_MENU, WRITE }
    var screen = Screen.MAIN; private set
    var menuIndex = 0; private set
    var writeDest = 0; private set

    // parameter popup (shown after a knob turn)
    private var popupParam: Param? = null
    private var popupText: Pair<String, String>? = null
    private var popupUntil = 0L

    private val listeners = ArrayList<(FirmwareEvent) -> Unit>()
    fun addListener(l: (FirmwareEvent) -> Unit) { listeners += l }
    fun removeListener(l: (FirmwareEvent) -> Unit) { listeners -= l }
    private fun emit(e: FirmwareEvent) { listeners.toList().forEach { it(e) } }

    init {
        for (i in 0 until Limits.PATTERNS) engine.loadPattern(i, project.patterns[i])
        engine.selectPattern(0, true)
        sendPatternGlobals()
        engine.setChainEnabled(project.global.patternChain)
        engine.setMasterVolume(masterVolume / 127f)
        engine.setPolyphony(if (project.global.performancePolyphony) Limits.EXT_POLYPHONY else Limits.HW_POLYPHONY)
    }

    // =========================================================== input API

    /** Button / pad pressed. */
    fun press(id: ControlId) {
        if (id == ControlId.POWER) { togglePower(); return }
        if (!powered) return
        val sh = shift
        when (id.kind) {
            ControlKind.PAD -> padDown(id.padIndex, 100)
            else -> buttonDown(id)
        }
        emit(FirmwareEvent.Press(id, sh))
        emit(FirmwareEvent.StateChanged)
    }

    /** Button / pad released. */
    fun release(id: ControlId) {
        if (!powered) return
        when {
            id.kind == ControlKind.PAD -> padUp(id.padIndex)
            id == ControlId.SHIFT -> if (!project.global.shiftLock) shift = false
            id == ControlId.PART_ERASE -> eraseHeld = false
        }
    }

    /** Velocity sensitive pad press (pad velocity setting of the part decides if it is used). */
    fun padPress(index: Int, velocity: Int) {
        if (!powered) return
        val sh = shift
        padDown(index, velocity.coerceIn(1, 127))
        emit(FirmwareEvent.Press(ControlId.pad(index), sh))
        emit(FirmwareEvent.StateChanged)
    }

    fun press(key: String) = press(ControlId.fromKey(key) ?: error("unknown control $key"))
    fun release(key: String) = release(ControlId.fromKey(key) ?: error("unknown control $key"))

    /** Click = press + release. */
    fun tap(id: ControlId) { press(id); release(id) }

    /** Knob / encoder turned by [delta] parameter units (encoder: detents). */
    fun turn(id: ControlId, delta: Int) {
        if (!powered || delta == 0) return
        when (id) {
            ControlId.VALUE -> valueDial(delta)
            ControlId.VOLUME -> {
                masterVolume = (masterVolume + delta).coerceIn(0, 127)
                engine.setMasterVolume(masterVolume / 127f)
                popup("Master Volume", "$masterVolume", masterVolume / 127f)
            }
            ControlId.INPUT_LEVEL -> {
                inputLevel = (inputLevel + delta).coerceIn(0, 127)
                popup("Input Level", "$inputLevel (no audio input)", inputLevel / 127f)
            }
            else -> {
                val p = knobParam(id) ?: return
                if (eraseHeld) { eraseMotion(p); emit(FirmwareEvent.Knob(id, p, pattern.parts[part][p])); return }
                val v = if (p == Param.REVERSE) (if (delta > 0) 1 else 0) else pattern.parts[part][p] + delta
                setPartParam(p, v, recordMotion = true)
                emit(FirmwareEvent.Knob(id, p, pattern.parts[part][p]))
                emit(FirmwareEvent.StateChanged)
                return
            }
        }
        emit(FirmwareEvent.Knob(id, null, 0))
        emit(FirmwareEvent.StateChanged)
    }

    fun turn(key: String, delta: Int) = turn(ControlId.fromKey(key) ?: error("unknown control $key"), delta)

    /** Touch pad, x/y normalized 0..1 (y = 1 at the top). */
    fun touch(x: Float, y: Float, down: Boolean) {
        if (!powered) return
        val cx = x.coerceIn(0f, 1f); val cy = y.coerceIn(0f, 1f)
        when (touchMode) {
            TouchMode.MASTER_FX -> engine.mfxTouch(cx, cy, down)
            TouchMode.TOUCH_SCALE, TouchMode.GATE_ARP -> engine.touchKey(part, cx, cy, down)
        }
        if (down) touchCount++
        if (down && recording && touchMode == TouchMode.TOUCH_SCALE) recordNote(touchScaleNote(cx), (cy * 126 + 1).roundToInt())
        emit(FirmwareEvent.Touch(cx, cy, down))
        emit(FirmwareEvent.StateChanged)
    }

    /** Call once per UI frame: tracks pattern switches done by the engine. */
    fun tick() {
        if (!powered) return
        if (pendingSlot >= 0 && (!engine.isPlaying() || engine.currentPattern() == pendingSlot)) finishPatternSwitch()
        else if (pendingSlot < 0 && engine.isPlaying() && engine.currentPattern() != slot) {
            // pattern chain advanced by the engine
            val s = engine.currentPattern()
            if (s in 0 until Limits.PATTERNS) { engine.loadPattern(slot, project.patterns[slot]); slot = s; pattern = project.patterns[s].copy(); dirty = false; emit(FirmwareEvent.StateChanged) }
        }
    }

    // ======================================================== buttons

    private fun buttonDown(id: ControlId) {
        when (id) {
            ControlId.SHIFT -> shift = if (project.global.shiftLock) !shift else true
            ControlId.PLAY -> play()
            ControlId.STOP -> stop()
            ControlId.REC -> rec()
            ControlId.TAP -> if (shift) toggleMetronome() else tapTempo()
            ControlId.WRITE -> write()
            ControlId.EXIT -> if (shift) undo() else exit()
            ControlId.MENU_ENTER -> menuEnter()
            ControlId.LEFT -> cursor(-1)
            ControlId.RIGHT -> cursor(+1)
            ControlId.PART_PREV -> selectPart((part + 15) % 16)
            ControlId.PART_NEXT -> selectPart((part + 1) % 16)
            ControlId.PART_MUTE -> if (shift) { soloMode = !soloMode; muteMode = false } else { muteMode = !muteMode; soloMode = false }
            ControlId.PART_ERASE -> { eraseHeld = true; if (shift) eraseAllMotionOfPart() }
            ControlId.TRIGGER -> setPadMode(PadMode.TRIGGER)
            ControlId.SEQUENCER -> setPadMode(PadMode.SEQUENCER)
            ControlId.KEYBOARD -> setPadMode(PadMode.KEYBOARD)
            ControlId.CHORD -> setPadMode(PadMode.CHORD)
            ControlId.STEP_JUMP -> setPadMode(PadMode.STEP_JUMP)
            ControlId.PATTERN_SET -> setPadMode(PadMode.PATTERN_SET)
            ControlId.BAR1, ControlId.BAR2, ControlId.BAR3, ControlId.BAR4 -> selectBar(id.ordinal - ControlId.BAR1.ordinal)
            ControlId.LPF -> setPartParam(Param.FILTER_TYPE, 0)
            ControlId.HPF -> setPartParam(Param.FILTER_TYPE, 1)
            ControlId.BPF -> setPartParam(Param.FILTER_TYPE, 2)
            // Shift + MFX Send = BPM Sync of the modulation (unverified shortcut; also in the part menu)
            ControlId.MFX_SEND -> if (shift) setPartParam(Param.BPM_SYNC, 1 - pattern.parts[part][Param.BPM_SYNC])
                else setPartParam(Param.MFX_SEND, 1 - pattern.parts[part][Param.MFX_SEND])
            ControlId.AMP_EG -> setPartParam(Param.AMP_EG, 1 - pattern.parts[part][Param.AMP_EG], recordMotion = true)
            ControlId.IFX_ON -> setPartParam(Param.IFX_ON, 1 - pattern.parts[part][Param.IFX_ON], recordMotion = true)
            ControlId.MASTER_FX -> setTouchMode(TouchMode.MASTER_FX)
            ControlId.TOUCH_SCALE -> setTouchMode(TouchMode.TOUCH_SCALE)
            ControlId.GATE_ARP -> setTouchMode(TouchMode.GATE_ARP)
            ControlId.MFX_HOLD -> { mfxHold = !mfxHold; pattern.mfxHold = mfxHold; engine.setMfxHold(mfxHold); dirty = true }
            else -> Unit
        }
    }

    private fun togglePower() {
        powered = !powered
        if (!powered) { engine.stop(); engine.allNotesOff(); recording = false; recArmed = false; screen = Screen.MAIN }
        emit(FirmwareEvent.Press(ControlId.POWER, shift))
        emit(FirmwareEvent.StateChanged)
    }

    private fun play() {
        if (engine.isPlaying()) {
            // Play while playing restarts the pattern from step 1 (unverified)
            engine.stop(); engine.play()
        } else {
            engine.play()
        }
        if (recArmed) { snapshot(); recording = true; recArmed = false }
    }

    private fun stop() {
        if (!engine.isPlaying()) engine.allNotesOff()
        engine.stop()
        recording = false; recArmed = false
        if (pendingSlot >= 0) finishPatternSwitch()
    }

    private fun rec() {
        if (recording) { recording = false; return }
        if (engine.isPlaying()) { snapshot(); recording = true } else recArmed = !recArmed
    }

    private fun tapTempo() {
        val now = clock()
        if (tapTimes.isNotEmpty() && now - tapTimes.last() > 2000) tapTimes.clear()
        tapTimes += now
        while (tapTimes.size > 5) tapTimes.removeAt(0)
        if (tapTimes.size >= 2) {
            val avg = (tapTimes.last() - tapTimes.first()).toDouble() / (tapTimes.size - 1)
            setTempo(60000.0 / avg)
        }
        popup("Tap Tempo", "%.1f BPM".format(pattern.tempo), -1f)
    }

    private fun toggleMetronome() {
        project.global.metronome = !project.global.metronome
        popup("Metronome", if (project.global.metronome) "On" else "Off", -1f)
    }

    fun setTempo(bpm: Double) {
        pattern.tempo = (Math.round(bpm.coerceIn(20.0, 300.0) * 10) / 10.0)
        engine.setTempo(pattern.tempo)
        dirty = true
    }

    private fun setPadMode(m: PadMode) {
        padMode = m
        muteMode = false; soloMode = false
    }

    private fun setTouchMode(m: TouchMode) {
        touchMode = m
        engine.setTouchMode(m.ordinal)
    }

    private fun selectBar(b: Int) {
        if (shift) {
            // Shift + bar: set pattern length (unverified shortcut; the menu also offers Length)
            setPatternField(PatternField.LENGTH, b + 1)
        }
        bar = b.coerceAtMost(pattern.length - 1)
    }

    fun selectPart(p: Int) {
        part = p.coerceIn(0, 15)
        popupParam = null
    }

    // ======================================================== pads

    private fun padDown(i: Int, velocity: Int) {
        if (i !in 0..15) return
        padsDown[i] = true
        val vel = if (pattern.parts[part][Param.PAD_VELOCITY] == 1) velocity else 100
        when {
            eraseHeld -> erasePart(i)
            soloMode -> { engine.setSolo(i); pattern.muteMask = (0xFFFF and (1 shl i).inv()); syncMutes() }
            muteMode -> { pattern.muteMask = pattern.muteMask xor (1 shl i); syncMutes() }
            else -> when (padMode) {
                PadMode.TRIGGER -> {
                    selectPart(i)
                    if (!shift) {
                        val n = 60
                        engine.noteOn(i, n, vel); padNotes[i] = intArrayOf(n)
                        if (recording) recordNote(n, vel)
                    }
                }
                PadMode.SEQUENCER -> if (shift) selectPart(i) else toggleStep(bar * 16 + i)
                PadMode.KEYBOARD -> {
                    val n = keyboardNote(i)
                    lastPlayedNote = n
                    engine.noteOn(part, n, vel); padNotes[i] = intArrayOf(n)
                    if (recording) recordNote(n, vel)
                }
                PadMode.CHORD -> {
                    val ns = chordNotes(i)
                    ns.forEach { engine.noteOn(part, it, vel) }
                    padNotes[i] = ns
                    if (recording) recordChord(ns, vel)
                }
                PadMode.STEP_JUMP -> {
                    val s = bar * 16 + i
                    if (s < pattern.totalSteps) engine.jumpToStep(s)
                }
                PadMode.PATTERN_SET -> if (shift) {
                    project.patternSet[i] = slot
                    popup("Pattern Set", "Pad ${i + 1} = P%03d".format(slot + 1), -1f)
                } else selectPattern(project.patternSet[i])
            }
        }
    }

    private fun padUp(i: Int) {
        if (i !in 0..15) return
        padsDown[i] = false
        val ns = padNotes[i]
        if (ns.isNotEmpty()) {
            val target = if (padMode == PadMode.TRIGGER) i else part
            ns.forEach { engine.noteOff(target, it) }
            padNotes[i] = IntArray(0)
        }
    }

    fun keyboardNote(pad: Int): Int {
        val scale = if (pattern.parts[part][Param.SCALE_MODE] == 1) Tables.SCALES[pattern.scale] else Tables.SCALES[0]
        val deg = pad % 8
        val oct = pad / 8 + keyboardOctave + deg / scale.size
        return (60 + pattern.key + scale[deg % scale.size] + 12 * oct).coerceIn(0, 127)
    }

    fun chordNotes(pad: Int): IntArray {
        val scale = Tables.SCALES[pattern.scale].let { if (it.size < 3) Tables.SCALES[6] else it }
        val root = pad % 8
        fun deg(d: Int) = 60 + pattern.key + scale[d % scale.size] + 12 * (d / scale.size + pad / 8 + keyboardOctave)
        val degrees = when (pattern.chordSet) {
            1 -> intArrayOf(root, root + 2, root + 4)                // triad
            2 -> intArrayOf(root, root + 2, root + 4, root + 6)      // seventh
            3 -> intArrayOf(root, root + 4)                          // fifth (power)
            4 -> intArrayOf(root, root + 3, root + 4)                // sus4-like
            else -> intArrayOf(root, root + 2, root + 4, root + 7)   // triad + octave
        }
        return degrees.map { deg(it).coerceIn(0, 127) }.toIntArray()
    }

    fun touchScaleNote(x: Float): Int {
        val scale = Tables.SCALES[pattern.scale]
        val idx = (x * (scale.size * 2)).toInt().coerceIn(0, scale.size * 2 - 1)
        return 48 + pattern.key + scale[idx % scale.size] + 12 * (idx / scale.size)
    }

    private fun toggleStep(s: Int) {
        if (s >= pattern.totalSteps) return
        val st = pattern.parts[part].steps[s]
        if (st.on) st.clear() else {
            st.on = true
            st.notes = if (lastPlayedNote != 60) intArrayOf(lastPlayedNote) else IntArray(0)
            st.velocity = 100; st.gate = 72
        }
        engine.setStep(part, s, st)
        dirty = true
    }

    private fun currentRecordStep(): Int {
        val total = pattern.totalSteps
        val s = engine.currentStep() + if (engine.stepFraction() >= 0.5f) 1 else 0
        return ((s % total) + total) % total
    }

    private fun recordNote(note: Int, vel: Int) = recordChord(intArrayOf(note), vel)

    private fun recordChord(notes: IntArray, vel: Int) {
        if (!engine.isPlaying()) return
        val target = part
        val s = currentRecordStep()
        val st = pattern.parts[target].steps[s]
        st.on = true
        st.notes = if (notes.size == 1 && notes[0] == 60) IntArray(0) else notes.take(4).toIntArray()
        st.velocity = vel; st.gate = 72
        engine.setStep(target, s, st)
        dirty = true
    }

    private fun erasePart(i: Int) {
        snapshot()
        val p = pattern.parts[i]
        for (s in 0 until Limits.MAX_STEPS) if (p.steps[s].on) { p.steps[s].clear(); engine.setStep(i, s, p.steps[s]) }
        popup("Part Erase", "Part ${i + 1} cleared", -1f)
        dirty = true
    }

    private fun syncMutes() {
        for (i in 0 until 16) engine.setMute(i, pattern.isMuted(i))
        engine.setPatternValue(PatternField.MUTEMASK, pattern.muteMask)
        dirty = true
    }

    fun isMuted(p: Int) = pattern.isMuted(p)

    // ======================================================== knobs / params

    fun knobParam(id: ControlId): Param? = when (id) {
        ControlId.SAMPLE -> Param.SAMPLE
        ControlId.PITCH_GLIDE -> if (shift) Param.GLIDE else Param.PITCH
        ControlId.OSC_EDIT -> if (shift) Param.REVERSE else Param.START
        ControlId.FILTER -> Param.CUTOFF
        ControlId.RESONANCE -> Param.RESONANCE
        ControlId.EG_INT -> Param.EG_INT
        ControlId.MODULATION -> Param.MOD_TYPE
        ControlId.DEPTH -> Param.MOD_DEPTH
        ControlId.SPEED -> Param.MOD_SPEED
        ControlId.LEVEL -> Param.LEVEL
        ControlId.PAN -> Param.PAN
        ControlId.ATTACK -> Param.ATTACK
        ControlId.DECAY_RELEASE -> Param.DECAY
        ControlId.INSERT_FX -> Param.IFX_TYPE
        ControlId.IFX_EDIT -> Param.IFX_EDIT
        else -> null
    }

    fun setPartParam(p: Param, value: Int, recordMotion: Boolean = false) {
        val pd = pattern.parts[part]
        pd[p] = value
        val v = pd[p]
        engine.setParam(part, p, v)
        dirty = true
        if (recordMotion && recording && engine.isPlaying() && p.motion && pd[Param.MOTION_SEQ] != 0) writeMotion(p, v)
        val saved = project.patterns[slot].parts[part][p]
        popupParam = p
        popupText = p.label to formatParam(p, v)
        popupBar = (v - p.min).toFloat() / (p.max - p.min)
        popupOrig = (saved - p.min).toFloat() / (p.max - p.min)
        popupUntil = clock() + 1500
    }

    /** Extended mode (mixer): change a parameter of any part without changing the selection. */
    fun setParamOf(p: Int, param: Param, value: Int) {
        val keep = part
        part = p.coerceIn(0, 15)
        setPartParam(param, value)
        part = keep
    }

    /** Extended mode: mute / solo from the mixer. */
    fun setMuted(p: Int, muted: Boolean) {
        pattern.muteMask = if (muted) pattern.muteMask or (1 shl p) else pattern.muteMask and (1 shl p).inv()
        syncMutes()
    }

    /** Store a pattern into a slot (project manager / demo loader). Loads it if it is the current slot. */
    fun storePattern(s: Int, pd: PatternData) {
        project.patterns[s] = pd.copy()
        if (s == slot) {
            pattern = pd.copy()
            engine.loadPattern(s, pattern)
            sendPatternGlobals()
            dirty = false; undoBuffer = null
        } else engine.loadPattern(s, project.patterns[s])
        emit(FirmwareEvent.StateChanged)
    }

    /** Rename the edit buffer (extended mode; the hardware uses the menu with the value dial). */
    fun renamePattern(name: String) { pattern.name = name.take(19); dirty = true }

    /** Normalised position (0..1) of a knob for drawing, -1 for endless encoders. */
    fun knobPosition(id: ControlId): Float = when (id) {
        ControlId.VOLUME -> masterVolume / 127f
        ControlId.INPUT_LEVEL -> inputLevel / 127f
        ControlId.VALUE -> -1f
        else -> knobParam(id)?.let { p -> (pattern.parts[part][p] - p.min).toFloat() / (p.max - p.min) } ?: 0f
    }

    private var popupBar = -1f
    private var popupOrig = -1f

    private fun popup(title: String, value: String, bar: Float) {
        popupParam = null
        popupText = title to value
        popupBar = bar; popupOrig = -1f
        popupUntil = clock() + 1500
    }

    private fun writeMotion(p: Param, v: Int) {
        var lane = pattern.motion.firstOrNull { it.part == part && it.param == p }
        if (lane == null) {
            if (pattern.motion.size >= Limits.MOTION_LANES) { popup("Motion Seq", "Full (24)", -1f); return }
            lane = MotionLane(part, p, pattern.parts[part][Param.MOTION_SEQ] == 1)
            pattern.motion += lane
        }
        val s = engine.currentStep().coerceIn(0, Limits.MAX_STEPS - 1)
        lane.values[s] = v
        engine.setMotion(pattern.motion.indexOf(lane), part, p, s, v)
    }

    private fun eraseMotion(p: Param) {
        if (pattern.motion.removeAll { it.part == part && it.param == p }) {
            engine.clearMotion(part, p)
            popup("Motion Erase", p.label, -1f)
            dirty = true
        }
    }

    private fun eraseAllMotionOfPart() {
        snapshot()
        if (pattern.motion.removeAll { it.part == part }) { engine.clearMotion(part, null); dirty = true }
        popup("Motion Erase", "Part ${part + 1}", -1f)
    }

    fun formatParam(p: Param, v: Int): String = when (p) {
        Param.SAMPLE -> "%03d".format(v)
        Param.FILTER_TYPE -> Param.FILTER_NAMES[v]
        Param.MOD_TYPE -> Tables.MOD_NAMES.getOrElse(v - 1) { "$v" }
        Param.IFX_TYPE -> Tables.IFX_NAMES.getOrElse(v - 1) { "$v" }
        Param.VOICE_ASSIGN -> Param.VOICE_NAMES[v]
        Param.MOTION_SEQ -> Param.MOTION_NAMES[v]
        Param.REVERSE, Param.BPM_SYNC, Param.AMP_EG, Param.IFX_ON, Param.MFX_SEND, Param.PAD_VELOCITY, Param.SCALE_MODE ->
            if (v == 1) "On" else "Off"
        Param.PRIORITY -> if (v == 1) "High" else "Normal"
        Param.PAN -> when { v == 0 -> "Center"; v < 0 -> "L${-v}"; else -> "R$v" }
        Param.PITCH, Param.EG_INT -> if (v > 0) "+$v" else "$v"
        else -> "$v"
    }

    // ======================================================== patterns

    private fun valueDial(delta: Int) {
        when (screen) {
            Screen.MAIN -> if (shift) setTempo(pattern.tempo + delta) else selectPattern((slot + delta).coerceIn(0, Limits.PATTERNS - 1).let { if (pendingSlot >= 0) (pendingSlot + delta).coerceIn(0, Limits.PATTERNS - 1) else it })
            Screen.WRITE -> writeDest = (writeDest + delta).coerceIn(0, Limits.PATTERNS - 1)
            Screen.PATTERN_MENU, Screen.PART_MENU, Screen.GLOBAL_MENU -> menuItems()[menuIndex].change(delta)
        }
    }

    /** Select a pattern slot. While playing the switch happens at the end of the running pattern. */
    fun selectPattern(s: Int) {
        if (s == slot && pendingSlot < 0) return
        if (engine.isPlaying()) {
            pendingSlot = s
            engine.loadPattern(s, project.patterns[s])
            engine.selectPattern(s, false)
        } else {
            pendingSlot = s
            finishPatternSwitch()
        }
    }

    private fun finishPatternSwitch() {
        val s = pendingSlot
        pendingSlot = -1
        if (s < 0 || s == slot) return
        // unsaved edits of the old pattern are discarded (as on the hardware)
        engine.loadPattern(slot, project.patterns[slot])
        slot = s
        pattern = project.patterns[s].copy()
        engine.loadPattern(s, pattern)
        if (!engine.isPlaying()) engine.selectPattern(s, true)
        sendPatternGlobals()
        bar = 0; dirty = false; undoBuffer = null
        mfxHold = pattern.mfxHold
        emit(FirmwareEvent.StateChanged)
    }

    private fun sendPatternGlobals() {
        engine.setTempo(pattern.tempo)
        engine.setMfxType(pattern.mfxType)
        engine.setMfxHold(pattern.mfxHold)
        for (i in 0 until 16) engine.setMute(i, pattern.isMuted(i))
    }

    private fun setPatternField(f: PatternField, v: Int) {
        when (f) {
            PatternField.SWING -> pattern.swing = v.coerceIn(-48, 48)
            PatternField.LENGTH -> pattern.length = v.coerceIn(1, 4)
            PatternField.BEAT -> pattern.beat = v.coerceIn(0, 3)
            PatternField.KEY -> pattern.key = ((v % 12) + 12) % 12
            PatternField.SCALE -> pattern.scale = v.coerceIn(0, Tables.SCALE_NAMES.size - 1)
            PatternField.CHORDSET -> pattern.chordSet = v.coerceIn(1, 5)
            PatternField.GATEARP -> pattern.gateArp = v.coerceIn(1, 50)
            PatternField.MFXTYPE -> { pattern.mfxType = v.coerceIn(1, 32); engine.setMfxType(pattern.mfxType) }
            PatternField.ALT1314 -> pattern.alt1314 = v != 0
            PatternField.ALT1516 -> pattern.alt1516 = v != 0
            PatternField.GROOVE_TYPE -> pattern.grooveType = v.coerceIn(0, 24)
            PatternField.GROOVE_DEPTH -> pattern.grooveDepth = v.coerceIn(0, 127)
            PatternField.CHAIN_TO -> pattern.chainTo = v.coerceIn(-1, Limits.PATTERNS - 1)
            PatternField.CHAIN_REPEAT -> pattern.chainRepeat = v.coerceIn(1, 64)
            PatternField.MUTEMASK -> pattern.muteMask = v and 0xFFFF
        }
        val sent = when (f) {
            PatternField.SWING -> pattern.swing; PatternField.LENGTH -> pattern.length; PatternField.BEAT -> pattern.beat
            PatternField.KEY -> pattern.key; PatternField.SCALE -> pattern.scale; PatternField.CHORDSET -> pattern.chordSet
            PatternField.GATEARP -> pattern.gateArp; PatternField.MFXTYPE -> pattern.mfxType
            PatternField.ALT1314 -> if (pattern.alt1314) 1 else 0; PatternField.ALT1516 -> if (pattern.alt1516) 1 else 0
            PatternField.GROOVE_TYPE -> pattern.grooveType; PatternField.GROOVE_DEPTH -> pattern.grooveDepth
            PatternField.CHAIN_TO -> pattern.chainTo; PatternField.CHAIN_REPEAT -> pattern.chainRepeat
            PatternField.MUTEMASK -> pattern.muteMask
        }
        engine.setPatternValue(f, sent)
        if (bar >= pattern.length) bar = pattern.length - 1
        dirty = true
    }

    private fun write() {
        if (screen == Screen.WRITE) {
            val d = writeDest
            project.patterns[d] = pattern.copy()
            writtenSlots += d
            if (d != slot) {
                engine.loadPattern(slot, project.patterns[slot])
                slot = d
                engine.loadPattern(d, pattern)
                engine.selectPattern(d, !engine.isPlaying())
            }
            dirty = false
            screen = Screen.MAIN
            popup("Write", "Saved to P%03d".format(d + 1), -1f)
        } else {
            writeDest = slot
            screen = Screen.WRITE
        }
    }

    private fun snapshot() { undoBuffer = pattern.copy() }

    /** One level undo (FW 2.0). Undo again = redo. */
    fun undo() {
        val u = undoBuffer ?: run { popup("Undo", "Nothing to undo", -1f); return }
        undoBuffer = pattern.copy()
        pattern = u
        engine.loadPattern(slot, pattern)
        sendPatternGlobals()
        dirty = true
        popup("Undo", "Done", -1f)
    }

    private fun exit() {
        when (screen) {
            Screen.MAIN -> { popupUntil = 0; muteMode = false; soloMode = false }
            else -> screen = Screen.MAIN
        }
    }

    // ======================================================== menus

    inner class MenuItem(val label: String, val get: () -> String, val change: (Int) -> Unit)

    private fun menuEnter() {
        screen = when (screen) {
            Screen.MAIN -> { menuIndex = 0; if (shift) Screen.GLOBAL_MENU else Screen.PATTERN_MENU }
            Screen.PATTERN_MENU -> { menuIndex = 0; Screen.PART_MENU }
            Screen.WRITE -> { write(); return }
            else -> Screen.MAIN
        }
    }

    private fun cursor(d: Int) {
        when (screen) {
            Screen.MAIN -> if (padMode == PadMode.KEYBOARD || padMode == PadMode.CHORD) keyboardOctave = (keyboardOctave + d).coerceIn(-3, 3)
            Screen.WRITE -> writeDest = (writeDest + d).coerceIn(0, Limits.PATTERNS - 1)
            else -> { val n = menuItems().size; menuIndex = (menuIndex + d + n) % n }
        }
    }

    private fun boolItem(label: String, get: () -> Boolean, set: (Boolean) -> Unit) =
        MenuItem(label, { if (get()) "On" else "Off" }, { d -> set(d > 0) })

    private fun fieldItem(label: String, f: PatternField, get: () -> Int, fmt: (Int) -> String = { "$it" }) =
        MenuItem(label, { fmt(get()) }, { d -> setPatternField(f, get() + d) })

    private fun partItem(p: Param) = MenuItem(p.label, { formatParam(p, pattern.parts[part][p]) }, { d -> setPartParam(p, pattern.parts[part][p] + d) })

    fun menuItems(): List<MenuItem> = when (screen) {
        Screen.PATTERN_MENU -> listOf(
            MenuItem("Tempo", { "%.1f".format(pattern.tempo) }, { d -> setTempo(pattern.tempo + d) }),
            fieldItem("Swing", PatternField.SWING, { pattern.swing }),
            fieldItem("Length", PatternField.LENGTH, { pattern.length }),
            fieldItem("Beat", PatternField.BEAT, { pattern.beat }, { PatternData.BEATS[it] }),
            fieldItem("Key", PatternField.KEY, { pattern.key }, { Tables.KEY_NAMES[it] }),
            fieldItem("Scale", PatternField.SCALE, { pattern.scale }, { Tables.SCALE_NAMES[it] }),
            fieldItem("Chord Set", PatternField.CHORDSET, { pattern.chordSet }),
            fieldItem("Gate Arp", PatternField.GATEARP, { pattern.gateArp }, { Tables.GATE_ARP_NAMES[it - 1] }),
            fieldItem("MFX Type", PatternField.MFXTYPE, { pattern.mfxType }, { Tables.MFX_NAMES[it - 1] }),
            fieldItem("Groove Type", PatternField.GROOVE_TYPE, { pattern.grooveType }),
            fieldItem("Groove Depth", PatternField.GROOVE_DEPTH, { pattern.grooveDepth }),
            fieldItem("Alt 13-14", PatternField.ALT1314, { if (pattern.alt1314) 1 else 0 }, { if (it == 1) "On" else "Off" }),
            fieldItem("Alt 15-16", PatternField.ALT1516, { if (pattern.alt1516) 1 else 0 }, { if (it == 1) "On" else "Off" }),
            fieldItem("Chain To", PatternField.CHAIN_TO, { pattern.chainTo }, { if (it < 0) "Off" else "P%03d".format(it + 1) }),
            fieldItem("Chain Repeat", PatternField.CHAIN_REPEAT, { pattern.chainRepeat }),
        )
        Screen.PART_MENU -> listOf(Param.VOICE_ASSIGN, Param.MOTION_SEQ, Param.PRIORITY, Param.BPM_SYNC, Param.MFX_SEND, Param.PAD_VELOCITY,
            Param.SCALE_MODE, Param.GLIDE, Param.REVERSE, Param.START).map { partItem(it) }
        Screen.GLOBAL_MENU -> listOf(
            boolItem("Pattern Chain", { project.global.patternChain }) { project.global.patternChain = it; engine.setChainEnabled(it) },
            boolItem("Metronome", { project.global.metronome }) { project.global.metronome = it },
            boolItem("Shift Lock", { project.global.shiftLock }) { project.global.shiftLock = it },
            boolItem("48 Voices", { project.global.performancePolyphony }) {
                project.global.performancePolyphony = it
                engine.setPolyphony(if (it) Limits.EXT_POLYPHONY else Limits.HW_POLYPHONY)
            },
        )
        else -> emptyList()
    }

    // ======================================================== output

    fun lcd(): LcdContent {
        if (!powered) return LcdContent("", "", "", blank = true)
        val header = "P%03d%s  Part%02d  %5.1f".format(slot + 1, if (dirty) "*" else " ", part + 1, pattern.tempo)
        return when (screen) {
            Screen.WRITE -> LcdContent("WRITE", "P%03d".format(writeDest + 1), project.patterns[writeDest].name, "Write = OK  Exit = Cancel")
            Screen.PATTERN_MENU, Screen.PART_MENU, Screen.GLOBAL_MENU -> {
                val items = menuItems(); val it = items[menuIndex]
                val title = when (screen) { Screen.PATTERN_MENU -> "PATTERN"; Screen.PART_MENU -> "PART ${part + 1}"; else -> "GLOBAL" }
                LcdContent("$title ${menuIndex + 1}/${items.size}", it.label, it.get(), "< > Select  Value = Edit")
            }
            Screen.MAIN -> {
                val pt = popupText
                if (pt != null && clock() < popupUntil) LcdContent(header, pt.first, pt.second, bar = popupBar, originalMark = popupOrig)
                else {
                    val pending = if (pendingSlot >= 0) "next: P%03d".format(pendingSlot + 1) else modeLine()
                    LcdContent(header, pattern.name, pending, "%03d %s".format(pattern.parts[part][Param.SAMPLE], sampleName(pattern.parts[part][Param.SAMPLE])))
                }
            }
        }
    }

    /** Sample names, provided by the app from the soundbank index. */
    var sampleName: (Int) -> String = { "" }

    private fun modeLine(): String = when {
        muteMode -> "PART MUTE"
        soloMode -> "PART SOLO"
        eraseHeld -> "PART ERASE"
        recording -> "REC"
        recArmed -> "REC STANDBY"
        else -> padMode.name.replace('_', ' ')
    }

    fun led(id: ControlId): LedState {
        if (!powered) return LedState.OFF
        val playing = engine.isPlaying()
        val step = engine.currentStep()
        val pd = pattern.parts[part]
        fun on(b: Boolean) = if (b) LedState.RED else LedState.OFF
        return when (id) {
            ControlId.PLAY -> if (playing) LedState(LedColor.BLUE) else LedState.OFF
            ControlId.REC -> when { recording -> LedState.RED; recArmed -> LedState.RED_BLINK; else -> LedState.OFF }
            ControlId.SHIFT -> on(shift)
            ControlId.TAP -> if (playing && step % 4 == 0) LedState.RED else LedState.OFF
            ControlId.WRITE -> if (screen == Screen.WRITE) LedState.RED_BLINK else on(dirty)
            ControlId.PART_MUTE -> if (soloMode) LedState.RED_BLINK else on(muteMode)
            ControlId.PART_ERASE -> on(eraseHeld)
            ControlId.TRIGGER -> on(padMode == PadMode.TRIGGER)
            ControlId.SEQUENCER -> on(padMode == PadMode.SEQUENCER)
            ControlId.KEYBOARD -> on(padMode == PadMode.KEYBOARD)
            ControlId.CHORD -> on(padMode == PadMode.CHORD)
            ControlId.STEP_JUMP -> on(padMode == PadMode.STEP_JUMP)
            ControlId.PATTERN_SET -> on(padMode == PadMode.PATTERN_SET)
            ControlId.LPF -> on(pd[Param.FILTER_TYPE] == 0)
            ControlId.HPF -> on(pd[Param.FILTER_TYPE] == 1)
            ControlId.BPF -> on(pd[Param.FILTER_TYPE] == 2)
            ControlId.MFX_SEND -> on(pd[Param.MFX_SEND] == 1)
            ControlId.AMP_EG -> on(pd[Param.AMP_EG] == 1)
            ControlId.IFX_ON -> on(pd[Param.IFX_ON] == 1)
            ControlId.MASTER_FX -> on(touchMode == TouchMode.MASTER_FX)
            ControlId.TOUCH_SCALE -> on(touchMode == TouchMode.TOUCH_SCALE)
            ControlId.GATE_ARP -> on(touchMode == TouchMode.GATE_ARP)
            ControlId.MFX_HOLD -> on(mfxHold)
            ControlId.BAR1, ControlId.BAR2, ControlId.BAR3, ControlId.BAR4 -> {
                val b = id.ordinal - ControlId.BAR1.ordinal
                when {
                    b >= pattern.length -> LedState.OFF
                    playing && step / 16 == b -> LedState(LedColor.BLUE)
                    b == bar -> LedState.RED
                    else -> LedState.DIM_RED
                }
            }
            else -> if (id.kind == ControlKind.PAD) padLed(id.padIndex, playing, step) else LedState.OFF
        }
    }

    private fun padLed(i: Int, playing: Boolean, step: Int): LedState {
        if (padsDown[i]) return LedState(LedColor.WHITE)
        if (muteMode || soloMode) return if (pattern.isMuted(i)) LedState.OFF else LedState.RED
        return when (padMode) {
            PadMode.SEQUENCER, PadMode.STEP_JUMP -> {
                val s = bar * 16 + i
                when {
                    s >= pattern.totalSteps -> LedState.OFF
                    playing && step == s -> LedState(LedColor.BLUE)
                    padMode == PadMode.SEQUENCER && pattern.parts[part].steps[s].on -> LedState.RED
                    else -> LedState.OFF
                }
            }
            PadMode.TRIGGER -> when {
                i == part -> LedState.PURPLE
                pattern.isMuted(i) -> LedState.OFF
                playing && engine.partTriggerCount(i) % 2 == 1 -> LedState.RED
                pattern.parts[i].hasSteps() -> LedState.DIM_RED
                else -> LedState.OFF
            }
            PadMode.KEYBOARD, PadMode.CHORD -> if (i % 8 == 0) LedState.DIM_RED else LedState.OFF
            PadMode.PATTERN_SET -> if (project.patternSet[i] == slot) LedState.RED else LedState.DIM_RED
        }
    }

    /** Value shown by the bar LED strip (current bar of playback, 0..3, -1 stopped). */
    fun playingBar(): Int = if (engine.isPlaying()) engine.currentStep() / 16 else -1
}
