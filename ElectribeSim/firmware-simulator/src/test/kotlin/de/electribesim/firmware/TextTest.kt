package de.electribesim.firmware

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

/** The platform-neutral formatters must match String.format (what the JVM build used before). */
class TextTest {
    @Test fun zeroPaddingMatchesFormat() {
        for (v in listOf(0, 1, 7, 42, 99, 100, 250, 999, 1000)) {
            assertEquals("%03d".format(v), v.zp(3)); assertEquals("%02d".format(v), v.zp(2))
        }
    }

    @Test fun fixedPointMatchesFormat() {
        val values = listOf(0.0, 0.04, 0.05, 0.25, 1.0, 9.95, 120.0, 133.333, 174.96, 220.05, 1999.5, -0.5, -12.345, 12000.0)
        for (v in values) for (d in 0..3) assertEquals(String.format(Locale.ROOT, "%.${d}f", v), v.fx(d), "$v/$d")
        assertEquals(String.format(Locale.ROOT, "%5.1f", 92.0), 92.0.fx(1).padStart(5))
    }
}
