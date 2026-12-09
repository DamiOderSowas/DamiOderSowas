package de.electribesim.firmware

import java.io.File
import kotlin.test.*

/** Shared JSON formats: Kotlin must read everything the content generator writes. */
class ContentTest {
    private val root = File(System.getProperty("e2.root") ?: "..")
    private val assets = File(root, "app/src/main/assets")

    @Test fun allDemoPatternsParseAndRoundTrip() {
        val files = File(assets, "patterns").listFiles { f -> f.extension == "json" }!!.sorted()
        assertTrue(files.size >= 50, "need >= 50 demo patterns, got ${files.size}")
        for (f in files) {
            val p = PatternData.fromJson(Json.parse(f.readText()))
            assertTrue(p.tempo in 150.0..220.0, "${f.name}: tempo ${p.tempo}")
            assertTrue(p.parts.any { it.hasSteps() }, "${f.name}: empty")
            val again = PatternData.fromJson(Json.parse(Json.write(p.toJson())))
            assertEquals(Json.write(p.toJson()), Json.write(again.toJson()), f.name)
        }
    }

    @Test fun paramsMatchCppHeader() {
        val h = File(root, "audio-engine/include/e2/Params.h").readText()
        val rx = Regex("""\{"(\w+)",\s*"([^"]+)",\s*(-?\d+),\s*(-?\d+),\s*(-?\d+),\s*(true|false)\s*\}""")
        val rows = rx.findAll(h).map { it.groupValues.drop(1) }.toList()
        assertEquals(Param.values().size, rows.size)
        Param.values().zip(rows).forEach { (p, r) ->
            assertEquals(listOf(p.key, p.label, "${p.min}", "${p.max}", "${p.def}", "${p.motion}"), r)
        }
        val e = File(root, "audio-engine/include/e2/Engine.h").readText()
        val pf = Regex("""enum PatternField[^{]*\{([^}]*)\}""").find(e)!!.groupValues[1]
            .split(',').map { it.trim().removePrefix("PF_") }.filter { it.isNotEmpty() }
        assertEquals(PatternField.values().map { it.name }, pf)
    }

    @Test fun tablesMatchCpp() {
        val fx = File(root, "audio-engine/src/Effects.cpp").readText()
        Tables.IFX_NAMES.forEach { assertTrue("\"$it\"" in fx, "IFX $it missing in C++") }
        Tables.MFX_NAMES.forEach { assertTrue("\"$it\"" in fx, "MFX $it missing in C++") }
        assertEquals(38, Tables.IFX_NAMES.size)
        assertEquals(32, Tables.MFX_NAMES.size)
        assertEquals(72, Tables.MOD_NAMES.size)
        assertEquals(50, Tables.GATE_ARP_NAMES.size)
        assertEquals(Tables.SCALE_NAMES.size, Tables.SCALES.size)
        val t = File(root, "audio-engine/src/Tables.cpp").readText()
        Tables.SCALE_NAMES.forEach { assertTrue("\"$it\"" in t, "scale $it missing in C++") }
    }

    @Test fun presetsPresent() {
        val k = Json.parse(File(assets, "presets/kick_presets.json").readText()).obj()["presets"].list()
        val s = Json.parse(File(assets, "presets/synth_presets.json").readText()).obj()["presets"].list()
        assertTrue(k.size >= 50); assertTrue(s.size >= 50)
    }
}
