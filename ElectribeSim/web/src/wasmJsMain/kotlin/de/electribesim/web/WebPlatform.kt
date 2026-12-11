package de.electribesim.web

import de.electribesim.firmware.E2Engine
import de.electribesim.ui.Platform
import kotlinx.browser.window

/**
 * Browser platform: assets from assets.json, storage in the engine's virtual file system under
 * /storage (persisted in IndexedDB), exports as browser downloads, Web MIDI input.
 */
class WebPlatform : Platform {
    override fun readAsset(path: String): String = e2ReadAsset(path)
    override fun listAssets(dir: String): List<String> = lines(e2ListAssets(dir))

    override val storagePath = "/storage"
    override fun listFiles(dir: String, ext: String?) = lines(e2ListFiles(dir, ext))
    override fun readText(path: String): String? = e2ReadText(path)
    override fun writeText(path: String, text: String) = e2WriteText(path, text)
    override fun delete(path: String) = e2DeleteFile(path)
    override fun mkdirs(path: String) = e2Mkdirs(path)
    override fun persist() = e2Persist()

    override fun publishExport(path: String, mimeType: String): String = e2Download(path, mimeType)
    override fun loadSoundbank(engine: E2Engine): Int = e2Samples()   // loaded by e2bridge.mjs before start

    override fun pickWav(onResult: (String?) -> Unit) {
        e2PickWav()
        fun poll() {
            val p = e2TakePicked()
            if (p == null) window.setTimeout({ poll(); null }, 200) else onResult(p.ifEmpty { null })
        }
        poll()
    }

    override fun midiInputs(): List<String> = lines(e2MidiInputs())

    override fun openMidiInput(name: String, onMessage: (ByteArray) -> Unit): Boolean {
        if (!e2OpenMidiInput(name)) return false
        fun pump() {
            while (true) {
                val msg = e2TakeMidi() ?: break
                onMessage(msg.split(',').map { it.toInt().toByte() }.toByteArray())
            }
            window.setTimeout({ pump(); null }, 5)
        }
        pump()
        return true
    }
}
