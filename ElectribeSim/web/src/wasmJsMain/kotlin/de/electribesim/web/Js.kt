package de.electribesim.web

// Calls into globalThis.E2 (src/wasmJsMain/resources/e2bridge.mjs). Booleans travel as numbers.

internal fun e2Command(type: Int, a: Int, b: Int, c: Int, d: Int, i1: Int, f1: Float, f2: Float): Int =
    js("E2.command(type, a, b, c, d, i1, f1, f2)")
internal fun e2SetStep(part: Int, step: Int, on: Boolean, notesCsv: String, vel: Int, gate: Int): Int =
    js("E2.setStep(part, step, on ? 1 : 0, notesCsv, vel, gate)")
internal fun e2LoadPattern(slot: Int, json: String): Int = js("E2.loadPattern(slot, json)")
internal fun e2LoadSong(json: String, first: Int): Int = js("E2.loadSong(json, first)")
internal fun e2RenderKick(n: Int, json: String, seed: Int): Int = js("E2.renderKick(n, json, seed)")
internal fun e2RenderSynth(n: Int, json: String, note: Int, gate: Float): Int = js("E2.renderSynth(n, json, note, gate)")
internal fun e2LoadSampleFile(n: Int, path: String): Int = js("E2.loadSampleFile(n, path)")
internal fun e2SaveSample(n: Int, path: String): Int = js("E2.saveSample(n, path)")
internal fun e2SampleInfo(n: Int): String = js("E2.sampleInfo(n)")
internal fun e2SampleWaveform(n: Int, buckets: Int): String = js("E2.sampleWaveform(n, buckets)")
internal fun e2ExportWav(mode: Int, slot: Int, loops: Int, solo: Int, path: String, fmt: Int): Int =
    js("E2.exportWav(mode, slot, loops, solo, path, fmt)")
internal fun e2ExportMidi(slot: Int, loops: Int, path: String): Int = js("E2.exportMidi(slot, loops, path)")
internal fun e2LastError(): String = js("E2.lastError()")
internal fun e2CollectGarbage(): Unit = js("E2.collectGarbage()")
internal fun e2StatusInt(i: Int): Int = js("E2.statusInt(i)")
internal fun e2StatusFloat(i: Int): Float = js("E2.statusFloat(i)")
internal fun e2AudioState(): String = js("E2.audioState()")
internal fun e2ResumeAudio(): Unit = js("E2.resumeAudio()")
internal fun e2SuspendAudio(): Unit = js("E2.suspendAudio()")
internal fun e2OutputInfo(): String = js("E2.outputInfo()")
internal fun e2Samples(): Int = js("E2.samples")

internal fun e2ReadAsset(path: String): String = js("E2.readAsset(path)")
internal fun e2ListAssets(dir: String): String = js("E2.listAssets(dir)")
internal fun e2ListFiles(dir: String, ext: String?): String = js("E2.listFiles(dir, ext)")
internal fun e2ReadText(path: String): String? = js("E2.readText(path)")
internal fun e2WriteText(path: String, text: String): Unit = js("E2.writeText(path, text)")
internal fun e2DeleteFile(path: String): Unit = js("E2.deleteFile(path)")
internal fun e2Mkdirs(path: String): Unit = js("E2.mkdirs(path)")
internal fun e2Persist(): Unit = js("E2.persist()")
internal fun e2Download(path: String, mime: String): String = js("E2.download(path, mime)")
internal fun e2PickWav(): Unit = js("E2.pickWav()")
internal fun e2TakePicked(): String? = js("E2.takePicked()")
internal fun e2MidiInputs(): String = js("E2.midiInputs()")
internal fun e2OpenMidiInput(name: String): Boolean = js("E2.openMidiInput(name)")
internal fun e2TakeMidi(): String? = js("E2.takeMidi()")
internal fun hideLoadingScreen(): Unit = js("document.getElementById('loading')?.remove()")

internal fun lines(s: String): List<String> = s.split('\n').filter { it.isNotEmpty() }
internal fun e2FontBase64(): String = js("E2.fontBase64()")
internal fun consoleError(msg: String): Unit = js("console.error(msg)")
