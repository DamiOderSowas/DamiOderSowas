package de.electribesim.ui

import java.io.File

/** Everything the shared UI needs from the host platform (Android or desktop). */
interface Platform {
    /** Read-only bundled content (Android: assets, desktop: app/src/main/assets). */
    fun readAsset(path: String): String
    fun listAssets(dir: String): List<String>
    /** Private storage for projects, user samples and exports. */
    val storageDir: File
    /** Shared folder visible to the user (Android: Music/ElectribeSim via MediaStore copy). */
    fun publishExport(file: File, mimeType: String): String = file.absolutePath
    fun haptic(strong: Boolean = false) {}
    /** Load the factory soundbank into the engine; returns number of samples. */
    fun loadSoundbank(engine: de.electribesim.engine.NativeEngine): Int
    /** Optional MIDI: names of connected input devices. */
    fun midiInputs(): List<String> = emptyList()
    fun openMidiInput(name: String, onMessage: (ByteArray) -> Unit): Boolean = false
    /** Lets the user pick a WAV file to import; result is a readable local copy. */
    fun pickWav(onResult: (File?) -> Unit) { onResult(null) }
}
