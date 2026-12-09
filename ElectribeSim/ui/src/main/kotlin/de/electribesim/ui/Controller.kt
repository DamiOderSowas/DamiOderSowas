package de.electribesim.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.electribesim.engine.NativeEngine
import de.electribesim.firmware.EngineBridge
import de.electribesim.firmware.Firmware
import de.electribesim.firmware.Json
import de.electribesim.firmware.Lesson
import de.electribesim.firmware.LessonCatalog
import de.electribesim.firmware.LessonRunner
import de.electribesim.firmware.Limits
import de.electribesim.firmware.Param
import de.electribesim.firmware.PatternData
import de.electribesim.firmware.PatternField
import de.electribesim.firmware.Project
import de.electribesim.firmware.StepData
import java.io.File

data class SampleEntry(val number: Int, val name: String, val category: String, val subcategory: String, val rootNote: Int)
data class DemoEntry(val file: String, val name: String, val style: String, val tempo: Double)
class Preset(val name: String, val category: String, val data: Map<String, Any?>)

enum class ExtScreen { MIXER, SAMPLES, SONG, PROJECTS, EXPORT, KICK, SYNTH, TRAINING, MIDI, SETTINGS }

/** App settings that are not part of a project. */
class AppSettings {
    var language = "de"
    var lowLatency = true
    var bufferBursts = 2
    var lastProject = ""
}

/**
 * Glue between UI, firmware and engine. All methods run on the UI thread.
 * [engine] is null when no native library is available (UI previews).
 */
class AppController(val platform: Platform, val engine: NativeEngine?) {
    private val bridge: EngineBridge = engine ?: NullEngine()

    var fw by mutableStateOf(Firmware(Project(), bridge))
        private set
    /** Incremented every frame: drawing code reads it to redraw. */
    var frame by mutableLongStateOf(0L)
        private set
    var extended by mutableStateOf(false)
    var screen by mutableStateOf<ExtScreen?>(null)
    var runner by mutableStateOf<LessonRunner?>(null)
        private set
    var toast by mutableStateOf<String?>(null)
    private var toastUntil = 0L
    var revision by mutableIntStateOf(0)     // bump to refresh lists
        private set
    val settings = AppSettings()
    var audioRunning = false; private set
    var samplesLoaded = 0; private set

    val samples: List<SampleEntry>
    val demoPatterns: List<DemoEntry>
    val demoSongs: List<DemoEntry>
    val kickPresets: List<Preset>
    val synthPresets: List<Preset>
    val lessons: List<Lesson>
    val userSampleNames = HashMap<Int, String>()

    private val projectsDir get() = File(platform.storageDir, "projects").apply { mkdirs() }
    private val userSamplesDir get() = File(platform.storageDir, "samples").apply { mkdirs() }
    val exportDir get() = File(platform.storageDir, "export").apply { mkdirs() }

    init {
        val idx = Json.parse(platform.readAsset("soundbank/index.json")) as Map<*, *>
        samples = (idx["samples"] as List<*>).map {
            val m = it as Map<*, *>
            SampleEntry((m["number"] as Number).toInt(), m["name"] as String, m["category"] as String,
                m["subcategory"] as? String ?: "", (m["root_note"] as? Number)?.toInt() ?: 60)
        }
        fun demos(path: String) = (Json.parse(platform.readAsset(path)) as List<*>).map {
            val m = it as Map<*, *>
            DemoEntry(m["file"] as String, m["name"] as String, m["style"] as String, (m["tempo"] as Number).toDouble())
        }
        demoPatterns = demos("patterns_index.json")
        demoSongs = demos("songs_index.json")
        fun presets(path: String) = ((Json.parse(platform.readAsset(path)) as Map<*, *>)["presets"] as List<*>).map {
            @Suppress("UNCHECKED_CAST") val m = it as Map<String, Any?>
            Preset(m["name"] as String, m["category"] as? String ?: (m["mode"]?.toString() ?: ""), (m["params"] as? Map<String, Any?>) ?: m)
        }
        kickPresets = presets("presets/kick_presets.json")
        synthPresets = presets("presets/synth_presets.json")
        lessons = LessonCatalog.parse(platform.readAsset("lessons/lessons.json"))
        loadSettings()
        installFirmware(Project())
    }

