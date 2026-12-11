package de.electribesim.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import de.electribesim.firmware.LessonRunner

/** Hook for platforms to log UI exceptions before they propagate (web: browser console). */
var onUiError: (where: String, t: Throwable) -> Unit = { _, _ -> }

/**
 * Root of the app. Original mode: only the device (full screen). Extended mode:
 * device on the left, extension screens on the right.
 */
@Composable
fun AppRoot(ctrl: AppController, animate: Boolean = true) {
    val view = remember { PanelViewState() }
    if (animate) LaunchedEffect(ctrl) {
        while (true) {
            withFrameNanos { }
            try { ctrl.onFrame() } catch (t: Throwable) { onUiError("onFrame", t); throw t }
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF0E0C0F))) {
        if (ctrl.extended) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(0.6f).fillMaxHeight()) { ElectribePanel(ctrl, view) }
                ExtendedPane(ctrl, Modifier.weight(0.4f).fillMaxHeight())
            }
        } else {
            ElectribePanel(ctrl, view)
            ctrl.runner?.let { LessonBanner(ctrl, it, Modifier.align(Alignment.BottomCenter).padding(6.dp)) }
        }
        // mode switch (outside the device area, top left corner)
        Row(Modifier.align(Alignment.TopStart).padding(4.dp)) {
            Box(Modifier.background(Color(0xAA000000), RoundedCornerShape(5.dp)).clickable { ctrl.extended = !ctrl.extended }
                .padding(horizontal = 8.dp, vertical = 3.dp)) {
                Txt(if (ctrl.extended) "◀ " + S["original"] else S["extended"] + " ▶", 11, Ui.text)
            }
        }
        ctrl.toast?.let {
            Box(Modifier.align(Alignment.TopCenter).padding(8.dp).background(Color(0xE0201C22), RoundedCornerShape(8.dp)).padding(10.dp)) {
                Txt(it, 13, maxLines = 2)
            }
        }
    }
}

/** Instruction strip for the training mode in original mode (does not cover controls' centres). */
@Composable
fun LessonBanner(ctrl: AppController, r: LessonRunner, modifier: Modifier = Modifier) {
    @Suppress("UNUSED_VARIABLE") val tick = ctrl.frame
    val lang = S.lang
    Column(modifier.widthIn(max = 560.dp).background(Color(0xE0141016), RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 6.dp)) {
        val head = "${S["lesson"]} ${r.lesson.id} · ${r.lesson.title(lang)}"
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(head, 12, Ui.dim, modifier = Modifier.weight(1f))
            Txt("✕", 14, Ui.dim, modifier = Modifier.clickable { ctrl.stopLesson() }.padding(start = 12.dp))
        }
        when {
            r.finished -> Txt(S["done"], 14, Ui.ok, bold = true)
            else -> {
                Txt("${r.stepIndex + 1}/${r.lesson.steps.size}  ${r.current!!.instruction(lang)}", 14, maxLines = 2)
                if (r.lastFeedback == LessonRunner.Feedback.WRONG) Txt(S["wrong"], 11, Ui.warn)
            }
        }
    }
}
