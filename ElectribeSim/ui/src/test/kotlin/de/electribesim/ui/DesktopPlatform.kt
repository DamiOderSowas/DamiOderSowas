package de.electribesim.ui

import de.electribesim.engine.JvmFiles
import de.electribesim.engine.NativeEngine
import de.electribesim.firmware.E2Engine
import java.io.File
import java.nio.file.Files

/** Platform for desktop tests: assets from the source tree, temp storage. */
class DesktopPlatform(root: File = File(System.getProperty("e2.root"))) : Platform {
    private val assets = File(root, "app/src/main/assets")
    override fun readAsset(path: String) = File(assets, path).readText()
    override fun listAssets(dir: String) = File(assets, dir).list()?.sorted() ?: emptyList()
    override val storagePath: String = Files.createTempDirectory("e2sim").toFile().absolutePath
    override fun listFiles(dir: String, ext: String?) = JvmFiles.listFiles(dir, ext)
    override fun readText(path: String) = JvmFiles.readText(path)
    override fun writeText(path: String, text: String) = JvmFiles.writeText(path, text)
    override fun delete(path: String) = JvmFiles.delete(path)
    override fun mkdirs(path: String) = JvmFiles.mkdirs(path)
    override fun loadSoundbank(engine: E2Engine) = (engine as NativeEngine).loadSoundbankDir(File(assets, "soundbank").absolutePath)
}
