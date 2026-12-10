package de.electribesim.app

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Crash reports that survive the crash: Kotlin/Java exceptions (uncaught handler),
 * native signals (NativeEngine.installCrashHandler) and, on Android 11+, the system's
 * exit record (ANR, low memory kill). Shown once on the next start (CrashScreen), so the
 * user can copy/share it – logcat is not available for remote debugging.
 */
object CrashLog {
    private const val PREFS = "crashlog"
    private const val KEY_LAST_EXIT = "last_exit_ts"

    private fun javaFile(ctx: Context) = File(ctx.filesDir, "crash_java.txt")
    fun nativeFile(ctx: Context) = File(ctx.filesDir, "crash_native.txt")

    fun installJavaHandler(ctx: Context) {
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                javaFile(app).writeText("Uncaught exception in thread \"${t.name}\"\n$sw")
            }
            previous?.uncaughtException(t, e)
        }
    }

    /** Returns the report of the previous run's crash (once), or null. */
    fun takePending(ctx: Context): String? {
        val parts = ArrayList<String>()
        for (f in listOf(javaFile(ctx), nativeFile(ctx))) {
            if (f.exists()) { runCatching { parts += f.readText() }; f.delete() }
        }
        systemExitReason(ctx)?.let { parts += it }
        if (parts.isEmpty()) return null
        return header(ctx) + "\n\n" + parts.joinToString("\n\n")
    }

    private fun systemExitReason(ctx: Context): String? {
        if (Build.VERSION.SDK_INT < 30) return null
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_EXIT, 0L)
        val am = ctx.getSystemService(ActivityManager::class.java) ?: return null
        val info = runCatching { am.getHistoricalProcessExitReasons(ctx.packageName, 0, 1).firstOrNull() }.getOrNull() ?: return null
        prefs.edit().putLong(KEY_LAST_EXIT, info.timestamp).apply()
        if (info.timestamp <= last) return null
        val reason = when (info.reason) {
            ApplicationExitInfo.REASON_CRASH -> "CRASH (Java)"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
            ApplicationExitInfo.REASON_ANR -> "ANR (app not responding)"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY (killed by the system)"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
            ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED (${info.status})"
            else -> return null   // normal exits (user swiped the app away etc.)
        }
        val trace = if (info.reason == ApplicationExitInfo.REASON_ANR)
            runCatching { info.traceInputStream?.bufferedReader()?.use { it.readText().take(6000) } }.getOrNull() else null
        return "System exit record: $reason\n${info.description ?: ""}\n" +
            "pss=${info.pss / 1024} MB rss=${info.rss / 1024} MB" + (trace?.let { "\n$it" } ?: "")
    }

    private fun header(ctx: Context): String {
        val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
        return "ElectribeSim $version · ${BuildConfig.GIT_COMMIT} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · " +
            "${Build.MANUFACTURER} ${Build.MODEL} · ${Build.SUPPORTED_ABIS.firstOrNull()} · $time"
    }
}
