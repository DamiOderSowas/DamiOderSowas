package de.electribesim.firmware

/**
 * Part parameters. ORDER AND RANGES MUST MATCH audio-engine/include/e2/Params.h
 * (checked by ParamsConsistencyTest which parses the C++ header).
 */
enum class Param(val key: String, val label: String, val min: Int, val max: Int, val def: Int, val motion: Boolean) {
    SAMPLE("sample", "Sample", 1, 999, 1, false),
    PITCH("pitch", "Pitch", -63, 63, 0, true),
    GLIDE("glide", "Glide", 0, 127, 0, true),
    START("start", "Start Point", 0, 1023, 0, true),
    REVERSE("reverse", "Reverse", 0, 1, 0, true),
    FILTER_TYPE("filterType", "Filter Type", 0, 2, 0, false),
    CUTOFF("cutoff", "Cutoff", 0, 127, 127, true),
    RESONANCE("resonance", "Resonance", 0, 127, 0, true),
    EG_INT("egInt", "EG Int", -63, 63, 0, true),
    MOD_TYPE("modType", "Mod Type", 1, 72, 1, false),
    MOD_DEPTH("modDepth", "Mod Depth", 0, 127, 0, true),
    MOD_SPEED("modSpeed", "Mod Speed", 0, 127, 64, true),
    BPM_SYNC("bpmSync", "BPM Sync", 0, 1, 1, false),
    LEVEL("level", "Level", 0, 127, 100, true),
    PAN("pan", "Pan", -63, 63, 0, true),
    ATTACK("attack", "Attack", 0, 127, 0, true),
    DECAY("decay", "Decay/Release", 0, 127, 127, true),
    AMP_EG("ampEg", "Amp EG", 0, 1, 0, true),
    IFX_ON("ifxOn", "IFX On", 0, 1, 0, true),
    IFX_TYPE("ifxType", "IFX Type", 1, 38, 1, false),
    IFX_EDIT("ifxEdit", "IFX Edit", 0, 127, 64, true),
    MFX_SEND("mfxSend", "MFX Send", 0, 1, 0, false),
    VOICE_ASSIGN("voiceAssign", "Voice Assign", 0, 3, 2, false),
    MOTION_SEQ("motionSeq", "Motion Seq", 0, 2, 1, false),
    PRIORITY("priority", "Part Priority", 0, 1, 0, false),
    PAD_VELOCITY("padVelocity", "Pad Velocity", 0, 1, 0, false),
    SCALE_MODE("scaleMode", "Scale Mode", 0, 1, 1, false);

    fun clamp(v: Int): Int = v.coerceIn(min, max)

    companion object {
        private val byKey = values().associateBy { it.key }
        fun fromKey(k: String): Param? = byKey[k]
        val FILTER_NAMES = listOf("LPF", "HPF", "BPF")
        val VOICE_NAMES = listOf("Mono1", "Mono2", "Poly1", "Poly2")
        val MOTION_NAMES = listOf("Off", "Smooth", "TrigHold")
    }
}

/** Pattern level fields (mirror of e2::PatternField). */
enum class PatternField { SWING, LENGTH, BEAT, KEY, SCALE, CHORDSET, GATEARP, MFXTYPE, ALT1314, ALT1516, GROOVE_TYPE, GROOVE_DEPTH, CHAIN_TO, CHAIN_REPEAT, MUTEMASK }

object Limits {
    const val PARTS = 16
    const val STEPS_PER_BAR = 16
    const val MAX_BARS = 4
    const val MAX_STEPS = 64
    const val PATTERNS = 250
    const val MOTION_LANES = 24
    const val GATE_TIE = 97
    const val HW_POLYPHONY = 24
    const val EXT_POLYPHONY = 48
    const val FACTORY_SAMPLES = 500
    const val USER_SAMPLE_START = 501
}
