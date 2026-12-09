package de.electribesim.hardware

/**
 * Geometry of the front panel.
 *
 * Positions were measured on the user-supplied reference photo (not committed for copyright
 * reasons; place it at docs/reference/ES2-RD_reference.jpg to compare,
 * 646 x 380 px; panel spans x 2..642, y 6..376) and are stored here in those photo
 * pixels so they can be checked against the photo directly (see HardwareLayoutTest).
 *
 * The rendered panel uses the real device aspect ratio (340 x 187.5 mm = 1.813 : 1).
 * The photo panel is 640 x 370 px (1.730 : 1), so vertical photo coordinates are
 * scaled by [VERTICAL_CORRECTION]; horizontal coordinates and all control sizes use
 * the panel width as unit, so knobs stay circular.
 */
enum class Shape {
    KNOB_LARGE, KNOB_SMALL, KNOB_RED, ENCODER_RED, POWER, BUTTON_SMALL, BUTTON_TRANSPORT, BUTTON_BAR, PAD, LCD, TOUCHPAD, LED_SQUARE
}

/** Where the printed label sits relative to the control. */
enum class LabelPos { NONE, ABOVE, BELOW, INSIDE }

data class PanelElement(
    val id: ControlId,
    val photoX: Float,      // centre, photo px
    val photoY: Float,
    val photoW: Float,      // size, photo px
    val photoH: Float,
    val shape: Shape,
    val labelPos: LabelPos,
) {
    /** Normalised rectangle: x/w in panel widths (0..1), y/h in panel widths (0..[HardwareLayout.HEIGHT]). */
    val cx: Float get() = (photoX - HardwareLayout.PHOTO_X0) / HardwareLayout.PHOTO_W
    val cy: Float get() = (photoY - HardwareLayout.PHOTO_Y0) / HardwareLayout.PHOTO_W * HardwareLayout.VERTICAL_CORRECTION
    val w: Float get() = photoW / HardwareLayout.PHOTO_W
    val h: Float get() = photoH / HardwareLayout.PHOTO_W
    val left: Float get() = cx - w / 2
    val top: Float get() = cy - h / 2
    val right: Float get() = cx + w / 2
    val bottom: Float get() = cy + h / 2
    fun contains(x: Float, y: Float, slop: Float = 0f): Boolean =
        x >= left - slop && x <= right + slop && y >= top - slop && y <= bottom + slop
}

/** Static printing on the panel (section headers, brand). */
data class PanelText(val text: String, val photoX: Float, val photoY: Float, val sizePx: Float, val bold: Boolean = false) {
    val cx: Float get() = (photoX - HardwareLayout.PHOTO_X0) / HardwareLayout.PHOTO_W
    val cy: Float get() = (photoY - HardwareLayout.PHOTO_Y0) / HardwareLayout.PHOTO_W * HardwareLayout.VERTICAL_CORRECTION
    val size: Float get() = sizePx / HardwareLayout.PHOTO_W
}

object HardwareLayout {
    const val PHOTO_X0 = 2f
    const val PHOTO_Y0 = 6f
    const val PHOTO_W = 640f
    const val PHOTO_H = 370f
    const val DEVICE_ASPECT = 340f / 187.5f               // 1.813
    val HEIGHT: Float = 1f / DEVICE_ASPECT                 // panel height in panel widths
    val VERTICAL_CORRECTION: Float = HEIGHT / (PHOTO_H / PHOTO_W)
    const val CORNER_RADIUS = 14f / 640f

    private fun e(id: ControlId, x: Float, y: Float, w: Float, h: Float, s: Shape, l: LabelPos) = PanelElement(id, x, y, w, h, s, l)

    // pad centres (photo px), measured
    private val padX = floatArrayOf(202.5f, 257f, 312f, 367f, 427f, 482f, 536f, 590f)
    private const val PAD_Y_TOP = 272.5f
    private const val PAD_Y_BOTTOM = 329.5f
    private const val PAD_SIZE = 45f

