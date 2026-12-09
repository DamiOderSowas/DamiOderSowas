package de.electribesim.firmware

import de.electribesim.hardware.ControlId
import java.io.File
import kotlin.test.*

/**
 * Every lesson must be solvable with real panel input only (buttons, knobs,
 * touch pad) — the same sequences as on the hardware.
 */
class LessonTest {
    private val root = File(System.getProperty("e2.root") ?: "..")
    private val lessons = LessonCatalog.parse(File(root, "app/src/main/assets/lessons/lessons.json").readText())

    @Test fun thirtyBilingualLessons() {
        assertEquals(30, lessons.size)
        for (l in lessons) {
            for (lang in listOf("de", "en")) {
                assertTrue(l.title(lang).isNotBlank()); assertTrue(l.text(lang).isNotBlank())
                l.steps.forEach { assertTrue(it.instruction(lang).isNotBlank()) }
            }
            l.highlight.forEach { assertNotNull(ControlId.fromKey(it), "lesson ${l.id}: unknown control $it") }
            l.steps.forEach { s -> (s.expect["control"] as? String)?.let { assertNotNull(ControlId.fromKey(it), "lesson ${l.id}: $it") } }
        }
    }

    @Test fun everyLessonIsSolvableWithPanelInput() {
        for (l in lessons) {
            val eng = RecordingEngine()
            val fw = Firmware(Project(), eng)
            val run = LessonRunner(l, fw)
            var guard = 0
            while (!run.finished && guard++ < 20) solve(run.current!!, fw, eng)
            assertTrue(run.finished, "lesson ${l.id} '${l.title("en")}' stuck at step ${run.stepIndex}: ${run.current?.expect}")
            assertEquals(0, run.mistakes, "lesson ${l.id}: solver produced wrong input")
            run.close()
        }
    }

    @Test fun wrongInputGivesFeedbackButDoesNotAdvance() {
        val fw = Firmware(Project(), RecordingEngine())
        val run = LessonRunner(lessons.first { it.id == 2 }, fw)
        fw.tap(ControlId.PLAY)
        assertEquals(LessonRunner.Feedback.WRONG, run.lastFeedback)
        assertEquals(0, run.stepIndex)
        fw.tap(ControlId.TRIGGER)
        assertEquals(1, run.stepIndex)
        assertEquals(LessonRunner.Feedback.CORRECT, run.lastFeedback)
    }

    /** Scripted "student": performs the panel operations a user would do. */
    private fun solve(step: LessonStep, fw: Firmware, eng: RecordingEngine) {
        val x = step.expect
        fun shiftDo(b: () -> Unit) { fw.press(ControlId.SHIFT); b(); fw.release(ControlId.SHIFT) }
        when (step.type) {
            "press" -> {
                val c = ControlId.fromKey(x["control"].str())!!
                if (x["shift"].bool()) shiftDo { fw.tap(c) } else fw.tap(c)
            }
            "knob" -> {
                val c = ControlId.fromKey(x["control"].str())!!
                val p = fw.knobParam(c)
                if (p == null || (x["min"] == null && x["max"] == null)) { fw.turn(c, -3); return }
                val target = (x["min"].int() + x["max"].int()) / 2
                fw.turn(c, target - fw.pattern.parts[fw.part][p])
            }
            "state" -> when (x["condition"].str()) {
                "current_part" -> shiftDo { fw.tap(ControlId.pad(x["value"].int() - 1)) }
                "steps_on" -> {
                    val part = x["part"].int() - 1
                    if (fw.padMode != PadMode.SEQUENCER) fw.tap(ControlId.SEQUENCER)
                    shiftDo { fw.tap(ControlId.pad(part)) }   // select part in sequencer mode
                    x["steps"].list().forEach { s ->
                        if (!fw.pattern.parts[part].steps[s.int() - 1].on) fw.tap(ControlId.pad(s.int() - 1))
                    }
                }
                "tempo_range" -> shiftDo { fw.turn(ControlId.VALUE, ((x["min"].int() + x["max"].int()) / 2 - fw.pattern.tempo).toInt()) }
                "touchpad_used" -> { fw.touch(0.3f, 0.7f, true); fw.touch(0.3f, 0.7f, false) }
                "motion_recorded" -> { eng.step = 5; fw.turn(ControlId.FILTER, -10) }
                "part_muted", "part_unmuted" -> {
                    val p = x["part"].int() - 1
                    if (!fw.muteMode) fw.tap(ControlId.PART_MUTE)
                    if (x["condition"] == "part_unmuted" && !fw.isMuted(p)) { fw.tap(ControlId.pad(p)) }
                    fw.tap(ControlId.pad(p))
                }
                "pattern_saved" -> { fw.tap(ControlId.WRITE); fw.tap(ControlId.WRITE) }
                "patterns_written" -> {
                    fw.tap(ControlId.WRITE); fw.turn(ControlId.VALUE, 1); fw.tap(ControlId.WRITE)
                }
                "pattern_changed" -> { fw.turn(ControlId.VALUE, 1); eng.patternEnd(); fw.tick() }
                "chain_set" -> {
                    while (fw.menuItems()[fw.menuIndex].label != "Chain To") fw.tap(ControlId.RIGHT)
                    fw.turn(ControlId.VALUE, 2)
                }
                else -> fail("no solver for ${x["condition"]}")
            }
        }
    }
}
