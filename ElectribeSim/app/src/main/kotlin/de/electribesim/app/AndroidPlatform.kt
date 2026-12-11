package de.electribesim.app

import android.content.ContentValues
import android.content.Context
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiReceiver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.MediaStore
import de.electribesim.engine.JvmFiles
import de.electribesim.engine.NativeEngine
import de.electribesim.firmware.E2Engine
import de.electribesim.ui.Platform
import java.io.File

/** Android implementation of the shared UI's platform services. */
class AndroidPlatform(private val activity: MainActivity) : Platform {
    private val ctx: Context = activity.applicationContext
    private val vibrator = ctx.getSystemService(Vibrator::class.java)
    private val midi: MidiManager? = if (ctx.packageManager.hasSystemFeature("android.software.midi"))
        ctx.getSystemService(MidiManager::class.java) else null
    private val openPorts = ArrayList<AutoCloseable>()

    override fun readAsset(path: String): String = ctx.assets.open(path).bufferedReader().use { it.readText() }
    override fun listAssets(dir: String): List<String> = ctx.assets.list(dir)?.sorted() ?: emptyList()
    override val storagePath: String = ctx.filesDir.absolutePath
    override fun listFiles(dir: String, ext: String?) = JvmFiles.listFiles(dir, ext)
    override fun readText(path: String) = JvmFiles.readText(path)
    override fun writeText(path: String, text: String) = JvmFiles.writeText(path, text)
    override fun delete(path: String) = JvmFiles.delete(path)
    override fun mkdirs(path: String) = JvmFiles.mkdirs(path)

    override fun loadSoundbank(engine: E2Engine): Int = (engine as NativeEngine).loadSoundbankAssets(ctx.assets, "soundbank")

    private val canVibrate = vibrator?.hasVibrator() == true

    override fun haptic(strong: Boolean) {
        val v = vibrator ?: return
        if (!canVibrate) return
        // createPredefined/EFFECT_* exist only from API 29; the Galaxy S8 runs Android 9 (API 28).
        // Haptics are cosmetic: a vendor quirk must never end the app.
        runCatching {
            val effect = if (Build.VERSION.SDK_INT >= 29)
                VibrationEffect.createPredefined(if (strong) VibrationEffect.EFFECT_CLICK else VibrationEffect.EFFECT_TICK)
            else
                VibrationEffect.createOneShot(if (strong) 18L else 8L, VibrationEffect.DEFAULT_AMPLITUDE)
            v.vibrate(effect)
        }
    }

    /** Copies an export into the shared Music/ElectribeSim folder (MediaStore on Android 10+). */
    override fun publishExport(path: String, mimeType: String): String {
        val file = File(path)
        return if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/ElectribeSim")
            }
            val uri: Uri = ctx.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return file.absolutePath
            ctx.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
            "Music/ElectribeSim/${file.name}"
        } else {
            // Android 9: app-specific external music dir (no storage permission needed)
            val dir = ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC) ?: return file.absolutePath
            val dst = File(dir, file.name)
            file.copyTo(dst, overwrite = true)
            dst.absolutePath
        }
    }

    @Suppress("DEPRECATION")
    private fun inputDevices(): List<MidiDeviceInfo> = midi?.devices?.filter { it.inputPortCount >= 0 && it.outputPortCount > 0 } ?: emptyList()

    override fun midiInputs(): List<String> = inputDevices().map { info ->
        info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "MIDI ${info.id}"
    }

    override fun openMidiInput(name: String, onMessage: (ByteArray) -> Unit): Boolean {
        val m = midi ?: return false
        val info = inputDevices().firstOrNull { (it.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "MIDI ${it.id}") == name } ?: return false
        val main = Handler(Looper.getMainLooper())
        m.openDevice(info, { device ->
            if (device == null) return@openDevice
            // a device's OUTPUT port delivers the notes it sends to us
            val port = device.openOutputPort(0) ?: return@openDevice
            port.connect(object : MidiReceiver() {
                override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
                    val copy = msg.copyOfRange(offset, offset + count)
                    main.post { onMessage(copy) }     // firmware/UI state is single-threaded
                }
            })
            openPorts += port; openPorts += device
        }, main)
        return true
    }

    override fun pickWav(onResult: (String?) -> Unit) = activity.pickWav { f -> onResult(f?.absolutePath) }

    fun close() { openPorts.forEach { runCatching { it.close() } }; openPorts.clear() }
}
