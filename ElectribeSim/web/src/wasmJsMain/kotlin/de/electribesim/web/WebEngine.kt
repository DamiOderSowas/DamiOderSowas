package de.electribesim.web

import de.electribesim.firmware.E2Engine
import de.electribesim.firmware.EngineCommands.C_PLAY
import de.electribesim.firmware.EngineCommands.C_STOP
import de.electribesim.firmware.EngineCommands.C_SET_TEMPO
import de.electribesim.firmware.EngineCommands.C_SET_PARAM
import de.electribesim.firmware.EngineCommands.C_NOTE_ON
import de.electribesim.firmware.EngineCommands.C_NOTE_OFF
import de.electribesim.firmware.EngineCommands.C_ALL_NOTES_OFF
import de.electribesim.firmware.EngineCommands.C_SELECT_PATTERN
import de.electribesim.firmware.EngineCommands.C_SET_MUTE
import de.electribesim.firmware.EngineCommands.C_SET_SOLO
import de.electribesim.firmware.EngineCommands.C_MFX_TOUCH
import de.electribesim.firmware.EngineCommands.C_MFX_TYPE
import de.electribesim.firmware.EngineCommands.C_MFX_HOLD
import de.electribesim.firmware.EngineCommands.C_SET_MOTION
import de.electribesim.firmware.EngineCommands.C_CLEAR_MOTION
import de.electribesim.firmware.EngineCommands.C_SET_PATTERN_VALUE
import de.electribesim.firmware.EngineCommands.C_MASTER_VOLUME
import de.electribesim.firmware.EngineCommands.C_PLAY_SONG
import de.electribesim.firmware.EngineCommands.C_SET_POLY_LIMIT
import de.electribesim.firmware.EngineCommands.C_PREVIEW
import de.electribesim.firmware.EngineCommands.C_TOUCH_KEY
import de.electribesim.firmware.EngineCommands.C_SET_TOUCH_MODE
import de.electribesim.firmware.EngineCommands.C_SET_CHAIN_ENABLED
import de.electribesim.firmware.EngineCommands.C_RESET_MOTION_OVERRIDES
import de.electribesim.firmware.EngineCommands.C_JUMP_STEP
import de.electribesim.firmware.Json
import de.electribesim.firmware.Param
import de.electribesim.firmware.PatternData
import de.electribesim.firmware.PatternField
import de.electribesim.firmware.StepData

/** E2Engine for the browser: the C++ engine compiled to WebAssembly, via e2bridge.mjs. */
class WebEngine : E2Engine {
    private val st = IntArray(22)
    private val stF = FloatArray(19)
    /** Transport state as commanded (the worklet's status arrives a few ms later). */
    private var playingCmd = false
    private var polledPlaying = false

    private fun cmd(type: Int, a: Int = 0, b: Int = 0, c: Int = 0, d: Int = 0, i1: Int = 0, f1: Float = 0f, f2: Float = 0f): Boolean =
        e2Command(type, a, b, c, d, i1, f1, f2) != 0

    // ---------------------------------------------------------------- lifecycle
    override fun start(lowLatency: Boolean, bufferBursts: Int): Boolean { e2ResumeAudio(); return e2AudioState() != "none" }
    override fun stopAudio() = e2SuspendAudio()
    override val lastError: String get() = e2LastError()

    // ---------------------------------------------------------------- content
    override fun loadSampleFile(number: Int, path: String) = e2LoadSampleFile(number, path) != 0
    override fun renderKick(number: Int, paramsJson: String, seed: Int) = e2RenderKick(number, paramsJson, seed) != 0
    override fun renderSynth(number: Int, patchJson: String, note: Int, gateSeconds: Float) = e2RenderSynth(number, patchJson, note, gateSeconds) != 0
    override fun saveSample(number: Int, path: String) = e2SaveSample(number, path) != 0
    override fun sampleInfo(number: Int): IntArray = e2SampleInfo(number).split(',').map { it.toInt() }.toIntArray()
    override fun sampleWaveform(number: Int, buckets: Int): FloatArray =
        e2SampleWaveform(number, buckets).split(',').filter { it.isNotEmpty() }.map { it.toFloat() }.toFloatArray()
    override fun loadSong(json: String, firstSlot: Int) = e2LoadSong(json, firstSlot) != 0
    override fun playSong() { playingCmd = true; cmd(C_PLAY_SONG) }
    override fun preview(sample: Int, note: Int) = cmd(C_PREVIEW, sample, note)
    override fun exportPatternWav(slot: Int, loops: Int, path: String, format: Int, soloPart: Int) = e2ExportWav(0, slot, loops, soloPart, path, format) != 0
    override fun exportSongWav(path: String, format: Int, soloPart: Int) = e2ExportWav(1, 0, 1, soloPart, path, format) != 0
    override fun exportMidi(slot: Int, loops: Int, path: String) = e2ExportMidi(slot, loops, path) != 0
    override fun outputInfo(): IntArray = e2OutputInfo().split(',').map { it.toInt() }.toIntArray()
    override fun collectGarbage() = e2CollectGarbage()
    override fun resetMotionOverrides() = cmd(C_RESET_MOTION_OVERRIDES)

