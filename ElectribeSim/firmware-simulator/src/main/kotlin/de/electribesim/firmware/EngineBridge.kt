package de.electribesim.firmware

/**
 * Commands from the firmware logic to the audio engine. Implemented by the JNI
 * bridge on Android (NativeEngine) and by RecordingEngine in tests.
 * Semantics mirror e2::CmdType in audio-engine/include/e2/Engine.h.
 */
interface EngineBridge {
    fun play()
    fun stop()
    fun setTempo(bpm: Double)
    fun setParam(part: Int, param: Param, value: Int)
    fun setStep(part: Int, step: Int, data: StepData)
    fun noteOn(part: Int, note: Int, velocity: Int)
    fun noteOff(part: Int, note: Int)
    fun allNotesOff()
    /** immediate = switch now, otherwise at the end of the running pattern */
    fun selectPattern(slot: Int, immediate: Boolean)
    /** replace the engine copy of a pattern slot (bulk load) */
    fun loadPattern(slot: Int, pattern: PatternData)
    fun setMute(part: Int, muted: Boolean)
    fun setSolo(part: Int)
    fun mfxTouch(x: Float, y: Float, down: Boolean)
    fun setMfxType(type: Int)
    fun setMfxHold(on: Boolean)
    fun setMotion(lane: Int, part: Int, param: Param, step: Int, value: Int)
    fun clearMotion(part: Int, param: Param?)
    fun setPatternValue(field: PatternField, value: Int)
    fun setMasterVolume(v: Float)
    fun touchKey(part: Int, x: Float, y: Float, down: Boolean)
    /** 0 = master fx, 1 = touch scale, 2 = gate arp */
    fun setTouchMode(mode: Int)
    fun setChainEnabled(on: Boolean)
    fun jumpToStep(step: Int)
    fun setPolyphony(voices: Int)

    // ---- status (polled by UI at frame rate)
    fun currentStep(): Int
    fun stepFraction(): Float
    fun isPlaying(): Boolean
    fun currentPattern(): Int
    fun partTriggerCount(part: Int): Int
    fun partPeak(part: Int): Float
}
