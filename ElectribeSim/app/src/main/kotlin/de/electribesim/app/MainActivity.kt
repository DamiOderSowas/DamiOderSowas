package de.electribesim.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import de.electribesim.engine.NativeEngine
import de.electribesim.ui.AppController
import de.electribesim.ui.AppRoot
import java.io.File
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    private lateinit var platform: AndroidPlatform
    private lateinit var engine: NativeEngine
    private var ctrl by mutableStateOf<AppController?>(null)
    private var crashReport by mutableStateOf<String?>(null)
    private var pendingPick: ((File?) -> Unit)? = null

    private val pickLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val cb = pendingPick ?: return@registerForActivityResult
        pendingPick = null
        if (uri == null) { cb(null); return@registerForActivityResult }
        // copy to a private file so the native WAV reader can open it
        val name = (uri.lastPathSegment ?: "import").substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
        val dst = File(cacheDir, if (name.endsWith(".wav", true)) name else "$name.wav")
        contentResolver.openInputStream(uri)?.use { inp -> dst.outputStream().use { inp.copyTo(it) } }
        cb(dst)
    }

    fun pickWav(onResult: (File?) -> Unit) {
        pendingPick = onResult
        pickLauncher.launch("audio/*")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        // report of the previous run's crash (if any) before new handlers can overwrite it
        crashReport = CrashLog.takePending(this)
        CrashLog.installJavaHandler(this)

        NativeEngine.load()
        NativeEngine.installCrashHandler(CrashLog.nativeFile(this).absolutePath)
        engine = NativeEngine(48000)
        platform = AndroidPlatform(this)
        val c = AppController(platform, engine)
        // soundbank decoding (~60 MB PCM) off the UI thread; UI shows the panel meanwhile
        thread(name = "e2-load") {
            c.startEngine()
            runOnUiThread { ctrl = c; if (!c.audioRunning) c.showToast("Audio: " + engine.lastError) }
        }
        setContent {
            val report = crashReport
            if (report != null) CrashScreen(report) { crashReport = null }
            else ctrl?.let { AppRoot(it) } ?: LoadingScreen()
        }
    }

    override fun onStart() { super.onStart(); ctrl?.resumeAudio() }

    override fun onStop() {
        super.onStop()
        ctrl?.let { it.fw.tap(de.electribesim.hardware.ControlId.STOP); it.pauseAudio() }
    }

    override fun onDestroy() {
        super.onDestroy()
        platform.close()
        if (isFinishing) engine.close()
    }
}
