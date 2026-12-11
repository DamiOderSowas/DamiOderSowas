package de.electribesim.ui

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.use
import de.electribesim.engine.NativeEngine
import de.electribesim.firmware.PadMode
import de.electribesim.firmware.Param
import de.electribesim.hardware.ControlId
import de.electribesim.hardware.HardwareLayout
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Renders the real Compose UI headless (Compose Desktop, software rendering) and drives it
 * with pointer events at the positions of the panel controls.
 */
class PanelScreenshotTest {
    private val outDir = File(System.getProperty("e2.shots")).apply { mkdirs() }
    private val W = 1280
    private val H = 706

    companion object {
        init { NativeEngine.load(System.getProperty("e2.jniLib")) }
    }

    private fun save(name: String, img: Image) = File(outDir, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)

    private fun frame(scene: ImageComposeScene, ctrl: AppController, t: Long): Image { ctrl.onFrame(); return scene.render(t * 16_000_000) }

    /** Screen position of a control's centre for the default (unzoomed) view. */
    private fun pos(id: ControlId, w: Float = W.toFloat(), h: Float = H.toFloat()): Offset {
        val g = PanelViewState().geometry(w, h)
        val e = HardwareLayout.element(id)
        return Offset(g.x(e.cx), g.y(e.cy))
    }

    @Test fun originalModeScreenshots() {
        val ctrl = AppController(DesktopPlatform(), null)
        ImageComposeScene(W, H) { AppRoot(ctrl, animate = false) }.use { s ->
            save("01_original_default", frame(s, ctrl, 1))
            val fw = ctrl.fw
            fw.tap(ControlId.SEQUENCER)
            listOf(0, 4, 8, 12, 14).forEach { fw.tap(ControlId.pad(it)) }
            fw.tap(ControlId.HPF); fw.tap(ControlId.AMP_EG)
            fw.turn(ControlId.FILTER, -50)
            ctrl.startLesson(ctrl.lessons[2])
            save("02_original_sequencer_lesson", frame(s, ctrl, 2))
        }
    }

    @Test fun pointerInputDrivesFirmware() {
        val ctrl = AppController(DesktopPlatform(), null)
        ImageComposeScene(W, H) { AppRoot(ctrl, animate = false) }.use { s ->
            frame(s, ctrl, 1)
            val fw = ctrl.fw
            fun tap(id: ControlId) {
                val p = pos(id)
                s.sendPointerEvent(PointerEventType.Press, p); frame(s, ctrl, 2)
                s.sendPointerEvent(PointerEventType.Release, p); frame(s, ctrl, 3)
            }
            tap(ControlId.PAD3)
            assertEquals(2, fw.part, "tapping pad 3 in trigger mode selects part 3")
            tap(ControlId.SEQUENCER)
            assertEquals(PadMode.SEQUENCER, fw.padMode)
            tap(ControlId.PAD5)
            assertTrue(fw.pattern.parts[2].steps[4].on, "pad 5 sets step 5 of part 3")
            // knob: drag the filter knob down -> cutoff decreases
            val k = pos(ControlId.FILTER)
            s.sendPointerEvent(PointerEventType.Press, k)
            for (i in 1..10) { s.sendPointerEvent(PointerEventType.Move, k + Offset(0f, i * 12f)); frame(s, ctrl, 4L + i) }
            s.sendPointerEvent(PointerEventType.Release, k + Offset(0f, 120f))
            assertTrue(fw.pattern.parts[2][Param.CUTOFF] < 127, "cutoff after drag: ${fw.pattern.parts[2][Param.CUTOFF]}")
            // value encoder: drag up -> next pattern
            val v = pos(ControlId.VALUE)
            s.sendPointerEvent(PointerEventType.Press, v)
            for (i in 1..6) { s.sendPointerEvent(PointerEventType.Move, v - Offset(0f, i * 10f)); frame(s, ctrl, 20L + i) }
            s.sendPointerEvent(PointerEventType.Release, v - Offset(0f, 60f))
            assertTrue(fw.slot > 0, "value encoder selected pattern ${fw.slot}")
            // touch pad
            val before = fw.touchCount
            val tp = pos(ControlId.TOUCHPAD)
            s.sendPointerEvent(PointerEventType.Press, tp); frame(s, ctrl, 40)
            save("03_original_touchpad_down", frame(s, ctrl, 41))
            s.sendPointerEvent(PointerEventType.Release, tp)
            assertTrue(fw.touchCount > before)
            // mode switch to extended (button in the top left corner)
            s.sendPointerEvent(PointerEventType.Press, Offset(30f, 12f)); s.sendPointerEvent(PointerEventType.Release, Offset(30f, 12f))
            frame(s, ctrl, 50)
            assertTrue(ctrl.extended)
        }
    }