    val elements: List<PanelElement> = buildList {
        add(e(ControlId.POWER, 46f, 52.5f, 18f, 18f, Shape.POWER, LabelPos.ABOVE))
        add(e(ControlId.VOLUME, 90f, 52.5f, 23f, 23f, Shape.KNOB_RED, LabelPos.ABOVE))
        add(e(ControlId.INPUT_LEVEL, 134f, 52.5f, 23f, 23f, Shape.KNOB_RED, LabelPos.ABOVE))
        add(e(ControlId.LCD, 90.5f, 119.5f, 131f, 79f, Shape.LCD, LabelPos.NONE))
        add(e(ControlId.VALUE, 211f, 98f, 32f, 32f, Shape.ENCODER_RED, LabelPos.NONE))
        add(e(ControlId.LEFT, 197.5f, 142.5f, 28f, 13f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.RIGHT, 227.5f, 142.5f, 28f, 13f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.MENU_ENTER, 196f, 167.5f, 29f, 13f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.EXIT, 227.5f, 167.5f, 28f, 13f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.SHIFT, 196f, 191f, 29f, 13f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.WRITE, 227.5f, 191f, 28f, 13f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.REC, 41.5f, 192.5f, 27f, 29f, Shape.BUTTON_TRANSPORT, LabelPos.INSIDE))
        add(e(ControlId.STOP, 74.5f, 192.5f, 27f, 29f, Shape.BUTTON_TRANSPORT, LabelPos.INSIDE))
        add(e(ControlId.PLAY, 107f, 192.5f, 27f, 29f, Shape.BUTTON_TRANSPORT, LabelPos.INSIDE))
        add(e(ControlId.TAP, 140f, 192.5f, 27f, 29f, Shape.BUTTON_TRANSPORT, LabelPos.INSIDE))
        add(e(ControlId.GATE_ARP, 41.5f, 225f, 28f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.TOUCH_SCALE, 74f, 225f, 28f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.MASTER_FX, 107f, 225f, 28f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.MFX_HOLD, 140f, 225f, 28f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.TOUCHPAD, 91f, 301.25f, 125f, 100.5f, Shape.TOUCHPAD, LabelPos.NONE))

        add(e(ControlId.SAMPLE, 278f, 98f, 34f, 34f, Shape.KNOB_LARGE, LabelPos.ABOVE))
        add(e(ControlId.FILTER, 359f, 98f, 34f, 34f, Shape.KNOB_LARGE, LabelPos.ABOVE))
        add(e(ControlId.MODULATION, 438.5f, 98f, 34f, 34f, Shape.KNOB_LARGE, LabelPos.ABOVE))
        add(e(ControlId.LEVEL, 489f, 98f, 26f, 26f, Shape.KNOB_SMALL, LabelPos.BELOW))
        add(e(ControlId.PAN, 542.5f, 98f, 26f, 26f, Shape.KNOB_SMALL, LabelPos.BELOW))
        add(e(ControlId.INSERT_FX, 592.5f, 98f, 34f, 34f, Shape.KNOB_LARGE, LabelPos.ABOVE))

        add(e(ControlId.PITCH_GLIDE, 277.5f, 146f, 26f, 26f, Shape.KNOB_SMALL, LabelPos.BELOW))
        add(e(ControlId.RESONANCE, 332.5f, 146f, 26f, 26f, Shape.KNOB_SMALL, LabelPos.BELOW))
        add(e(ControlId.EG_INT, 386f, 146f, 26f, 26f, Shape.KNOB_SMALL, LabelPos.BELOW))
        add(e(ControlId.DEPTH, 438.5f, 146f, 26f, 26f, Shape.KNOB_SMALL, LabelPos.BELOW))
        add(e(ControlId.ATTACK, 489f, 146f, 26f, 26f, Shape.KNOB_SMALL, LabelPos.BELOW))
        add(e(ControlId.DECAY_RELEASE, 542.5f, 146f, 26f, 26f, Shape.KNOB_SMALL, LabelPos.BELOW))
        add(e(ControlId.IFX_EDIT, 592.5f, 146f, 26f, 26f, Shape.KNOB_SMALL, LabelPos.BELOW))

        add(e(ControlId.OSC_EDIT, 277.5f, 191f, 26f, 26f, Shape.KNOB_SMALL, LabelPos.BELOW))
        add(e(ControlId.LPF, 326f, 191f, 29f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.HPF, 359f, 191f, 29f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.BPF, 390f, 191f, 29f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.SPEED, 438.5f, 191f, 26f, 26f, Shape.KNOB_SMALL, LabelPos.BELOW))
        add(e(ControlId.MFX_SEND, 488.5f, 191f, 29f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.AMP_EG, 540f, 191f, 29f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.IFX_ON, 591.5f, 191f, 29f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))

        add(e(ControlId.PART_PREV, 197.5f, 224f, 28f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.PART_NEXT, 227.5f, 224f, 28f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.PART_MUTE, 261f, 224f, 29f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.PART_ERASE, 293f, 224f, 29f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.TRIGGER, 326f, 224f, 29f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.SEQUENCER, 358.5f, 224f, 29f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.KEYBOARD, 390f, 224f, 29f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.CHORD, 423.5f, 224f, 29f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.STEP_JUMP, 456f, 224f, 29f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.PATTERN_SET, 488.5f, 224f, 29f, 12f, Shape.BUTTON_SMALL, LabelPos.INSIDE))
        add(e(ControlId.BAR1, 540f, 220f, 13f, 23f, Shape.BUTTON_BAR, LabelPos.INSIDE))
        add(e(ControlId.BAR2, 563.5f, 220f, 13f, 23f, Shape.BUTTON_BAR, LabelPos.INSIDE))
        add(e(ControlId.BAR3, 583f, 220f, 13f, 23f, Shape.BUTTON_BAR, LabelPos.INSIDE))
        add(e(ControlId.BAR4, 603.5f, 220f, 13f, 23f, Shape.BUTTON_BAR, LabelPos.INSIDE))

        for (i in 0 until 16) {
            val x = padX[i % 8]
            val y = if (i < 8) PAD_Y_TOP else PAD_Y_BOTTOM
            add(e(ControlId.pad(i), x, y, PAD_SIZE, PAD_SIZE, Shape.PAD, LabelPos.NONE))
        }
    }

