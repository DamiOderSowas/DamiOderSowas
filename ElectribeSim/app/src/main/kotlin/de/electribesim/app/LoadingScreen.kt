package de.electribesim.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import de.electribesim.ui.Txt

@Composable
fun LoadingScreen() {
    Box(Modifier.fillMaxSize().background(Color(0xFF0E0C0F)), contentAlignment = Alignment.Center) {
        Txt("ElectribeSim – unofficial simulator · loading sounds …", 16)
    }
}
