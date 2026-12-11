package de.electribesim.firmware

/**
 * Project data model. The JSON format is shared with the C++ engine
 * (audio-engine/src/PatternIO.cpp) and the content generator (tools/generate_content.py).
 */
class StepData(
    var on: Boolean = false,
    var notes: IntArray = IntArray(0),     // empty = default note (60)
    var velocity: Int = 100,
    var gate: Int = 72,                    // 0..96, 97 = TIE
) {
    fun copy() = StepData(on, notes.copyOf(), velocity, gate)
    fun clear() { on = false; notes = IntArray(0); velocity = 100; gate = 72 }
}

class PartData {
    val params = IntArray(Param.values().size) { Param.values()[it].def }
    val steps = Array(Limits.MAX_STEPS) { StepData() }
    operator fun get(p: Param) = params[p.ordinal]
    operator fun set(p: Param, v: Int) { params[p.ordinal] = p.clamp(v) }
    fun copy(): PartData = PartData().also { c ->
        params.copyInto(c.params)
        for (i in steps.indices) c.steps[i] = steps[i].copy()
    }
    fun hasSteps(): Boolean = steps.any { it.on }
}

class MotionLane(var part: Int, var param: Param, var smooth: Boolean = true) {
    val values = IntArray(Limits.MAX_STEPS) { EMPTY }
    fun copy() = MotionLane(part, param, smooth).also { values.copyInto(it.values) }
    fun hasData() = values.any { it != EMPTY }
    companion object { const val EMPTY = Int.MIN_VALUE }
}

class PatternData {
    var name = "Init Pattern"
    var tempo = 120.0
    var swing = 0
    var length = 1
    var beat = 0             // 0 = 16, 1 = 32, 2 = 8tri, 3 = 16tri
    var key = 0
    var scale = 0
    var chordSet = 1
    var gateArp = 1
    var mfxType = 1
    var mfxHold = false
    var alt1314 = false
    var alt1516 = false
    var grooveType = 0
    var grooveDepth = 0
    var chainTo = -1
    var chainRepeat = 1
    var muteMask = 0
    val parts = Array(Limits.PARTS) { PartData() }
    val motion = ArrayList<MotionLane>()

    val totalSteps: Int get() = length * Limits.STEPS_PER_BAR

    fun copy(): PatternData = PatternData().also { c ->
        c.name = name; c.tempo = tempo; c.swing = swing; c.length = length; c.beat = beat; c.key = key
        c.scale = scale; c.chordSet = chordSet; c.gateArp = gateArp; c.mfxType = mfxType; c.mfxHold = mfxHold
        c.alt1314 = alt1314; c.alt1516 = alt1516; c.grooveType = grooveType; c.grooveDepth = grooveDepth
        c.chainTo = chainTo; c.chainRepeat = chainRepeat; c.muteMask = muteMask
        for (i in parts.indices) c.parts[i] = parts[i].copy()
        motion.forEach { c.motion.add(it.copy()) }
    }

    fun isMuted(part: Int) = (muteMask shr part) and 1 == 1

    fun toJson(): Map<String, Any?> = linkedMapOf(
        "format" to "electribesim-pattern", "version" to 1, "name" to name, "tempo" to kotlin.math.round(tempo * 10) / 10.0,
        "swing" to swing, "length" to length, "beat" to BEATS[beat], "key" to key, "scale" to scale, "chordSet" to chordSet,
        "gateArp" to gateArp, "mfxType" to mfxType, "mfxHold" to mfxHold, "alt1314" to alt1314, "alt1516" to alt1516,
        "grooveType" to grooveType, "grooveDepth" to grooveDepth, "chainTo" to chainTo, "chainRepeat" to chainRepeat,
        "parts" to parts.mapIndexed { pi, part ->
            val m = linkedMapOf<String, Any?>()
            for (p in Param.values()) {
                val v = part[p]
                m[p.key] = when (p) {
                    Param.FILTER_TYPE -> Param.FILTER_NAMES[v]
                    Param.VOICE_ASSIGN -> Param.VOICE_NAMES[v]
                    Param.MOTION_SEQ -> Param.MOTION_NAMES[v]
                    else -> v
                }
            }
            m["mute"] = isMuted(pi)
            m["steps"] = part.steps.mapIndexedNotNull { s, st ->
                if (!st.on) null else linkedMapOf<String, Any?>("s" to s).also { sm ->
                    if (st.notes.isNotEmpty()) sm["n"] = st.notes.toList()
                    sm["v"] = st.velocity
                    sm["g"] = if (st.gate >= Limits.GATE_TIE) "TIE" else st.gate
                }
            }
            m
        },
        "motion" to motion.filter { it.hasData() }.map { l ->
            linkedMapOf("part" to l.part, "param" to l.param.key, "smooth" to l.smooth,
                "values" to l.values.map { if (it == MotionLane.EMPTY) null else it })
        },
    )

