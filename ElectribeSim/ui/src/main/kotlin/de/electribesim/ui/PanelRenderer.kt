package de.electribesim.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import de.electribesim.firmware.Firmware
import de.electribesim.hardware.ControlId
import de.electribesim.hardware.HardwareLayout
import de.electribesim.hardware.LabelPos
import de.electribesim.hardware.LedColor
import de.electribesim.hardware.LedState
import de.electribesim.hardware.PanelElement
import de.electribesim.hardware.Shape
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Colours sampled from the reference photo of the red model. */
object PanelColors {
    val body = Color(0xFFA34958)
    val bodyLight = Color(0xFFAE5465)
    val bodyDark = Color(0xFF7A3341)
    val bodyShade = Color(0xFF8E3E4C)
    val print = Color(0xFFF3E9EC)
    val rubber = Color(0xFF3B3940)
    val rubberTop = Color(0xFF4A4850)
    val rubberEdge = Color(0xFF26242A)
    val padBody = Color(0xFF34282D)
    val padTop = Color(0xFF3E3035)
    val knobLight = Color(0xFFA9A9AB)
    val knobDark = Color(0xFF7E7D80)
    val knobSkirt = Color(0xFF3A2A30)
    val knobRed = Color(0xFFB85868)
    val knobRedDark = Color(0xFF8A3442)
    val lcdBg = Color(0xFF93A3C6)
    val lcdBgDark = Color(0xFF8292B6)
    val lcdBand = Color(0xFF3C3F5E)
    val lcdInk = Color(0xFF2E3250)
    val lcdText = Color(0xFFF0F2FA)
    val touchpad = Color(0xFF171617)
    val ledRed = Color(0xFFFF2D3A)
    val padLedOff = Color(0xFF55262E)
    val ledBlue = Color(0xFF3D6BFF)
    val ledPurple = Color(0xFFB04DFF)
    val ledWhite = Color(0xFFFFF4F4)
    val highlight = Color(0xFFFFD54A)

    fun led(s: LedState): Color? = when (s.color) {
        LedColor.OFF -> null
        LedColor.RED -> ledRed
        LedColor.BLUE -> ledBlue
        LedColor.PURPLE -> ledPurple
        LedColor.WHITE -> ledWhite
    }
}

/** Maps normalised panel coordinates to canvas pixels (fit + user zoom/pan). */
class PanelGeometry(val originX: Float, val originY: Float, val width: Float) {
    fun x(nx: Float) = originX + nx * width
    fun y(ny: Float) = originY + ny * width
    fun len(n: Float) = n * width
    fun toNx(px: Float) = (px - originX) / width
    fun toNy(py: Float) = (py - originY) / width
    val height get() = HardwareLayout.HEIGHT * width
}

/**
 * Draws the complete front panel from [HardwareLayout] and the firmware's LED / LCD
 * state. Text layouts are cached; nothing else is allocated per element per frame
 * except what Compose's draw API needs.
 */
class PanelRenderer(private val measurer: TextMeasurer) {
    private val textCache = HashMap<Long, TextLayoutResult>()
    private var cacheWidth = 0f

    private fun text(s: String, sizePx: Float, bold: Boolean, color: Color, maxWidth: Int = Int.MAX_VALUE, mono: Boolean = false): TextLayoutResult {
        val key = (s.hashCode().toLong() shl 32) xor (sizePx.toBits().toLong() * 31) xor (if (bold) 7L else 0L) xor
            (color.value.toLong() * 13) xor (if (mono) 101L else 0L) xor maxWidth.toLong()
        return textCache.getOrPut(key) {
            if (textCache.size > 600) textCache.clear()
            measurer.measure(
                s,
                TextStyle(color = color, fontSize = androidx.compose.ui.unit.TextUnit(sizePx / measurerDensity, androidx.compose.ui.unit.TextUnitType.Sp),
                    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                    fontFamily = if (mono) FontFamily.Monospace else FontFamily.SansSerif),
                maxLines = 1, overflow = TextOverflow.Clip,
                constraints = Constraints(maxWidth = maxWidth.coerceAtLeast(1)),
            )
        }
    }

    /** px per sp; set from the DrawScope before drawing */
    private var measurerDensity = 1f

