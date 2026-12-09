package de.electribesim.hardware

import kotlin.math.abs
import kotlin.test.*

class HardwareLayoutTest {
    private val els = HardwareLayout.elements

    @Test fun everyOperableControlHasExactlyOneElement() {
        val ids = els.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "duplicate elements")
        ControlId.values().filter { it != ControlId.BAR_LED }.forEach { assertTrue(it in ids, "no element for $it") }
    }

    @Test fun elementsInsidePanel() {
        for (e in els) {
            assertTrue(e.left >= 0f && e.right <= 1f, "${e.id} x out of panel")
            assertTrue(e.top >= 0f && e.bottom <= HardwareLayout.HEIGHT, "${e.id} y out of panel")
        }
    }

    @Test fun noOverlappingControls() {
        for (i in els.indices) for (j in i + 1 until els.size) {
            val a = els[i]; val b = els[j]
            val overlap = a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom
            assertFalse(overlap, "${a.id} overlaps ${b.id}")
        }
    }

    @Test fun padGridIsTwoRowsOfEight() {
        val pads = ControlId.pads.map { HardwareLayout.element(it) }
        for (i in 0 until 8) {
            assertEquals(pads[i].cx, pads[i + 8].cx, 1e-6f)
            assertTrue(pads[i + 8].cy > pads[i].cy, "pad ${i + 9} must be below pad ${i + 1}")
        }
        for (i in 1 until 8) assertTrue(pads[i].cx > pads[i - 1].cx)
        // spacing is regular within each group of four (photo measurement ±4 %);
        // the reference photo shows a slightly wider gap between pad 4 and pad 5
        val d = (1 until 8).map { pads[it].cx - pads[it - 1].cx }
        val inGroup = d.filterIndexed { i, _ -> i != 3 }
        val mean = inGroup.average().toFloat()
        inGroup.forEach { assertTrue(abs(it - mean) / mean < 0.04f, "irregular pad spacing $d") }
        assertTrue(d[3] >= mean && d[3] < mean * 1.15f, "centre gap $d")
    }

    @Test fun hitTestFindsEveryElementAtItsCentre() {
        for (e in els) if (e.shape != Shape.LCD) assertEquals(e.id, HardwareLayout.hitTest(e.cx, e.cy), "hit ${e.id}")
        assertNull(HardwareLayout.hitTest(0.001f, 0.001f))
    }

    @Test fun aspectRatioMatchesDevice() {
        assertEquals(340f / 187.5f, 1f / HardwareLayout.HEIGHT, 1e-4f)
    }

    @Test fun unofficialMarkingPresentAndNoBrandLogo() {
        assertTrue(HardwareLayout.texts.any { it.text == "UNOFFICIAL SIMULATOR" })
        assertTrue(HardwareLayout.texts.none { it.text.contains("KORG", ignoreCase = true) })
    }
}
