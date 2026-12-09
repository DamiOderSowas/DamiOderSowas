package de.electribesim.hardware

/**
 * Every physical control of the electribe sampler front panel.
 *
 * The [key] strings are used in lessons (assets/lessons/lessons.json),
 * tests and documentation (docs/HARDWARE_REFERENCE.md).
 */
enum class ControlKind { BUTTON, KNOB, ENCODER, PAD, TOUCHPAD, DISPLAY }

enum class ControlId(val key: String, val label: String, val kind: ControlKind) {
    // left column
    POWER("power", "", ControlKind.BUTTON),
    VOLUME("volume", "Volume", ControlKind.KNOB),
    INPUT_LEVEL("input_level", "Input Level", ControlKind.KNOB),
    LCD("lcd", "", ControlKind.DISPLAY),
    VALUE("value", "", ControlKind.ENCODER),
    LEFT("left", "<", ControlKind.BUTTON),
    RIGHT("right", ">", ControlKind.BUTTON),
    MENU_ENTER("menu_enter", "Menu/Enter", ControlKind.BUTTON),
    EXIT("exit", "Exit", ControlKind.BUTTON),
    SHIFT("shift", "Shift", ControlKind.BUTTON),
    WRITE("write", "Write", ControlKind.BUTTON),
    REC("rec", "●", ControlKind.BUTTON),
    STOP("stop", "■", ControlKind.BUTTON),
    PLAY("play", "▶/❚❚", ControlKind.BUTTON),
    TAP("tap", "Tap", ControlKind.BUTTON),
    GATE_ARP("gate_arp", "Gate Arp", ControlKind.BUTTON),
    TOUCH_SCALE("touch_scale", "Touch Scale", ControlKind.BUTTON),
    MASTER_FX("master_fx", "Master Fx", ControlKind.BUTTON),
    MFX_HOLD("mfx_hold", "MFX Hold", ControlKind.BUTTON),
    TOUCHPAD("touchpad", "", ControlKind.TOUCHPAD),

    // sound section
    SAMPLE("sample", "Sample", ControlKind.KNOB),
    PITCH_GLIDE("pitch_glide", "Pitch/Glide", ControlKind.KNOB),
    OSC_EDIT("edit", "Edit", ControlKind.KNOB),
    FILTER("filter", "Filter", ControlKind.KNOB),
    RESONANCE("resonance", "Resonance", ControlKind.KNOB),
    EG_INT("eg_int", "EG Int", ControlKind.KNOB),
    LPF("lpf", "LPF", ControlKind.BUTTON),
    HPF("hpf", "HPF", ControlKind.BUTTON),
    BPF("bpf", "BPF", ControlKind.BUTTON),
    MODULATION("modulation", "Modulation", ControlKind.KNOB),
    DEPTH("depth", "Depth", ControlKind.KNOB),
    SPEED("speed", "Speed", ControlKind.KNOB),
    MFX_SEND("mfx_send", "MFX Send", ControlKind.BUTTON),
    LEVEL("level", "Level", ControlKind.KNOB),
    PAN("pan", "Pan", ControlKind.KNOB),
    ATTACK("attack", "Attack", ControlKind.KNOB),
    DECAY_RELEASE("decay_release", "Decay/Release", ControlKind.KNOB),
    AMP_EG("amp_eg", "Amp EG", ControlKind.BUTTON),
    INSERT_FX("insert_fx", "Insert Fx", ControlKind.KNOB),
    IFX_EDIT("ifx_edit", "Edit", ControlKind.KNOB),
    IFX_ON("ifx_on", "IFX On", ControlKind.BUTTON),

    // function row
    PART_PREV("part_prev", "< Part", ControlKind.BUTTON),
    PART_NEXT("part_next", "Part >", ControlKind.BUTTON),
    PART_MUTE("part_mute", "Part Mute", ControlKind.BUTTON),
    PART_ERASE("part_erase", "Part Erase", ControlKind.BUTTON),
    TRIGGER("trigger", "Trigger", ControlKind.BUTTON),
    SEQUENCER("sequencer", "Sequencer", ControlKind.BUTTON),
    KEYBOARD("keyboard", "Keyboard", ControlKind.BUTTON),
    CHORD("chord", "Chord", ControlKind.BUTTON),
    STEP_JUMP("step_jump", "Step Jump", ControlKind.BUTTON),
    PATTERN_SET("pattern_set", "Pattern Set", ControlKind.BUTTON),
    BAR_LED("bar_led", "", ControlKind.DISPLAY),
    BAR1("bar1", "1", ControlKind.BUTTON),
    BAR2("bar2", "2", ControlKind.BUTTON),
    BAR3("bar3", "3", ControlKind.BUTTON),
    BAR4("bar4", "4", ControlKind.BUTTON),

    // pads (top row 1-8, bottom row 9-16)
    PAD1("pad1", "1", ControlKind.PAD), PAD2("pad2", "2", ControlKind.PAD), PAD3("pad3", "3", ControlKind.PAD),
    PAD4("pad4", "4", ControlKind.PAD), PAD5("pad5", "5", ControlKind.PAD), PAD6("pad6", "6", ControlKind.PAD),
    PAD7("pad7", "7", ControlKind.PAD), PAD8("pad8", "8", ControlKind.PAD), PAD9("pad9", "9", ControlKind.PAD),
    PAD10("pad10", "10", ControlKind.PAD), PAD11("pad11", "11", ControlKind.PAD), PAD12("pad12", "12", ControlKind.PAD),
    PAD13("pad13", "13", ControlKind.PAD), PAD14("pad14", "14", ControlKind.PAD), PAD15("pad15", "15", ControlKind.PAD),
    PAD16("pad16", "16", ControlKind.PAD);

    val padIndex: Int get() = if (kind == ControlKind.PAD) ordinal - PAD1.ordinal else -1

    companion object {
        private val byKey = values().associateBy { it.key }
        fun fromKey(key: String): ControlId? = byKey[key]
        fun pad(index: Int): ControlId = values()[PAD1.ordinal + index]
        val pads: List<ControlId> = (0 until 16).map { pad(it) }
    }
}

/** LED state of a control, as rendered by the UI. */
enum class LedColor { OFF, RED, PURPLE, BLUE, WHITE }

data class LedState(val color: LedColor = LedColor.OFF, val blink: Boolean = false, val brightness: Float = 1f) {
    companion object {
        val OFF = LedState()
        val RED = LedState(LedColor.RED)
        val RED_BLINK = LedState(LedColor.RED, blink = true)
        val PURPLE = LedState(LedColor.PURPLE)
        val BLUE = LedState(LedColor.BLUE)
        val DIM_RED = LedState(LedColor.RED, brightness = 0.35f)
    }
}