    companion object {
        val BEATS = listOf("16", "32", "8tri", "16tri")

        fun fromJson(j: Any?): PatternData {
            val o = j.obj()
            val p = PatternData()
            p.name = o["name"].str("Pattern").take(19)
            p.tempo = o["tempo"].dbl(120.0).coerceIn(20.0, 300.0)
            p.swing = o["swing"].int(0).coerceIn(-48, 48)
            p.length = o["length"].int(1).coerceIn(1, 4)
            p.beat = (o["beat"] as? String)?.let { BEATS.indexOf(it).coerceAtLeast(0) } ?: o["beat"].int(0).coerceIn(0, 3)
            p.key = o["key"].int(0).coerceIn(0, 11)
            p.scale = o["scale"].int(0).coerceIn(0, 35)
            p.chordSet = o["chordSet"].int(1).coerceIn(1, 5)
            p.gateArp = o["gateArp"].int(1).coerceIn(1, 50)
            p.mfxType = o["mfxType"].int(1).coerceIn(1, 32)
            p.mfxHold = o["mfxHold"].bool()
            p.alt1314 = o["alt1314"].bool()
            p.alt1516 = o["alt1516"].bool()
            p.grooveType = o["grooveType"].int(0)
            p.grooveDepth = o["grooveDepth"].int(0)
            p.chainTo = o["chainTo"].int(-1)
            p.chainRepeat = o["chainRepeat"].int(1).coerceIn(1, 64)
            o["parts"].list().take(Limits.PARTS).forEachIndexed { pi, pj ->
                val po = pj.obj()
                val part = p.parts[pi]
                for (param in Param.values()) {
                    val v = po[param.key] ?: continue
                    part[param] = when {
                        v is String && param == Param.FILTER_TYPE -> Param.FILTER_NAMES.indexOf(v).coerceAtLeast(0)
                        v is String && param == Param.VOICE_ASSIGN -> Param.VOICE_NAMES.indexOf(v).let { if (it < 0) 2 else it }
                        v is String && param == Param.MOTION_SEQ -> Param.MOTION_NAMES.indexOf(v).let { if (it < 0) 1 else it }
                        else -> v.int(param.def)
                    }
                }
                if (po["mute"].bool()) p.muteMask = p.muteMask or (1 shl pi)
                po["steps"].list().forEach { sj ->
                    val so = sj.obj()
                    val s = so["s"].int(-1)
                    if (s in 0 until Limits.MAX_STEPS) {
                        val st = part.steps[s]
                        st.on = true
                        st.notes = when (val n = so["n"]) {
                            is List<*> -> n.take(4).map { it.int(60).coerceIn(0, 127) }.toIntArray()
                            is Number -> intArrayOf(n.toInt())
                            else -> IntArray(0)
                        }
                        st.velocity = so["v"].int(100).coerceIn(1, 127)
                        st.gate = if (so["g"] is String) Limits.GATE_TIE else so["g"].int(72).coerceIn(0, Limits.GATE_TIE)
                    }
                }
            }
            o["motion"].list().forEach { mj ->
                val mo = mj.obj()
                val param = Param.fromKey(mo["param"].str()) ?: return@forEach
                val part = mo["part"].int(-1)
                if (part !in 0 until Limits.PARTS || !param.motion || p.motion.size >= Limits.MOTION_LANES) return@forEach
                val lane = MotionLane(part, param, mo["smooth"].bool(true))
                mo["values"].list().take(Limits.MAX_STEPS).forEachIndexed { i, v ->
                    lane.values[i] = if (v == null) MotionLane.EMPTY else param.clamp(v.int())
                }
                p.motion.add(lane)
            }
            return p
        }
    }
}

/** Global settings (persisted with the project). */
class GlobalSettings {
    var patternChain = false       // FW 2.0: enable pattern chaining
    var metronome = false
    var shiftLock = false          // smartphone aid (extension)
    var haptics = true
    var language = "de"
    var knobSensitivity = 1.0f
    var advancedMode = false       // erweiterter Modus
    var performancePolyphony = false
}

/** 250 pattern slots + pattern set (16 shortcuts) + globals. */
class Project(var name: String = "Projekt") {
    val patterns = Array(Limits.PATTERNS) { PatternData().also { p -> p.name = "Init Pattern" } }
    val patternSet = IntArray(16) { it }
    val global = GlobalSettings()

    fun toJson(): Map<String, Any?> = linkedMapOf(
        "format" to "electribesim-project", "version" to 1, "name" to name,
        "patternSet" to patternSet.toList(),
        "global" to linkedMapOf(
            "patternChain" to global.patternChain, "metronome" to global.metronome, "shiftLock" to global.shiftLock,
            "haptics" to global.haptics, "language" to global.language, "knobSensitivity" to global.knobSensitivity.toDouble(),
            "advancedMode" to global.advancedMode, "performancePolyphony" to global.performancePolyphony,
        ),
        // only store non-initial patterns, keyed by slot
        "patterns" to patterns.mapIndexedNotNull { i, p -> if (p.isInit()) null else linkedMapOf("slot" to i, "pattern" to p.toJson()) },
    )

    companion object {
        fun fromJson(j: Any?): Project {
            val o = j.obj()
            val pr = Project(o["name"].str("Projekt"))
            o["patternSet"].list().take(16).forEachIndexed { i, v -> pr.patternSet[i] = v.int(i).coerceIn(0, Limits.PATTERNS - 1) }
            val g = o["global"].obj()
            pr.global.patternChain = g["patternChain"].bool()
            pr.global.metronome = g["metronome"].bool()
            pr.global.shiftLock = g["shiftLock"].bool()
            pr.global.haptics = g["haptics"].bool(true)
            pr.global.language = g["language"].str("de")
            pr.global.knobSensitivity = g["knobSensitivity"].dbl(1.0).toFloat()
            pr.global.advancedMode = g["advancedMode"].bool()
            pr.global.performancePolyphony = g["performancePolyphony"].bool()
            o["patterns"].list().forEach {
                val e = it.obj()
                val slot = e["slot"].int(-1)
                if (slot in 0 until Limits.PATTERNS) pr.patterns[slot] = PatternData.fromJson(e["pattern"])
            }
            return pr
        }
    }
}

private val INIT_JSON by lazy { PatternData().toJson() }
fun PatternData.isInit(): Boolean = toJson() == INIT_JSON
