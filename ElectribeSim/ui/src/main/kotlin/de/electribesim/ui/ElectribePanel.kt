package de.electribesim.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.rememberTextMeasurer
import de.electribesim.firmware.Param
import de.electribesim.firmware.nowMillis
import de.electribesim.hardware.ControlId
import de.electribesim.hardware.ControlKind
import de.electribesim.hardware.HardwareLayout
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/** View transform of the panel (pinch zoom + pan; double tap on free panel area resets). */
class PanelViewState {
    var zoom by mutableFloatStateOf(1f)
    var panX by mutableFloatStateOf(0f)
    var panY by mutableFloatStateOf(0f)
    var touchPoint by mutableStateOf<Offset?>(null)
    var valueRotation by mutableFloatStateOf(0f)
    fun reset() { zoom = 1f; panX = 0f; panY = 0f }

    fun geometry(w: Float, h: Float): PanelGeometry {
        val fitW = min(w, h / HardwareLayout.HEIGHT) * 0.985f
        val pw = fitW * zoom
        val ox = (w - pw) / 2 + panX
        val oy = (h - pw * HardwareLayout.HEIGHT) / 2 + panY
        return PanelGeometry(ox, oy, pw)
    }
}

private class Tracked(val control: ControlId?, var last: Offset, val start: Offset) {
    var accum = 0f
}

/**
 * The interactive device. Every control on the panel is operable:
 * buttons/pads (press + release, multitouch), knobs (vertical drag),
 * the value encoder (drag = detents), and the touch pad (x/y).
 */
@Composable
fun ElectribePanel(ctrl: AppController, view: PanelViewState, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val renderer = remember(measurer) { PanelRenderer(measurer) }
    val fw = ctrl.fw
    Canvas(
        modifier.fillMaxSize().pointerInput(fw) {
            val tracked = HashMap<PointerId, Tracked>()
            var lastTapTime = 0L
            awaitPointerEventScope {
                while (true) {
                    val ev = awaitPointerEvent()
                    val g = view.geometry(size.width.toFloat(), size.height.toFloat())
                    for (ch in ev.changes) {
                        val nx = g.toNx(ch.position.x); val ny = g.toNy(ch.position.y)
                        when {
                            ch.pressed && !ch.previousPressed -> {
                                val id = HardwareLayout.hitTest(nx, ny)
                                tracked[ch.id] = Tracked(id, ch.position, ch.position)
                                if (id != null) {
                                    ch.consume()
                                    onDown(ctrl, view, id, nx, ny, ch.pressure)
                                } else if (tracked.count { it.value.control == null } == 1 &&
                                    ev.changes.size == 1 && nowMillis() - lastTapTime < 300) {
                                    view.reset()
                                }
                                if (id == null) lastTapTime = nowMillis()
                            }
                            ch.pressed && ch.previousPressed -> {
                                val t = tracked[ch.id] ?: continue
                                val id = t.control
                                if (id != null) {
                                    ch.consume()
                                    onDrag(ctrl, view, id, t, ch.position, nx, ny, g)
                                }
                                t.last = ch.position
                            }
                            !ch.pressed && ch.previousPressed -> {
                                val t = tracked.remove(ch.id) ?: continue
                                t.control?.let { onUp(ctrl, view, it, nx, ny) }
                            }
                        }
                    }
                    // pinch / pan with fingers on free panel area
                    val free = ev.changes.filter { tracked[it.id]?.control == null && it.pressed }
                    if (free.size >= 2 && ev.type == PointerEventType.Move) {
                        val a = free[0]; val b = free[1]
                        val d0 = hypot(a.previousPosition.x - b.previousPosition.x, a.previousPosition.y - b.previousPosition.y)
                        val d1 = hypot(a.position.x - b.position.x, a.position.y - b.position.y)
                        if (d0 > 10f) {
                            val nz = (view.zoom * d1 / d0).coerceIn(1f, 3.5f)
                            val cx = (a.position.x + b.position.x) / 2; val cy = (a.position.y + b.position.y) / 2
                            val k = nz / view.zoom
                            view.panX = cx - size.width / 2f - (cx - size.width / 2f - view.panX) * k
                            view.panY = cy - size.height / 2f - (cy - size.height / 2f - view.panY) * k
                            view.zoom = nz
                        }
                        free.forEach { it.consume() }
                    } else if (free.size == 1 && view.zoom > 1f && ev.type == PointerEventType.Move) {
                        val c = free[0]
                        view.panX += c.position.x - c.previousPosition.x
                        view.panY += c.position.y - c.previousPosition.y
                    }
                }
            }
        }
    ) {
        @Suppress("UNUSED_VARIABLE") val tick = ctrl.frame   // redraw every frame
        val g = view.geometry(size.width, size.height)
        val hl = ctrl.runner?.highlights()?.toSet() ?: emptySet()
        try { renderer.draw(this, g, fw, nowMillis(), hl, view.touchPoint, view.valueRotation) } catch (t: Throwable) { onUiError("draw", t); throw t }
    }
}