    /** Centred text; shrinks the font (instead of clipping) when wider than [maxW]. */
    private fun DrawScope.textCentered(s: String, cx: Float, cy: Float, sizePx: Float, bold: Boolean, color: Color, maxW: Float = Float.MAX_VALUE) {
        var l = text(s, sizePx, bold, color)
        if (l.size.width > maxW) l = text(s, sizePx * maxW / l.size.width * 0.97f, bold, color)
        drawText(l, topLeft = Offset(cx - l.size.width / 2f, cy - l.size.height / 2f))
    }

    private fun DrawScope.textLeft(s: String, x: Float, cy: Float, sizePx: Float, bold: Boolean, color: Color, mono: Boolean = false, maxW: Int = Int.MAX_VALUE) {
        val l = text(s, sizePx, bold, color, maxW, mono)
        drawText(l, topLeft = Offset(x, cy - l.size.height / 2f))
    }

    fun draw(scope: DrawScope, g: PanelGeometry, fw: Firmware, timeMs: Long, highlights: Set<ControlId>, touchPoint: Offset?, valueRotation: Float) = with(scope) {
        measurerDensity = density * fontScale
        if (cacheWidth != g.width) { textCache.clear(); cacheWidth = g.width }
        val blinkOn = (timeMs / 250) % 2 == 0L

        // body
        val r = g.len(HardwareLayout.CORNER_RADIUS)
        drawRoundRect(PanelColors.bodyDark, Offset(g.x(0f), g.y(0f) + g.len(0.004f)), Size(g.width, g.height), CornerRadius(r, r))
        drawRoundRect(
            Brush.verticalGradient(listOf(PanelColors.bodyLight, PanelColors.body, PanelColors.body, PanelColors.bodyShade), g.y(0f), g.y(0f) + g.height),
            Offset(g.x(0f), g.y(0f)), Size(g.width, g.height - g.len(0.003f)), CornerRadius(r, r),
        )
        // light catches the top edge, the right side falls off slightly (as in the photo)
        drawRoundRect(Color.White.copy(alpha = 0.10f), Offset(g.x(0f), g.y(0f)), Size(g.width, g.height - g.len(0.003f)), CornerRadius(r, r), style = Stroke(g.len(0.0025f)))
        drawRoundRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.12f)), g.x(0f), g.x(0f) + g.width),
            Offset(g.x(0f), g.y(0f)), Size(g.width, g.height - g.len(0.003f)), CornerRadius(r, r))

        // printed texts
        for (t in HardwareLayout.texts) {
            val c = if (t.text == "UNOFFICIAL SIMULATOR") PanelColors.print.copy(alpha = 0.95f) else PanelColors.print
            textCentered(t.text, g.x(t.cx), g.y(t.cy), g.len(t.size), t.bold, c)
        }

        for (e in HardwareLayout.elements) drawElement(g, e, fw, blinkOn, timeMs, touchPoint, valueRotation)

        // lesson highlights
        for (id in highlights) {
            val e = HardwareLayout.element(id)
            val pulse = 0.55f + 0.45f * sin(timeMs / 180.0).toFloat()
            val pad = g.len(0.006f)
            drawRoundRect(PanelColors.highlight.copy(alpha = pulse), Offset(g.x(e.left) - pad, g.y(e.top) - pad),
                Size(g.len(e.w) + 2 * pad, g.len(e.h) + 2 * pad), CornerRadius(pad * 1.5f), style = Stroke(g.len(0.004f)))
        }
    }

    private fun DrawScope.drawElement(g: PanelGeometry, e: PanelElement, fw: Firmware, blinkOn: Boolean, timeMs: Long, touchPoint: Offset?, valueRotation: Float) {
        val cx = g.x(e.cx); val cy = g.y(e.cy)
        val w = g.len(e.w); val h = g.len(e.h)
        val tl = Offset(cx - w / 2, cy - h / 2)
        val led = fw.led(e.id)
        val ledColor = PanelColors.led(led)?.takeIf { !led.blink || blinkOn }?.copy(alpha = led.brightness.coerceIn(0f, 1f))
        val labelSize = g.len(6.2f / 640f)
        when (e.shape) {
            Shape.KNOB_LARGE, Shape.KNOB_SMALL, Shape.KNOB_RED -> {
                val red = e.shape == Shape.KNOB_RED
                val rad = w / 2
                // shadow + dark skirt ring around the cap
                drawCircle(Color.Black.copy(alpha = 0.30f), rad * 1.06f, Offset(cx + rad * 0.05f, cy + rad * 0.12f))
                drawCircle(if (red) PanelColors.knobRedDark else PanelColors.knobSkirt, rad, Offset(cx, cy))
                val cap = rad * 0.86f
                drawCircle(Brush.radialGradient(
                    if (red) listOf(PanelColors.knobRed, PanelColors.knobRedDark) else listOf(PanelColors.knobLight, PanelColors.knobDark),
                    center = Offset(cx - cap * 0.25f, cy - cap * 0.35f), radius = cap * 1.7f), cap, Offset(cx, cy))
                drawCircle(Color.White.copy(alpha = 0.10f), cap, Offset(cx, cy), style = Stroke(cap * 0.05f))
                val pos = fw.knobPosition(e.id)
                val ang = (-225f + 270f * pos) * (PI / 180.0).toFloat()
                drawLine(if (red) Color(0xFFF2D6DA) else Color(0xFFE6E6E8), Offset(cx + cos(ang) * cap * 0.35f, cy + sin(ang) * cap * 0.35f),
                    Offset(cx + cos(ang) * cap * 0.95f, cy + sin(ang) * cap * 0.95f), strokeWidth = cap * 0.08f, cap = StrokeCap.Round)
            }
            Shape.ENCODER_RED -> {
                val rad = w / 2
                drawCircle(Color.Black.copy(alpha = 0.30f), rad * 1.05f, Offset(cx + rad * 0.05f, cy + rad * 0.12f))
                drawCircle(PanelColors.knobRedDark, rad, Offset(cx, cy))
                drawCircle(Brush.radialGradient(listOf(PanelColors.knobRed, PanelColors.knobRedDark),
                    center = Offset(cx - rad * 0.3f, cy - rad * 0.4f), radius = rad * 1.8f), rad * 0.94f, Offset(cx, cy))
                drawCircle(Color.White.copy(alpha = 0.10f), rad * 0.94f, Offset(cx, cy), style = Stroke(rad * 0.04f))
                // finger dimple: shows the rotation
                val a = valueRotation - (PI / 2).toFloat()
                drawCircle(PanelColors.knobRedDark.copy(alpha = 0.8f), rad * 0.09f, Offset(cx + cos(a) * rad * 0.62f, cy + sin(a) * rad * 0.62f))
            }
            Shape.POWER -> {
                val rad = w / 2
                drawCircle(PanelColors.rubber, rad, Offset(cx, cy))
                drawCircle(PanelColors.rubberEdge, rad, Offset(cx, cy), style = Stroke(rad * 0.08f))
                val c = if (fw.powered) PanelColors.print else PanelColors.print.copy(alpha = 0.4f)
                drawArc(c, -60f, 300f, false, Offset(cx - rad * 0.45f, cy - rad * 0.45f), Size(rad * 0.9f, rad * 0.9f), style = Stroke(rad * 0.12f, cap = StrokeCap.Round))
                drawLine(c, Offset(cx, cy - rad * 0.6f), Offset(cx, cy - rad * 0.1f), rad * 0.12f, StrokeCap.Round)
            }
            Shape.BUTTON_SMALL, Shape.BUTTON_BAR, Shape.LED_SQUARE -> {
                val cr = CornerRadius(min(w, h) * 0.18f)
                if (ledColor != null) glow(ledColor, tl, w, h, cr, min(w, h) * 0.5f)
                drawRoundRect(Color.Black.copy(alpha = 0.35f), tl + Offset(0f, h * 0.10f), Size(w, h), cr)
                drawRoundRect(PanelColors.rubberEdge, tl, Size(w, h), cr)
                val top = ledColor?.let { lerpColor(PanelColors.rubberTop, it, 0.8f) } ?: PanelColors.rubberTop
                val bottom = ledColor?.let { lerpColor(PanelColors.rubber, it, 0.65f) } ?: PanelColors.rubber
                val inset = min(w, h) * 0.07f
                drawRoundRect(Brush.verticalGradient(listOf(top, bottom), tl.y, tl.y + h), tl + Offset(inset, inset * 0.6f),
                    Size(w - 2 * inset, h - 2 * inset), cr)
                val label = if (ledColor != null) Color.White else PanelColors.print.copy(alpha = 0.9f)
                if (e.labelPos == LabelPos.INSIDE) textCentered(e.id.label, cx, cy, if (e.shape == Shape.BUTTON_BAR) labelSize * 1.3f else labelSize * 0.92f, false, label, w * 0.86f)
            }
            Shape.BUTTON_TRANSPORT -> {
                val cr = CornerRadius(w * 0.12f)
                if (ledColor != null) glow(ledColor, tl, w, h, cr, w * 0.22f)
                drawRoundRect(Color.Black.copy(alpha = 0.4f), tl + Offset(0f, h * 0.06f), Size(w, h), cr)
                drawRoundRect(PanelColors.rubberEdge, tl, Size(w, h), cr)
                val top = ledColor?.let { lerpColor(PanelColors.rubberTop, it, 0.85f) } ?: PanelColors.rubberTop
                val bottom = ledColor?.let { lerpColor(PanelColors.rubber, it, 0.7f) } ?: PanelColors.rubber
                drawRoundRect(Brush.verticalGradient(listOf(top, bottom), tl.y, tl.y + h), tl + Offset(w * 0.04f, w * 0.03f), Size(w * 0.92f, h * 0.92f), cr)
                val ic = PanelColors.print
                val s = w * 0.16f
                when (e.id) {
                    ControlId.REC -> drawCircle(ic, s, Offset(cx, cy))
                    ControlId.STOP -> drawRect(ic, Offset(cx - s, cy - s), Size(2 * s, 2 * s))
                    ControlId.PLAY -> {
                        val p = Path().apply { moveTo(cx - s * 1.4f, cy - s); lineTo(cx - s * 0.1f, cy); lineTo(cx - s * 1.4f, cy + s); close() }
                        drawPath(p, ic)
                        drawRect(ic, Offset(cx + s * 0.3f, cy - s), Size(s * 0.4f, 2 * s))
                        drawRect(ic, Offset(cx + s * 1.0f, cy - s), Size(s * 0.4f, 2 * s))
                    }
                    else -> textCentered(e.id.label, cx, cy, labelSize * 1.45f, false, ic)
                }
            }
            Shape.PAD -> {
                val cr = CornerRadius(w * 0.06f)
                drawRoundRect(Color.Black.copy(alpha = 0.4f), tl + Offset(0f, h * 0.03f), Size(w, h), cr)
                drawRoundRect(Brush.verticalGradient(listOf(PanelColors.padTop, PanelColors.padBody), tl.y, tl.y + h), tl, Size(w, h), cr)
                drawRoundRect(Color.Black.copy(alpha = 0.55f), tl, Size(w, h), cr, style = Stroke(w * 0.02f))
                val lc = ledColor
                if (lc != null) {
                    // light diffused by the rubber: wide soft glow, bright core
                    drawCircle(Brush.radialGradient(listOf(lc.copy(alpha = 0.45f * lc.alpha), lc.copy(alpha = 0.12f * lc.alpha), Color.Transparent),
                        Offset(cx, cy), w * 0.45f), w * 0.45f, Offset(cx, cy))
                    drawCircle(Brush.radialGradient(listOf(lerpColor(lc, Color.White, 0.45f).copy(alpha = lc.alpha), lc.copy(alpha = 0.8f * lc.alpha), lc.copy(alpha = 0f)),
                        Offset(cx, cy), w * 0.13f), w * 0.13f, Offset(cx, cy))
                } else {
                    drawCircle(PanelColors.padLedOff, w * 0.075f, Offset(cx, cy))
                }
            }
            Shape.LCD -> drawLcd(g, e, fw)
            Shape.TOUCHPAD -> {
                val cr = CornerRadius(w * 0.03f)
                drawRoundRect(PanelColors.bodyDark, tl - Offset(w * 0.025f, w * 0.025f), Size(w * 1.05f, h + w * 0.05f), CornerRadius(w * 0.045f))
                drawRoundRect(Color(0xFF241B1E), tl - Offset(w * 0.012f, w * 0.012f), Size(w * 1.024f, h + w * 0.024f), CornerRadius(w * 0.035f))
                drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF1E1D1E), PanelColors.touchpad), tl.y, tl.y + h), tl, Size(w, h), cr)
                if (touchPoint != null) {
                    val p = Offset(tl.x + touchPoint.x * w, tl.y + (1 - touchPoint.y) * h)
                    drawCircle(Brush.radialGradient(listOf(PanelColors.ledRed.copy(alpha = 0.6f), Color.Transparent), p, w * 0.12f), w * 0.12f, p)
                }
            }
        }
        // labels outside the control
        when (e.labelPos) {
            LabelPos.ABOVE -> if (e.shape != Shape.KNOB_LARGE) textCentered(e.id.label, cx, cy - h / 2 - labelSize * 1.1f, labelSize, false, PanelColors.print)
            LabelPos.BELOW -> textCentered(e.id.label, cx, cy + h / 2 + labelSize * 1.15f, labelSize, false, PanelColors.print)
            else -> Unit
        }
    }

    private fun DrawScope.drawLcd(g: PanelGeometry, e: PanelElement, fw: Firmware) {
        val w = g.len(e.w); val h = g.len(e.h)
        val tl = Offset(g.x(e.left), g.y(e.top))
        // recess in the red body (no separate bezel), thin dark gap around the glass
        drawRoundRect(PanelColors.bodyDark, tl - Offset(w * 0.045f, w * 0.045f), Size(w * 1.09f, h + w * 0.09f), CornerRadius(w * 0.025f))
        drawRoundRect(PanelColors.bodyShade, tl - Offset(w * 0.035f, w * 0.03f), Size(w * 1.07f, h + w * 0.07f), CornerRadius(w * 0.02f))
        drawRect(Color(0xFF1A1820), tl - Offset(w * 0.008f, w * 0.008f), Size(w * 1.016f, h + w * 0.016f))
        val lcd = fw.lcd()
        if (lcd.blank) { drawRect(Color(0xFF2A2E3C), tl, Size(w, h)); return }
        drawRect(Brush.verticalGradient(listOf(PanelColors.lcdBg, PanelColors.lcdBgDark), tl.y, tl.y + h), tl, Size(w, h))
        val ink = PanelColors.lcdInk
        val c = PanelColors.lcdText
        val pad = w * 0.04f
        val maxW = (w - 2 * pad).toInt()
        // top line: dark text on the backlight
        textLeft(lcd.header, tl.x + pad, tl.y + h * 0.1f, h * 0.12f, false, ink, mono = true, maxW = maxW)
        // middle: inverted band with the main information
        val bandTop = tl.y + h * 0.2f
        val bandH = h * 0.6f
        drawRect(PanelColors.lcdBand, Offset(tl.x + w * 0.015f, bandTop), Size(w * 0.97f, bandH))
        textLeft(lcd.title, tl.x + pad, bandTop + bandH * 0.3f, h * 0.2f, true, c, mono = true, maxW = maxW)
        textLeft(lcd.value, tl.x + pad, bandTop + bandH * 0.64f, h * 0.13f, false, c, mono = true, maxW = maxW)
        if (lcd.bar >= 0f) {
            val by = bandTop + bandH * 0.82f
            drawRect(c.copy(alpha = 0.3f), Offset(tl.x + pad, by), Size(w - 2 * pad, h * 0.04f))
            drawRect(c, Offset(tl.x + pad, by), Size((w - 2 * pad) * lcd.bar.coerceIn(0f, 1f), h * 0.04f))
            if (lcd.originalMark >= 0f) {
                val mx = tl.x + pad + (w - 2 * pad) * lcd.originalMark.coerceIn(0f, 1f)
                val p = Path().apply { moveTo(mx, by + h * 0.045f); lineTo(mx - h * 0.03f, by + h * 0.09f); lineTo(mx + h * 0.03f, by + h * 0.09f); close() }
                drawPath(p, c)
            }
        }
        // bottom line: dark text on the backlight
        if (lcd.footer.isNotEmpty()) textLeft(lcd.footer, tl.x + pad, tl.y + h * 0.9f, h * 0.105f, false, ink, mono = true, maxW = maxW)
    }

    /** Soft LED halo around a lit button (a few widening, fading outlines). */
    private fun DrawScope.glow(c: Color, tl: Offset, w: Float, h: Float, cr: CornerRadius, spread: Float) {
        for (i in 1..4) {
            val d = spread * i / 4f
            drawRoundRect(c.copy(alpha = 0.16f * c.alpha * (5 - i) / 4f), tl - Offset(d, d), Size(w + 2 * d, h + 2 * d),
                CornerRadius(cr.x + d, cr.y + d))
        }
    }

    private fun lerpColor(a: Color, b: Color, t: Float) = Color(
        a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, a.alpha + (b.alpha - a.alpha) * t)
}
