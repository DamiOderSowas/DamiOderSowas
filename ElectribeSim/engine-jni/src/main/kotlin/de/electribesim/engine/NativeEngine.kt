package de.electribesim.engine

import de.electribesim.firmware.E2Engine
import de.electribesim.firmware.EngineCommands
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
import de.electribesim.firmware.Json
import de.electribesim.firmware.Param
import de.electribesim.firmware.PatternData
import de.electribesim.firmware.PatternField
import de.electribesim.firmware.StepData

/**
 * Kotlin side of the C++ engine (audio-engine/jni/e2jni.cpp). Command codes
 * mirror e2::CmdType in audio-engine/include/e2/Engine.h — keep in sync
 * (checked by NativeEngineTest).
 *
 * Not thread safe: use from one control thread.
 */
class NativeEngine(sampleRate: Int = 44100) : E2Engine, AutoCloseable {
    private var h: Long = nCreate(sampleRate)
    private val st = IntArray(6)
    private val stF = FloatArray(3 + 16)
    private val trig = IntArray(16)
    /** Transport state as commanded (the engine status lags by one audio block). */
    private var playingCmd = false
    private var polledPlaying = false

    // ---------------------------------------------------------------- lifecycle
    override fun start(lowLatency: Boolean, bufferBursts: Int) = nStart(h, lowLatency, bufferBursts)
    override fun stopAudio() = nStop(h)
    override fun close() { if (h != 0L) { nDestroy(h); h = 0 } }
    override val lastError: String get() = nLastError(h)

    // ---------------------------------------------------------------- content
    fun loadSoundbankDir(dir: String) = nLoadSoundbankDir(h, dir)
    /** Android: [assetManager] is an android.content.res.AssetManager. */
    fun loadSoundbankAssets(assetManager: Any, dir: String) = nLoadSoundbankAssets(h, assetManager, dir)
    override fun loadSampleFile(number: Int, path: String) = nLoadSampleFile(h, number, path)
    override fun renderKick(number: Int, paramsJson: String, seed: Int) = nRenderKick(h, number, paramsJson, seed)
    override fun renderSynth(number: Int, patchJson: String, note: Int, gateSeconds: Float) = nRenderSynth(h, number, patchJson, note, gateSeconds)
    override fun saveSample(number: Int, path: String) = nSaveSample(h, number, path)
    override fun sampleInfo(number: Int): IntArray = nSampleInfo(h, number)
    override fun sampleWaveform(number: Int, buckets: Int): FloatArray = nSampleWaveform(h, number, buckets)
    override fun loadSong(json: String, firstSlot: Int) = nLoadSong(h, json, firstSlot)
    override fun playSong() { playingCmd = true; cmd(C_PLAY_SONG) }
    override fun preview(sample: Int, note: Int) = cmd(C_PREVIEW, sample, note)
    fun renderOffline(frames: Int): FloatArray? = nRenderOffline(h, frames)
    override fun exportPatternWav(slot: Int, loops: Int, path: String, format: Int, soloPart: Int) = nExportWav(h, 0, slot, loops, soloPart, path, format)
    override fun exportSongWav(path: String, format: Int, soloPart: Int) = nExportWav(h, 1, 0, 1, soloPart, path, format)
    override fun exportMidi(slot: Int, loops: Int, path: String) = nExportMidi(h, slot, loops, path)
    override fun outputInfo(): IntArray = nOutputInfo(h)
    override fun collectGarbage() = nCollectGarbage(h)

    // ---------------------------------------------------------------- EngineBridge
    override fun play() { playingCmd = true; cmd(C_PLAY) }
    override fun stop() { playingCmd = false; cmd(C_STOP) }
    override fun setTempo(bpm: Double) = cmd(C_SET_TEMPO, f1 = bpm.toFloat()).let { }
    override fun setParam(part: Int, param: Param, value: Int) = cmd(C_SET_PARAM, part, param.ordinal, i1 = value).let { }
    override fun setStep(part: Int, step: Int, data: StepData) {
        nSetStep(h, part, step, data.on, data.notes, data.velocity, data.gate)
    }
    override fun noteOn(part: Int, note: Int, velocity: Int) = cmd(C_NOTE_ON, part, note, velocity).let { }
    override fun noteOff(part: Int, note: Int) = cmd(C_NOTE_OFF, part, note).let { }
    override fun allNotesOff() = cmd(C_ALL_NOTES_OFF).let { }
    override fun selectPattern(slot: Int, immediate: Boolean) = cmd(C_SELECT_PATTERN, slot, if (immediate) 1 else 0).let { }
    override fun loadPattern(slot: Int, pattern: PatternData) {
        if (!nLoadPattern(h, slot, Json.write(pattern.toJson()))) error("loadPattern($slot): $lastError")
    }
    override fun setMute(part: Int, muted: Boolean) = cmd(C_SET_MUTE, part, if (muted) 1 else 0).let { }
    override fun setSolo(part: Int) = cmd(C_SET_SOLO, part).let { }
    override fun mfxTouch(x: Float, y: Float, down: Boolean) = cmd(C_MFX_TOUCH, b = if (down) 1 else 0, f1 = x, f2 = y).let { }
    override fun setMfxType(type: Int) = cmd(C_MFX_TYPE, type).let { }
    override fun setMfxHold(on: Boolean) = cmd(C_MFX_HOLD, b = if (on) 1 else 0).let { }
    override fun setMotion(lane: Int, part: Int, param: Param, step: Int, value: Int) =
        cmd(C_SET_MOTION, lane, part, param.ordinal, step, value).let { }
    override fun clearMotion(part: Int, param: Param?) = cmd(C_CLEAR_MOTION, part, param?.ordinal ?: -1).let { }
    override fun setPatternValue(field: PatternField, value: Int) = cmd(C_SET_PATTERN_VALUE, field.ordinal, i1 = value).let { }
    override fun setMasterVolume(v: Float) = cmd(C_MASTER_VOLUME, f1 = v).let { }
    override fun touchKey(part: Int, x: Float, y: Float, down: Boolean) = cmd(C_TOUCH_KEY, part, if (down) 1 else 0, f1 = x, f2 = y).let { }
    override fun setTouchMode(mode: Int) = cmd(C_SET_TOUCH_MODE, mode).let { }
    override fun setChainEnabled(on: Boolean) = cmd(C_SET_CHAIN_ENABLED, b = if (on) 1 else 0).let { }
    override fun jumpToStep(step: Int) = cmd(C_JUMP_STEP, step).let { }
    override fun setPolyphony(voices: Int) = cmd(C_SET_POLY_LIMIT, voices).let { }
    override fun resetMotionOverrides() = cmd(C_RESET_MOTION_OVERRIDES)

