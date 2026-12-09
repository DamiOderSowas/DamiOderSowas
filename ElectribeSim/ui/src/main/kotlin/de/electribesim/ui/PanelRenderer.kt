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
    val body = Color(0xFFB03A4A)
    val bodyLight = Color(0xFFC04A5A)
    val bodyDark = Color(0xFF8E2A3A)
    val print = Color(0xFFF4ECEE)
    val rubber = Color(0xFF3A2C31)
    val rubberEdge = Color(0xFF594449)
    val padBody = Color(0xFF2E2729)
    val knobLight = Color(0xFFB8B8B8)
    val knobDark = Color(0xFF6A6A6A)
    val knobRed = Color(0xFFC6404E)
    val knobRedDark = Color(0xFF85202C)
    val lcdBg = Color(0xFF2E46E6)
    val lcdBgDark = Color(0xFF1E2FB0)
    val lcdText = Color(0xFFF2F4FF)
    val touchpad = Color(0xFF141213)
    val ledRed = Color(0xFFFF2A2A)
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
            Brush.verticalGradient(listOf(PanelColors.bodyLight, PanelColors.body, PanelColors.body), g.y(0f), g.y(0f) + g.height),
            Offset(g.x(0f), g.y(0f)), Size(g.width, g.height - g.len(0.003f)), CornerRadius(r, r),
        )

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
                drawCircle(Color.Black.copy(alpha = 0.35f), rad * 1.02f, Offset(cx + rad * 0.06f, cy + rad * 0.1f))
                drawCircle(Brush.radialGradient(
                    if (red) listOf(PanelColors.knobRed, PanelColors.knobRedDark) else listOf(PanelColors.knobLight, PanelColors.knobDark),
                    center = Offset(cx - rad * 0.3f, cy - rad * 0.35f), radius = rad * 1.5f), rad, Offset(cx, cy))
                drawCircle(Color.Black.copy(alpha = 0.25f), rad, Offset(cx, cy), style = Stroke(rad * 0.06f))
                val pos = fw.knobPosition(e.id)
                val ang = (-225f + 270f * pos) * (PI / 180.0).toFloat()
                drawLine(Color.White, Offset(cx + cos(ang) * rad * 0.25f, cy + sin(ang) * rad * 0.25f),
                    Offset(cx + cos(ang) * rad * 0.85f, cy + sin(ang) * rad * 0.85f), strokeWidth = rad * 0.13f, cap = StrokeCap.Round)
            }
            Shape.ENCODER_RED -> {
                val rad = w / 2
                drawCircle(Color.Black.copy(alpha = 0.35f), rad * 1.02f, Offset(cx + rad * 0.05f, cy + rad * 0.08f))
                drawCircle(Brush.radialGradient(listOf(PanelColors.knobRed, PanelColors.knobRedDark),
                    center = Offset(cx - rad * 0.3f, cy - rad * 0.35f), radius = rad * 1.6f), rad, Offset(cx, cy))
                // knurl
                for (k in 0 until 24) {
                    val a = valueRotation + k * (2 * PI / 24).toFloat()
                    drawLine(PanelColors.knobRedDark.copy(alpha = 0.7f), Offset(cx + cos(a) * rad * 0.86f, cy + sin(a) * rad * 0.86f),
                        Offset(cx + cos(a) * rad * 0.98f, cy + sin(a) * rad * 0.98f), strokeWidth = rad * 0.05f)
                }
                val a = valueRotation - (PI / 2).toFloat()
                drawCircle(PanelColors.knobRedDark, rad * 0.1f, Offset(cx + cos(a) * rad * 0.6f, cy + sin(a) * rad * 0.6f))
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
                drawRoundRect(Color.Black.copy(alpha = 0.3f), tl + Offset(0f, h * 0.08f), Size(w, h), cr)
                drawRoundRect(ledColor?.let { lerpColor(PanelColors.rubber, it, 0.85f) } ?: PanelColors.rubber, tl, Size(w, h), cr)
                if (ledColor != null) drawRoundRect(ledColor.copy(alpha = 0.35f), tl - Offset(h * 0.15f, h * 0.15f), Size(w + h * 0.3f, h * 1.3f), cr, style = Stroke(h * 0.12f))
                drawRoundRect(PanelColors.rubberEdge, tl, Size(w, h), cr, style = Stroke(h * 0.06f))
                if (e.labelPos == LabelPos.INSIDE) textCentered(e.id.label, cx, cy, if (e.shape == Shape.BUTTON_BAR) labelSize * 1.3f else labelSize * 0.92f, false, PanelColors.print, w * 0.9f)
            }
            Shape.BUTTON_TRANSPORT -> {
                val cr = CornerRadius(w * 0.12f)
                drawRoundRect(Color.Black.copy(alpha = 0.35f), tl + Offset(0f, h * 0.05f), Size(w, h), cr)
                drawRoundRect(ledColor?.let { lerpColor(PanelColors.rubber, it, 0.9f) } ?: PanelColors.rubber, tl, Size(w, h), cr)
                drawRoundRect(PanelColors.rubberEdge, tl, Size(w, h), cr, style = Stroke(w * 0.04f))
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
                drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF3A3236), PanelColors.padBody), tl.y, tl.y + h), tl, Size(w, h), cr)
                drawRoundRect(Color.Black.copy(alpha = 0.5f), tl, Size(w, h), cr, style = Stroke(w * 0.02f))
                val lc = ledColor
                if (lc != null) {
                    drawCircle(Brush.radialGradient(listOf(lc.copy(alpha = 0.55f * lc.alpha), Color.Transparent), Offset(cx, cy), w * 0.42f), w * 0.42f, Offset(cx, cy))
                    drawCircle(lerpColor(lc, Color.White, 0.25f).copy(alpha = lc.alpha), w * 0.09f, Offset(cx, cy))
                } else {
                    drawCircle(Color(0xFF4A3A3E), w * 0.08f, Offset(cx, cy))
                }
            }
            Shape.LCD -> drawLcd(g, e, fw)
            Shape.TOUCHPAD -> {
                val cr = CornerRadius(w * 0.03f)
                drawRoundRect(Color(0xFF5A4248), tl - Offset(w * 0.02f, w * 0.02f), Size(w * 1.04f, h + w * 0.04f), CornerRadius(w * 0.04f))
                drawRoundRect(PanelColors.touchpad, tl, Size(w, h), cr)
                val grid = Color.White.copy(alpha = 0.05f)
                for (i in 1 until 4) {
                    drawLine(grid, Offset(tl.x + w * i / 4, tl.y), Offset(tl.x + w * i / 4, tl.y + h), 1f)
                    drawLine(grid, Offset(tl.x, tl.y + h * i / 4), Offset(tl.x + w, tl.y + h * i / 4), 1f)
                }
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
        drawRoundRect(Color(0xFFD8D8D8), tl - Offset(w * 0.035f, w * 0.035f), Size(w * 1.07f, h + w * 0.07f), CornerRadius(w * 0.03f))
        drawRoundRect(Color(0xFF101010), tl - Offset(w * 0.015f, w * 0.015f), Size(w * 1.03f, h + w * 0.03f), CornerRadius(w * 0.015f))
        val lcd = fw.lcd()
        if (lcd.blank) { drawRect(Color(0xFF0A0C20), tl, Size(w, h)); return }
        drawRect(Brush.verticalGradient(listOf(PanelColors.lcdBg, PanelColors.lcdBgDark), tl.y, tl.y + h), tl, Size(w, h))
        val c = PanelColors.lcdText
        val pad = w * 0.04f
        val maxW = (w - 2 * pad).toInt()
        // header bar
        drawRect(c.copy(alpha = 0.9f), tl, Size(w, h * 0.17f))
        textLeft(lcd.header, tl.x + pad, tl.y + h * 0.085f, h * 0.12f, true, PanelColors.lcdBgDark, mono = true, maxW = maxW)
        textLeft(lcd.title, tl.x + pad, tl.y + h * 0.36f, h * 0.2f, true, c, maxW = maxW)
        textLeft(lcd.value, tl.x + pad, tl.y + h * 0.6f, h * 0.15f, false, c, maxW = maxW)
        if (lcd.bar >= 0f) {
            val by = tl.y + h * 0.74f
            drawRect(c.copy(alpha = 0.35f), Offset(tl.x + pad, by), Size(w - 2 * pad, h * 0.05f))
            drawRect(c, Offset(tl.x + pad, by), Size((w - 2 * pad) * lcd.bar.coerceIn(0f, 1f), h * 0.05f))
            if (lcd.originalMark >= 0f) {
                val mx = tl.x + pad + (w - 2 * pad) * lcd.originalMark.coerceIn(0f, 1f)
                val p = Path().apply { moveTo(mx, by + h * 0.06f); lineTo(mx - h * 0.035f, by + h * 0.12f); lineTo(mx + h * 0.035f, by + h * 0.12f); close() }
                drawPath(p, c)
            }
        }
        if (lcd.footer.isNotEmpty()) textLeft(lcd.footer, tl.x + pad, tl.y + h * 0.9f, h * 0.1f, false, c.copy(alpha = 0.85f), maxW = maxW)
    }

    private fun lerpColor(a: Color, b: Color, t: Float) = Color(
        a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, a.alpha + (b.alpha - a.alpha) * t)
}
