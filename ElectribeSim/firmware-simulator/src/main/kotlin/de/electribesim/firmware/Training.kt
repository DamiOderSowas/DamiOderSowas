package de.electribesim.firmware

import de.electribesim.hardware.ControlId

/** A lesson of the training mode (assets/lessons/lessons.json). */
class Lesson(
    val id: Int,
    val title: Map<String, String>,
    val text: Map<String, String>,
    val highlight: List<String>,
    val example: String?,
    val steps: List<LessonStep>,
) {
    fun title(lang: String) = title[lang] ?: title["en"] ?: ""
    fun text(lang: String) = text[lang] ?: text["en"] ?: ""
}

class LessonStep(val instruction: Map<String, String>, val expect: Map<String, Any?>) {
    fun instruction(lang: String) = instruction[lang] ?: instruction["en"] ?: ""
    val type: String get() = expect["type"].str()
}

object LessonCatalog {
    fun parse(json: String): List<Lesson> = Json.parse(json).obj()["lessons"].list().map { lj ->
        val l = lj.obj()
        Lesson(
            id = l["id"].int(),
            title = l["title"].obj().mapValues { it.value.str() },
            text = l["text"].obj().mapValues { it.value.str() },
            highlight = l["highlight"].list().map { it.str() },
            example = l["example"] as? String,
            steps = l["steps"].list().map { sj ->
                val s = sj.obj()
                LessonStep(s["instruction"].obj().mapValues { it.value.str() }, s["expect"].obj())
            },
        )
    }
}

/**
 * Runs one lesson against a [Firmware]: listens to its events, validates the
 * expected input of the current step and advances. Wrong input is reported via
 * [lastFeedback] but never blocks the device.
 */
class LessonRunner(val lesson: Lesson, private val fw: Firmware) {
    var stepIndex = 0; private set
    val finished: Boolean get() = stepIndex >= lesson.steps.size
    var lastFeedback: Feedback = Feedback.NONE; private set
    var mistakes = 0; private set

    enum class Feedback { NONE, CORRECT, WRONG }

    private var baseSlot = fw.slot
    private var baseTouch = fw.touchCount
    private val lessonBaseWritten = fw.writtenSlots.size
    private val listener: (FirmwareEvent) -> Unit = { onEvent(it) }

    init { fw.addListener(listener); rebase(); checkState() }

    fun close() = fw.removeListener(listener)

    val current: LessonStep? get() = lesson.steps.getOrNull(stepIndex)

    /** Controls the UI should highlight for the current step. */
    fun highlights(): List<ControlId> {
        val e = current?.expect ?: return emptyList()
        val c = e["control"] as? String
        return if (c != null) listOfNotNull(ControlId.fromKey(c)) else lesson.highlight.mapNotNull { ControlId.fromKey(it) }
    }

    private fun rebase() {
        baseSlot = fw.slot
        baseTouch = fw.touchCount
    }


    private fun advance() {
        stepIndex++
        lastFeedback = Feedback.CORRECT
        rebase()
        checkState()
    }

    private fun onEvent(e: FirmwareEvent) {
        val step = current ?: return
        val x = step.expect
        when (step.type) {
            "press" -> if (e is FirmwareEvent.Press) {
                val wantShift = x["shift"].bool()
                if (e.control.key == x["control"] && e.shift == wantShift) advance()
                else if (e.control != ControlId.SHIFT) { lastFeedback = Feedback.WRONG; mistakes++ }
            }
            "knob" -> if (e is FirmwareEvent.Knob) {
                if (e.control.key != x["control"]) { lastFeedback = Feedback.WRONG; mistakes++; return }
                val param = x["param"] as? String
                if (param != null && e.param?.key != param) return
                val min = x["min"]; val max = x["max"]
                if (min != null && e.value < min.int()) return
                if (max != null && e.value > max.int()) return
                advance()
            }
            else -> if (e is FirmwareEvent.StateChanged || e is FirmwareEvent.Touch) checkState()
        }
    }

    /** Also called by the UI each frame (pattern switches happen asynchronously). */
    fun checkState() {
        val step = current ?: return
        if (step.type == "state" && stateSatisfied(step.expect)) advance()
    }

    fun stateSatisfied(x: Map<String, Any?>): Boolean {
        val p = fw.pattern
        return when (x["condition"].str()) {
            "current_part" -> fw.part + 1 == x["value"].int()
            "steps_on" -> {
                val part = p.parts[x["part"].int(1) - 1]
                x["steps"].list().all { part.steps[it.int() - 1].on }
            }
            "tempo_range" -> p.tempo >= x["min"].dbl() && p.tempo <= x["max"].dbl()
            "touchpad_used" -> fw.touchCount > baseTouch
            "motion_recorded" -> p.motion.any { it.param.key == x["param"] && it.hasData() }
            "part_muted" -> p.isMuted(x["part"].int(1) - 1)
            "part_unmuted" -> !p.isMuted(x["part"].int(1) - 1)
            "pattern_saved" -> fw.writtenSlots.size > lessonBaseWritten
            "pattern_changed" -> fw.slot != baseSlot
            "chain_set" -> p.chainTo >= 0
            "patterns_written" -> fw.writtenSlots.size >= x["count"].int(1)
            "cutoff" -> p.parts[fw.part][Param.CUTOFF].let { it >= x["min"].int(0) && it <= x["max"].int(127) }
            else -> false
        }
    }
}
