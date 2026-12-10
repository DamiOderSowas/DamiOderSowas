package de.electribesim.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.electribesim.ui.Btn
import de.electribesim.ui.Txt

/** Shows the previous run's crash report so the user can send it to the developer. */
@Composable
fun CrashScreen(report: String, onContinue: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().background(Color(0xFF0E0C0F)).padding(16.dp)) {
        Txt("ElectribeSim wurde beim letzten Mal unerwartet beendet / closed unexpectedly", 16, bold = true, maxLines = 3)
        Txt("Bitte den Bericht kopieren oder teilen und an den Entwickler schicken. / Please copy or share this report.", 12, maxLines = 3)
        Row(Modifier.padding(vertical = 8.dp)) {
            Btn("Kopieren / Copy") {
                ctx.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("ElectribeSim crash", report))
            }
            Spacer(Modifier.width(8.dp))
            Btn("Teilen / Share") {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                ctx.startActivity(Intent.createChooser(send, "ElectribeSim crash").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            Spacer(Modifier.width(8.dp))
            Btn("Weiter / Continue", onClick = onContinue)
        }
        SelectionContainer(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            Txt(report, 11, Color(0xFFDDD6E0), maxLines = Int.MAX_VALUE)
        }
    }
}