    /** Refresh the engine status (call once per UI frame, before Firmware.tick()). */
    override fun pollStatus() {
        nStatus(h, st, stF); nPartTriggers(h, trig)
        val p = st[2] != 0
        if (polledPlaying && !p) playingCmd = false     // engine stopped by itself (song end)
        polledPlaying = p
    }

    override fun currentStep() = st[0]
    override fun stepFraction() = stF[0]
    override fun isPlaying() = playingCmd
    override fun currentPattern() = st[1]
    override fun partTriggerCount(part: Int) = trig[part]
    override fun partPeak(part: Int) = stF[3 + part]
    override fun songSection() = st[3]
    override fun activeVoices() = st[4]
    override fun loops() = st[5]
    override fun masterPeak() = maxOf(stF[1], stF[2])

    private fun cmd(type: Int, a: Int = 0, b: Int = 0, c: Int = 0, d: Int = 0, i1: Int = 0, f1: Float = 0f, f2: Float = 0f): Boolean =
        nCommand(h, type, a, b, c, d, i1, f1, f2)

    companion object {
        val COMMAND_NAMES get() = EngineCommands.NAMES
        const val C_JUMP_STEP = EngineCommands.C_JUMP_STEP

        /** Android: System.loadLibrary("e2jni"); host tests: System.load(path). */
        fun load(path: String? = null) { if (path != null) System.load(path) else System.loadLibrary("e2jni") }

        /** Writes signal + backtrace of a native crash to [reportPath] (shown on the next app start). */
        fun installCrashHandler(reportPath: String) = nInstallCrashHandler(reportPath)
        @JvmStatic private external fun nInstallCrashHandler(path: String)

        @JvmStatic private external fun nCreate(sampleRate: Int): Long
        @JvmStatic private external fun nDestroy(h: Long)
        @JvmStatic private external fun nStart(h: Long, lowLatency: Boolean, bursts: Int): Boolean
        @JvmStatic private external fun nStop(h: Long)
        @JvmStatic private external fun nLoadSoundbankDir(h: Long, dir: String): Int
        @JvmStatic private external fun nLoadSoundbankAssets(h: Long, am: Any, dir: String): Int
        @JvmStatic private external fun nLoadSampleFile(h: Long, number: Int, path: String): Boolean
        @JvmStatic private external fun nRenderKick(h: Long, number: Int, json: String, seed: Int): Boolean
        @JvmStatic private external fun nRenderSynth(h: Long, number: Int, json: String, note: Int, gate: Float): Boolean
        @JvmStatic private external fun nSaveSample(h: Long, number: Int, path: String): Boolean
        @JvmStatic private external fun nSampleInfo(h: Long, number: Int): IntArray
        @JvmStatic private external fun nSampleWaveform(h: Long, number: Int, buckets: Int): FloatArray
        @JvmStatic private external fun nCommand(h: Long, type: Int, a: Int, b: Int, c: Int, d: Int, i1: Int, f1: Float, f2: Float): Boolean
        @JvmStatic private external fun nSetStep(h: Long, part: Int, step: Int, on: Boolean, notes: IntArray, vel: Int, gate: Int): Boolean
        @JvmStatic private external fun nLoadPattern(h: Long, slot: Int, json: String): Boolean
        @JvmStatic private external fun nLoadSong(h: Long, json: String, firstSlot: Int): Boolean
        @JvmStatic private external fun nStatus(h: Long, out: IntArray, outF: FloatArray)
        @JvmStatic private external fun nPartTriggers(h: Long, out: IntArray)
        @JvmStatic private external fun nOutputInfo(h: Long): IntArray
        @JvmStatic private external fun nRenderOffline(h: Long, frames: Int): FloatArray?
        @JvmStatic private external fun nExportWav(h: Long, mode: Int, slot: Int, loops: Int, solo: Int, path: String, fmt: Int): Boolean
        @JvmStatic private external fun nExportMidi(h: Long, slot: Int, loops: Int, path: String): Boolean
        @JvmStatic private external fun nLastError(h: Long): String
        @JvmStatic private external fun nCollectGarbage(h: Long)
    }
}