    @Test fun everyControlIsReachableByTouch() {
        // each element centre maps back to its control at several screen sizes (phone, tablet)
        for ((w, h) in listOf(1280 to 706, 2220 to 1080, 1920 to 1200, 800 to 480)) {
            val g = PanelViewState().geometry(w.toFloat(), h.toFloat())
            for (e in HardwareLayout.elements) {
                if (e.id == ControlId.LCD) continue
                val p = pos(e.id, w.toFloat(), h.toFloat())
                assertEquals(e.id, HardwareLayout.hitTest(g.toNx(p.x), g.toNy(p.y)), "${e.id} at ${w}x$h")
            }
            // Galaxy S8 (2220x1080 at density 3.0): pads must be >= 40 dp = 120 px wide (≈ 6 mm);
            // the smallest buttons are below the 48 dp guideline -> pinch zoom exists for them
            if (w == 2220) {
                val pad = g.len(HardwareLayout.element(ControlId.PAD1).w)
                assertTrue(pad >= 120f, "pad $pad px")
                println("S8: pad = %.0f px, small button = %.0f x %.0f px".format(pad,
                    g.len(HardwareLayout.element(ControlId.SHIFT).w), g.len(HardwareLayout.element(ControlId.SHIFT).h)))
            }
        }
    }

    @Test fun extendedScreens() {
        NativeEngine().use { eng ->
            val ctrl = AppController(DesktopPlatform(), eng)
            ctrl.startEngine()
            assertEquals(500, ctrl.samplesLoaded)
            ctrl.loadAllDemoPatterns()
            ctrl.extended = true
            ImageComposeScene(W, H) { AppRoot(ctrl, animate = false) }.use { s ->
                for (scr in ExtScreen.values()) {
                    ctrl.screen = scr
                    if (scr == ExtScreen.SONG) ctrl.loadSong(ctrl.demoSongs[0])
                    if (scr == ExtScreen.TRAINING) ctrl.startLesson(ctrl.lessons[6])
                    frame(s, ctrl, 1)
                    save("1%d_extended_%s".format(scr.ordinal, scr.name.lowercase()), frame(s, ctrl, 2))
                }
            }
            // extended functions actually work through the engine
            val kick = ctrl.kickPresets[3]
            assertTrue(ctrl.renderKick(kick.data, 501, kick.name))
            assertEquals(kick.name, ctrl.userSampleNames[501])
            assertTrue(File(ctrl.platform.storagePath, "samples").listFiles()!!.any { it.name.startsWith("501_") })
            val wav = ctrl.exportPattern(1, 0)
            assertTrue(wav != null && File(wav).length() > 100_000, "export $wav")
            assertTrue(ctrl.exportStems(1, 0) > 3)
            assertTrue(ctrl.exportMidi(1) != null)
            ctrl.saveProject("Testprojekt")
            assertTrue("Testprojekt" in ctrl.listProjects())
            ctrl.newProject()
            ctrl.loadProject("Testprojekt")
            assertEquals(ctrl.demoPatterns[0].name, ctrl.fw.project.patterns[0].name)
        }
    }
}
