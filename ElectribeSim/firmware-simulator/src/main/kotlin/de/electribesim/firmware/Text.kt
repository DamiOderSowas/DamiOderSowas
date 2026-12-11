package de.electribesim.firmware

import kotlin.math.abs
import kotlin.time.TimeSource

// Platform-neutral replacements for String.format / System.currentTimeMillis, so the firmware
// and the shared UI compile for the JVM (Android, desktop tests) and for WebAssembly (browser).

/** Zero-padded decimal, like "%0{width}d". */
fun Int.zp(width: Int): String = if (this < 0) "-" + (-this).toString().padStart(width - 1, '0') else toString().padStart(width, '0')

/** Fixed-point decimal with half-up rounding, like "%.{decimals}f". */
fun Double.fx(decimals: Int): String {
    if (isNaN()) return "NaN"
    if (isInfinite()) return if (this > 0) "Infinity" else "-Infinity"
    var p = 1L
    repeat(decimals) { p *= 10 }
    val scaled = (abs(this) * p + 0.5).toLong()
    val ip = scaled / p
    val s = if (decimals == 0) "$ip" else "$ip." + (scaled % p).toString().padStart(decimals, '0')
    return if (this < 0 && scaled != 0L) "-$s" else s
}

fun Float.fx(decimals: Int): String = toDouble().fx(decimals)

private val clockStart = TimeSource.Monotonic.markNow()

/** Milliseconds on a monotonic clock (only differences and blink phases are used). */
fun nowMillis(): Long = clockStart.elapsedNow().inWholeMilliseconds
