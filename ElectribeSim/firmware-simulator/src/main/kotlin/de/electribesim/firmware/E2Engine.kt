package de.electribesim.firmware

/**
 * Full engine API used by the app (beyond the firmware's [EngineBridge]). Implemented by
 * NativeEngine (JNI: Android, desktop tests) and WebEngine (WebAssembly: browser).
 * Paths are plain strings understood by the engine's file layer.
 */
interface E2Engine : EngineBridge {
    fun start(lowLatency: Boolean = true, bufferBursts: Int = 2): Boolean
    fun stopAudio()
    val lastError: String

    fun loadSampleFile(number: Int, path: String): Boolean
    fun renderKick(number: Int, paramsJson: String, seed: Int = 1): Boolean
    fun renderSynth(number: Int, patchJson: String, note: Int, gateSeconds: Float): Boolean
    fun saveSample(number: Int, path: String): Boolean
    fun sampleInfo(number: Int): IntArray
    fun sampleWaveform(number: Int, buckets: Int): FloatArray
    fun loadSong(json: String, firstSlot: Int): Boolean
    fun playSong()
    fun preview(sample: Int, note: Int = 60): Boolean
    fun exportPatternWav(slot: Int, loops: Int, path: String, format: Int = 0, soloPart: Int = -1): Boolean
    fun exportSongWav(path: String, format: Int = 0, soloPart: Int = -1): Boolean
    fun exportMidi(slot: Int, loops: Int, path: String): Boolean
    /** [sampleRate, framesPerBurst, xruns, latency in 0.1 ms, ...] */
    fun outputInfo(): IntArray
    fun collectGarbage()
    fun resetMotionOverrides(): Boolean

    /** Refresh the engine status (call once per UI frame, before Firmware.tick()). */
    fun pollStatus()
    fun songSection(): Int
    fun activeVoices(): Int
    fun loops(): Int
    fun masterPeak(): Float
}
