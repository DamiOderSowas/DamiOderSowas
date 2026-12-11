package de.electribesim.ui

import de.electribesim.firmware.E2Engine

/**
 * Everything the shared UI needs from the host platform (Android, desktop tests, browser).
 * Files are addressed by "/"-separated path strings that the engine can open as well
 * (Android/desktop: real files; browser: the engine's virtual file system, persisted in IndexedDB).
 */
interface Platform {
    /** Read-only bundled content (Android: assets, desktop: app/src/main/assets, web: fetched files). */
    fun readAsset(path: String): String
    fun listAssets(dir: String): List<String>

    /** Root of private storage for projects, user samples and exports. */
    val storagePath: String
    /** Names (not paths) of the files in [dir], optionally only those with extension [ext]. */
    fun listFiles(dir: String, ext: String? = null): List<String>
    fun readText(path: String): String?
    fun writeText(path: String, text: String)
    fun delete(path: String)
    fun mkdirs(path: String)
    /** Called after storage was changed (web: flush to IndexedDB). */
    fun persist() {}

    /** Makes an export visible to the user (Android: Music/ElectribeSim; web: browser download). */
    fun publishExport(path: String, mimeType: String): String = path
    fun haptic(strong: Boolean = false) {}
    /** Load the factory soundbank into the engine; returns number of samples. */
    fun loadSoundbank(engine: E2Engine): Int
    /** Optional MIDI: names of connected input devices. */
    fun midiInputs(): List<String> = emptyList()
    fun openMidiInput(name: String, onMessage: (ByteArray) -> Unit): Boolean = false
    /** Lets the user pick a WAV file to import; result is a path the engine can read. */
    fun pickWav(onResult: (String?) -> Unit) { onResult(null) }
}

/** File name without directory and extension. */
fun baseName(path: String): String = path.substringAfterLast('/').substringBeforeLast('.')