private fun touchXY(nx: Float, ny: Float): Offset {
    val e = HardwareLayout.element(ControlId.TOUCHPAD)
    return Offset(((nx - e.left) / e.w).coerceIn(0f, 1f), (1f - (ny - e.top) / e.h).coerceIn(0f, 1f))
}

private fun onDown(ctrl: AppController, view: PanelViewState, id: ControlId, nx: Float, ny: Float, pressure: Float) {
    val fw = ctrl.fw
    when (id.kind) {
        ControlKind.TOUCHPAD -> {
            val p = touchXY(nx, ny)
            view.touchPoint = p
            fw.touch(p.x, p.y, true)
        }
        ControlKind.KNOB, ControlKind.ENCODER, ControlKind.DISPLAY -> Unit
        ControlKind.PAD -> {
            // velocity: pressure when the screen reports it, otherwise distance from the pad centre
            val e = HardwareLayout.element(id)
            val d = (abs(nx - e.cx) / (e.w / 2) + abs(ny - e.cy) / (e.h / 2)) / 2
            val vel = if (pressure in 0.05f..0.99f) (pressure * 127).roundToInt() else (127 - d * 60).roundToInt()
            fw.padPress(id.padIndex, vel.coerceIn(1, 127))
            ctrl.haptic()
        }
        ControlKind.BUTTON -> {
            fw.press(id)
            ctrl.haptic()
        }
    }
}

private fun onDrag(ctrl: AppController, view: PanelViewState, id: ControlId, t: Tracked, pos: Offset, nx: Float, ny: Float, g: PanelGeometry) {
    val fw = ctrl.fw
    when (id.kind) {
        ControlKind.TOUCHPAD -> {
            val p = touchXY(nx, ny)
            view.touchPoint = p
            fw.touch(p.x, p.y, true)
        }
        ControlKind.ENCODER -> {
            // one detent per 2.2 % of the panel width of vertical (or horizontal) movement
            val dy = (t.last.y - pos.y) + (pos.x - t.last.x)
            t.accum += dy / (g.width * 0.022f)
            val n = t.accum.toInt()
            if (n != 0) {
                t.accum -= n
                fw.turn(id, n)
                view.valueRotation += n * 0.26f
                ctrl.haptic()
            }
        }
        ControlKind.KNOB -> {
            val sens = ctrl.fw.project.global.knobSensitivity
            val dy = (t.last.y - pos.y) / g.width * sens
            val p = fw.knobParam(id)
            val stepped = p == null || p == Param.SAMPLE || p == Param.MOD_TYPE || p == Param.IFX_TYPE || p == Param.REVERSE
            t.accum += if (stepped) dy / 0.018f else dy / 0.25f * ((p?.max ?: 127) - (p?.min ?: 0))
            val n = t.accum.toInt()
            if (n != 0) { t.accum -= n; fw.turn(id, n) }
        }
        else -> Unit
    }
}

private fun onUp(ctrl: AppController, view: PanelViewState, id: ControlId, nx: Float, ny: Float) {
    val fw = ctrl.fw
    when (id.kind) {
        ControlKind.TOUCHPAD -> {
            val p = touchXY(nx, ny)
            fw.touch(p.x, p.y, false)
            view.touchPoint = null
        }
        ControlKind.BUTTON, ControlKind.PAD -> fw.release(id)
        else -> Unit
    }
}