    // ------------------------------------------------------------------ lifecycle

    /** Load sounds, start audio. Call once (background thread is fine for the soundbank). */
    fun startEngine() {
        val e = engine ?: return
        samplesLoaded = platform.loadSoundbank(e)
        // user samples persisted as WAV in storage/samples/NNN.wav
        userSamplesDir.listFiles { f -> f.extension == "wav" }?.forEach { f ->
            val n = f.nameWithoutExtension.substringBefore('_').toIntOrNull() ?: return@forEach
            if (e.loadSampleFile(n, f.absolutePath)) userSampleNames[n] = f.nameWithoutExtension.substringAfter('_', "User $n")
        }
        reloadAllPatternsIntoEngine()
        audioRunning = e.start(settings.lowLatency, settings.bufferBursts)
    }

    fun pauseAudio() { engine?.stopAudio(); audioRunning = false }
    fun resumeAudio() { val e = engine ?: return; audioRunning = e.start(settings.lowLatency, settings.bufferBursts) }

    fun onFrame() {
        engine?.pollStatus()
        fw.tick()
        runner?.checkState()
        frame++
        if (toast != null && System.currentTimeMillis() > toastUntil) toast = null
    }

    fun haptic(strong: Boolean = false) { if (fw.project.global.haptics) platform.haptic(strong) }

    fun showToast(msg: String) { toast = msg; toastUntil = System.currentTimeMillis() + 2500 }

    private fun installFirmware(p: Project) {
        runner?.close(); runner = null
        val f = Firmware(p, bridge)
        f.sampleName = ::sampleName
        S.lang = settings.language
        p.global.language = settings.language
        fw = f
        revision++
    }

    private fun reloadAllPatternsIntoEngine() {
        for (i in 0 until Limits.PATTERNS) bridge.loadPattern(i, fw.project.patterns[i])
        bridge.loadPattern(fw.slot, fw.pattern)
        bridge.selectPattern(fw.slot, true)
    }

    fun sampleName(n: Int): String = userSampleNames[n] ?: samples.getOrNull(n - 1)?.takeIf { it.number == n }?.name
        ?: samples.firstOrNull { it.number == n }?.name ?: if (n >= Limits.USER_SAMPLE_START) "User $n" else "—"

    // ------------------------------------------------------------------ projects

    fun newProject() { bridge.stop(); installFirmware(Project()); showToast(S["new"]) }

    fun listProjects(): List<String> = projectsDir.listFiles { f -> f.extension == "e2sim" }?.map { it.nameWithoutExtension }?.sorted() ?: emptyList()

    fun saveProject(name: String) {
        val clean = name.trim().ifEmpty { "Projekt" }.replace(Regex("[^A-Za-z0-9 _-]"), "_")
        fw.project.name = clean
        File(projectsDir, "$clean.e2sim").writeText(Json.write(fw.project.toJson(), 1))
        settings.lastProject = clean; saveSettings()
        revision++
        showToast(S["project_saved"] + ": " + clean)
    }

    fun loadProject(name: String) {
        val f = File(projectsDir, "$name.e2sim")
        if (!f.exists()) return
        bridge.stop()
        installFirmware(Project.fromJson(Json.parse(f.readText())))
        reloadAllPatternsIntoEngine()
        settings.lastProject = name; saveSettings()
        showToast(S["project_loaded"] + ": " + name)
    }

    fun deleteProject(name: String) { File(projectsDir, "$name.e2sim").delete(); revision++ }

    fun loadDemoPattern(d: DemoEntry, slot: Int) {
        val p = PatternData.fromJson(Json.parse(platform.readAsset("patterns/${d.file}")))
        fw.storePattern(slot, p)
        revision++
    }

    /** Loads all demo patterns into slots 1..n (the "factory" set of this simulator). */
    fun loadAllDemoPatterns() {
        demoPatterns.forEachIndexed { i, d -> if (i < Limits.PATTERNS) loadDemoPattern(d, i) }
        showToast("${demoPatterns.size} ${S["demo_patterns"]}")
    }

    // ------------------------------------------------------------------ song mode (extension)

    var songName by mutableStateOf<String?>(null)
        private set
    var songSections by mutableStateOf<List<String>>(emptyList())
        private set
    val songFirstSlot = 200

