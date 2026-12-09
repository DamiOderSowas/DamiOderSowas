package de.electribesim.engine

import de.electribesim.firmware.Firmware
import de.electribesim.firmware.Json
import de.electribesim.firmware.PatternData
import de.electribesim.firmware.Project
import de.electribesim.hardware.ControlId
import java.io.File
import kotlin.math.abs
import kotlin.test.*

/** Firmware -> JNI -> C++ engine, on the host (no Oboe: offline rendering). */
class NativeEngineTest {
    private val root = File(System.getProperty("e2.root"))
    private val assets = File(root, "app/src/main/assets")

    companion object {
        init { NativeEngine.load(System.getProperty("e2.jniLib")) }
    }

    private fun rms(x: FloatArray) = Math.sqrt(x.sumOf { (it * it).toDouble() } / x.size)

    @Test fun commandCodesMatchCpp() {
        val h = File(root, "audio-engine/include/e2/Engine.h").readText()
        val body = Regex("""enum CmdType[^{]*\{(.*?)\};""", RegexOption.DOT_MATCHES_ALL).find(h)!!.groupValues[1]
        val names = Regex("""\b(C_[A-Z_]+)\b""").findAll(body.lines().joinToString("\n") { it.substringBefore("//") })
            .map { it.value }.toList()
        assertEquals(NativeEngine.COMMAND_NAMES, names)
        assertEquals(NativeEngine.C_JUMP_STEP, names.indexOf("C_JUMP_STEP"))
    }

    @Test fun firmwareDrivesRealEngine() = NativeEngine().use { eng ->
        assertEquals(500, eng.loadSoundbankDir(File(assets, "soundbank").absolutePath), eng.lastError)
        assertFalse(eng.start(), "host build has no audio output")
        val fw = Firmware(Project(), eng)
        // part 1: sample 1 (kick), four on the floor via the sequencer
        fw.tap(ControlId.SEQUENCER)
        listOf(0, 4, 8, 12).forEach { fw.tap(ControlId.pad(it)) }
        fw.tap(ControlId.PLAY)
        val audio = eng.renderOffline(44100)!!
        eng.pollStatus()
        assertTrue(eng.isPlaying())
        assertTrue(rms(audio) > 0.02, "kick pattern silent: rms=${rms(audio)}")
        // mute part 1 -> silence after release tails
        fw.tap(ControlId.PART_MUTE); fw.tap(ControlId.PAD1)
        eng.renderOffline(44100)
        val muted = eng.renderOffline(22050)!!
        assertTrue(rms(muted) < 1e-3, "muted part still audible: ${rms(muted)}")
        fw.tap(ControlId.STOP)
        eng.pollStatus()
        assertFalse(eng.isPlaying())
    }

    @Test fun demoPatternRendersAndExports() = NativeEngine().use { eng ->
        eng.loadSoundbankDir(File(assets, "soundbank").absolutePath)
        val f = File(assets, "patterns").listFiles()!!.minByOrNull { it.name }!!
        val p = PatternData.fromJson(Json.parse(f.readText()))
        eng.loadPattern(3, p)
        val wav = File.createTempFile("e2sim", ".wav"); val mid = File.createTempFile("e2sim", ".mid")
        try {
            assertTrue(eng.exportPatternWav(3, 1, wav.absolutePath), eng.lastError)
            val bytes = wav.readBytes()
            assertEquals("RIFF", String(bytes, 0, 4)); assertEquals("WAVE", String(bytes, 8, 4))
            val seconds = (bytes.size - 44) / 4.0 / 44100
            val expected = p.length * 4 * 60.0 / p.tempo   // bars * 4 beats
            assertTrue(seconds > expected * 0.98 && seconds < expected + 3.0, "length $seconds s, pattern $expected s")
            assertTrue(eng.exportMidi(3, 1, mid.absolutePath), eng.lastError)
            assertEquals("MThd", String(mid.readBytes(), 0, 4))
        } finally { wav.delete(); mid.delete() }
    }

    @Test fun kickDesignerAndWaveform() = NativeEngine().use { eng ->
        val presets = Json.parse(File(assets, "presets/kick_presets.json").readText()) as Map<*, *>
        val first = (presets["presets"] as List<*>)[0] as Map<*, *>
        assertTrue(eng.renderKick(501, Json.write(first["params"])), eng.lastError)
        val info = eng.sampleInfo(501)
        assertTrue(info[0] > 4410, "kick too short: ${info[0]} frames")
        val wf = eng.sampleWaveform(501, 64)
        assertEquals(128, wf.size)
        assertTrue(wf.indices.filter { it % 2 == 1 }.maxOf { wf[it] } > 0.3f)
        eng.preview(501)
        assertTrue(abs(eng.renderOffline(4410)!!.maxOf { abs(it) }) > 0.05f)
    }

    @Test fun songLoadsAndPlays() = NativeEngine().use { eng ->
        eng.loadSoundbankDir(File(assets, "soundbank").absolutePath)
        val song = File(assets, "songs").listFiles()!!.minByOrNull { it.name }!!.readText()
        assertTrue(eng.loadSong(song, 200), eng.lastError)
        eng.playSong()
        eng.renderOffline(44100 * 2)
        eng.pollStatus()
        assertEquals(0, eng.songSection())
        assertTrue(eng.currentPattern() >= 200)
    }
}