    // ---------------------------------------------------------------- EngineBridge
    override fun play() { playingCmd = true; cmd(C_PLAY) }
    override fun stop() { playingCmd = false; cmd(C_STOP) }
    override fun setTempo(bpm: Double) { cmd(C_SET_TEMPO, f1 = bpm.toFloat()) }
    override fun setParam(part: Int, param: Param, value: Int) { cmd(C_SET_PARAM, part, param.ordinal, i1 = value) }
    override fun setStep(part: Int, step: Int, data: StepData) {
        e2SetStep(part, step, data.on, data.notes.joinToString(","), data.velocity, data.gate)
    }
    override fun noteOn(part: Int, note: Int, velocity: Int) { cmd(C_NOTE_ON, part, note, velocity) }
    override fun noteOff(part: Int, note: Int) { cmd(C_NOTE_OFF, part, note) }
    override fun allNotesOff() { cmd(C_ALL_NOTES_OFF) }
    override fun selectPattern(slot: Int, immediate: Boolean) { cmd(C_SELECT_PATTERN, slot, if (immediate) 1 else 0) }
    override fun loadPattern(slot: Int, pattern: PatternData) {
        if (e2LoadPattern(slot, Json.write(pattern.toJson())) == 0) error("loadPattern($slot): $lastError")
    }
    override fun setMute(part: Int, muted: Boolean) { cmd(C_SET_MUTE, part, if (muted) 1 else 0) }
    override fun setSolo(part: Int) { cmd(C_SET_SOLO, part) }
    override fun mfxTouch(x: Float, y: Float, down: Boolean) { cmd(C_MFX_TOUCH, b = if (down) 1 else 0, f1 = x, f2 = y) }
    override fun setMfxType(type: Int) { cmd(C_MFX_TYPE, type) }
    override fun setMfxHold(on: Boolean) { cmd(C_MFX_HOLD, b = if (on) 1 else 0) }
    override fun setMotion(lane: Int, part: Int, param: Param, step: Int, value: Int) { cmd(C_SET_MOTION, lane, part, param.ordinal, step, value) }
    override fun clearMotion(part: Int, param: Param?) { cmd(C_CLEAR_MOTION, part, param?.ordinal ?: -1) }
    override fun setPatternValue(field: PatternField, value: Int) { cmd(C_SET_PATTERN_VALUE, field.ordinal, i1 = value) }
    override fun setMasterVolume(v: Float) { cmd(C_MASTER_VOLUME, f1 = v) }
    override fun touchKey(part: Int, x: Float, y: Float, down: Boolean) { cmd(C_TOUCH_KEY, part, if (down) 1 else 0, f1 = x, f2 = y) }
    override fun setTouchMode(mode: Int) { cmd(C_SET_TOUCH_MODE, mode) }
    override fun setChainEnabled(on: Boolean) { cmd(C_SET_CHAIN_ENABLED, b = if (on) 1 else 0) }
    override fun jumpToStep(step: Int) { cmd(C_JUMP_STEP, step) }
    override fun setPolyphony(voices: Int) { cmd(C_SET_POLY_LIMIT, voices) }

    // ---------------------------------------------------------------- status (from the worklet)
    override fun pollStatus() {
        for (i in st.indices) st[i] = e2StatusInt(i)
        for (i in stF.indices) stF[i] = e2StatusFloat(i)
        val p = st[2] != 0
        if (polledPlaying && !p) playingCmd = false     // engine stopped by itself (song end)
        polledPlaying = p
    }
    override fun currentStep() = st[0]
    override fun stepFraction() = stF[0]
    override fun isPlaying() = playingCmd
    override fun currentPattern() = st[1]
    override fun partTriggerCount(part: Int) = st[6 + part]
    override fun partPeak(part: Int) = stF[3 + part]
    override fun songSection() = st[3]
    override fun activeVoices() = st[4]
    override fun loops() = st[5]
    override fun masterPeak() = maxOf(stF[1], stF[2])
}