    fun loadSong(d: DemoEntry) {
        val text = platform.readAsset("songs/${d.file}")
        val j = Json.parse(text) as Map<*, *>
        (j["patterns"] as List<*>).forEachIndexed { i, pj -> fw.project.patterns[songFirstSlot + i] = PatternData.fromJson(pj) }
        songSections = (j["sections"] as List<*>).map { s -> (s as Map<*, *>).let { "${it["name"]} ×${it["repeats"]}" } }
        val ok = engine?.loadSong(text, songFirstSlot) ?: false
        songName = if (ok) d.name else null
        if (!ok) showToast(S["failed"] + ": " + (engine?.lastError ?: "no engine"))
    }

    fun playSong() { engine?.playSong() }
    fun songSection(): Int = engine?.songSection() ?: -1

    // ------------------------------------------------------------------ export

    fun exportPattern(loops: Int, format: Int): String? {
        val e = engine ?: return null
        e.loadPattern(fw.slot, fw.pattern)
        val f = File(exportDir, "${safe(fw.pattern.name)}_P%03d.wav".format(fw.slot + 1))
        return if (e.exportPatternWav(fw.slot, loops, f.absolutePath, format)) platform.publishExport(f, "audio/wav") else null
    }

    fun exportStems(loops: Int, format: Int): Int {
        val e = engine ?: return 0
        e.loadPattern(fw.slot, fw.pattern)
        val dir = File(exportDir, "${safe(fw.pattern.name)}_stems").apply { mkdirs() }
        var n = 0
        for (p in 0 until 16) {
            if (!fw.pattern.parts[p].hasSteps() || fw.pattern.isMuted(p)) continue
            val f = File(dir, "part%02d_%s.wav".format(p + 1, safe(sampleName(fw.pattern.parts[p][Param.SAMPLE]))))
            if (e.exportPatternWav(fw.slot, loops, f.absolutePath, format, soloPart = p)) { platform.publishExport(f, "audio/wav"); n++ }
        }
        return n
    }

    fun exportSong(format: Int): String? {
        val e = engine ?: return null
        if (songName == null) return null
        val f = File(exportDir, "${safe(songName!!)}.wav")
        return if (e.exportSongWav(f.absolutePath, format)) platform.publishExport(f, "audio/wav") else null
    }

    fun exportMidi(loops: Int): String? {
        val e = engine ?: return null
        e.loadPattern(fw.slot, fw.pattern)
        val f = File(exportDir, "${safe(fw.pattern.name)}_P%03d.mid".format(fw.slot + 1))
        return if (e.exportMidi(fw.slot, loops, f.absolutePath)) platform.publishExport(f, "audio/midi") else null
    }

    private fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { "pattern" }

    // ------------------------------------------------------------------ kick designer / synth / samples

    /** Renders a kick into a user slot, stores it as WAV and returns success. */
    fun renderKick(params: Map<String, Any?>, slot: Int, name: String, seed: Int = 1): Boolean {
        val e = engine ?: return false
        if (!e.renderKick(slot, Json.write(params), seed)) return false
        persistUserSample(slot, name)
        return true
    }

    fun renderSynth(patch: Map<String, Any?>, note: Int, gate: Float, slot: Int, name: String): Boolean {
        val e = engine ?: return false
        if (!e.renderSynth(slot, Json.write(patch), note, gate)) return false
        persistUserSample(slot, name)
        return true
    }

    fun importWav(file: File, slot: Int): Boolean {
        val e = engine ?: return false
        if (!e.loadSampleFile(slot, file.absolutePath)) { showToast(S["failed"] + ": " + e.lastError); return false }
        persistUserSample(slot, file.nameWithoutExtension)
        return true
    }

    private fun persistUserSample(slot: Int, name: String) {
        val clean = name.replace(Regex("[^A-Za-z0-9 _-]"), "").take(24)
        userSamplesDir.listFiles { f -> f.name.startsWith("${slot}_") }?.forEach { it.delete() }
        engine?.saveSample(slot, File(userSamplesDir, "${slot}_$clean.wav").absolutePath)
        userSampleNames[slot] = clean
        revision++
    }

    fun nextFreeUserSlot(): Int = (Limits.USER_SAMPLE_START..999).firstOrNull { it !in userSampleNames } ?: 999