    val texts: List<PanelText> = listOf(
        PanelText("Sample", 278f, 68f, 11f, bold = true),
        PanelText("Filter", 359f, 68f, 11f, bold = true),
        PanelText("Modulation", 438.5f, 68f, 11f, bold = true),
        PanelText("Amp/EG", 515.5f, 68f, 11f, bold = true),
        PanelText("Insert Fx", 592.5f, 68f, 11f, bold = true),
        // Brand area: the original wordmark/logo is NOT reproduced; see docs/HARDWARE_REFERENCE.md
        PanelText("electribe sampler", 470f, 32f, 17f, bold = true),
        PanelText("MUSIC PRODUCTION STATION", 433f, 45f, 5f),
        PanelText("UNOFFICIAL SIMULATOR", 600f, 36f, 6f, bold = true),
    )

    private val byId = elements.associateBy { it.id }
    fun element(id: ControlId): PanelElement = byId.getValue(id)

    /** Hit test in normalised panel coordinates; pads/knobs get a little extra touch slop. */
    fun hitTest(x: Float, y: Float, slop: Float = 0.004f): ControlId? {
        var best: PanelElement? = null
        var bestD = Float.MAX_VALUE
        for (el in elements) {
            if (el.shape == Shape.LCD) continue
            if (el.contains(x, y, slop)) {
                val d = (el.cx - x) * (el.cx - x) + (el.cy - y) * (el.cy - y)
                if (d < bestD) { bestD = d; best = el }
            }
        }
        return best?.id
    }
}
