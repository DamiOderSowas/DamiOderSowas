package de.electribesim.ui

import de.electribesim.engine.NativeEngine
import java.io.File
import java.nio.file.Files

/** Platform for desktop tests: assets from the source tree, temp storage. */
class DesktopPlatform(root: File = File(System.getProperty("e2.root"))) : Platform {
    private val assets = File(root, "app/src/main/assets")
    override fun readAsset(path: String) = File(assets, path).readText()
    override fun listAssets(dir: String) = File(assets, dir).list()?.sorted() ?: emptyList()
    override val storageDir: File = Files.createTempDirectory("e2sim").toFile()
    override fun loadSoundbank(engine: NativeEngine) = engine.loadSoundbankDir(File(assets, "soundbank").absolutePath)
}
