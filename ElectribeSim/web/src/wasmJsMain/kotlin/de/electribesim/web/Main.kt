package de.electribesim.web

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.window.ComposeViewport
import de.electribesim.ui.AppController
import de.electribesim.ui.AppRoot
import kotlinx.browser.document
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Entry point; e2bridge.mjs has loaded content and both engine instances before this runs. */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalTextApi::class, ExperimentalEncodingApi::class)
fun main() {
    try {
        start()
    } catch (t: Throwable) {
        consoleError("ElectribeSim start failed: " + t.stackTraceToString())
        throw t
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalTextApi::class, ExperimentalEncodingApi::class)
private fun start() {
    val ctrl = AppController(WebPlatform(), WebEngine())
    ctrl.startEngine()
    if (!ctrl.audioRunning) ctrl.showToast("Audio: " + e2LastError())
    hideLoadingScreen()
    ComposeViewport(document.getElementById("app")!!) {
        val resolver = LocalFontFamilyResolver.current
        LaunchedEffect(Unit) {
            // preloaded fonts serve as fallback for glyphs the default font does not have
            val b64 = e2FontBase64()
            if (b64.isNotEmpty()) resolver.preload(FontFamily(Font("DejaVuSans", Base64.decode(b64))))
        }
        AppRoot(ctrl)
    }
}