    fun preview(sample: Int, note: Int = 60) { engine?.preview(sample, note) }

    fun assignSample(sample: Int) { fw.setParamOf(fw.part, Param.SAMPLE, sample) }

    // ------------------------------------------------------------------ training

    fun startLesson(l: Lesson) {
        runner?.close()
        runner = LessonRunner(l, fw)
    }

    fun stopLesson() { runner?.close(); runner = null }

    // ------------------------------------------------------------------ settings

    fun setLanguage(l: String) { settings.language = l; S.lang = l; fw.project.global.language = l; saveSettings(); revision++ }

    private val settingsFile get() = File(platform.storageDir, "settings.json")

    fun saveSettings() {
        settingsFile.writeText(Json.write(linkedMapOf("language" to settings.language, "lowLatency" to settings.lowLatency,
            "bufferBursts" to settings.bufferBursts, "lastProject" to settings.lastProject)))
    }

    private fun loadSettings() {
        val f = settingsFile
        if (!f.exists()) return
        val m = runCatching { Json.parse(f.readText()) as Map<*, *> }.getOrNull() ?: return
        settings.language = m["language"] as? String ?: "de"
        settings.lowLatency = m["lowLatency"] as? Boolean ?: true
        settings.bufferBursts = (m["bufferBursts"] as? Number)?.toInt() ?: 2
        settings.lastProject = m["lastProject"] as? String ?: ""
    }

    // ------------------------------------------------------------------ MIDI input (extension)

    /** Channel voice messages: note on/off play part = channel; CC 7 = level of that part. */
    fun onMidi(msg: ByteArray) {
        if (msg.isEmpty()) return
        val status = msg[0].toInt() and 0xF0
        val ch = msg[0].toInt() and 0x0F
        val d1 = msg.getOrNull(1)?.toInt()?.and(0x7F) ?: return
        val d2 = msg.getOrNull(2)?.toInt()?.and(0x7F) ?: 0
        when {
            status == 0x90 && d2 > 0 -> bridge.noteOn(ch, d1, d2)
            status == 0x80 || (status == 0x90 && d2 == 0) -> bridge.noteOff(ch, d1)
            status == 0xB0 && d1 == 7 -> fw.setParamOf(ch, Param.LEVEL, d2)
            status == 0xB0 && d1 == 10 -> fw.setParamOf(ch, Param.PAN, d2 - 64)
            status == 0xB0 && d1 == 74 -> fw.setParamOf(ch, Param.CUTOFF, d2)
        }
    }
}

/** Engine stand-in for UI previews without native code: keeps transport state only. */
class NullEngine : EngineBridge {
    private var playing = false
    private var pattern = 0
    override fun play() { playing = true }
    override fun stop() { playing = false }
    override fun setTempo(bpm: Double) {}
    override fun setParam(part: Int, param: Param, value: Int) {}
    override fun setStep(part: Int, step: Int, data: StepData) {}
    override fun noteOn(part: Int, note: Int, velocity: Int) {}
    override fun noteOff(part: Int, note: Int) {}
    override fun allNotesOff() {}
    override fun selectPattern(slot: Int, immediate: Boolean) { pattern = slot }
    override fun loadPattern(slot: Int, pattern: PatternData) {}
    override fun setMute(part: Int, muted: Boolean) {}
    override fun setSolo(part: Int) {}
    override fun mfxTouch(x: Float, y: Float, down: Boolean) {}
    override fun setMfxType(type: Int) {}
    override fun setMfxHold(on: Boolean) {}
    override fun setMotion(lane: Int, part: Int, param: Param, step: Int, value: Int) {}
    override fun clearMotion(part: Int, param: Param?) {}
    override fun setPatternValue(field: PatternField, value: Int) {}
    override fun setMasterVolume(v: Float) {}
    override fun touchKey(part: Int, x: Float, y: Float, down: Boolean) {}
    override fun setTouchMode(mode: Int) {}
    override fun setChainEnabled(on: Boolean) {}
    override fun jumpToStep(step: Int) {}
    override fun setPolyphony(voices: Int) {}
    override fun currentStep() = 0
    override fun stepFraction() = 0f
    override fun isPlaying() = playing
    override fun currentPattern() = pattern
    override fun partTriggerCount(part: Int) = 0
    override fun partPeak(part: Int) = 0f
}
