package de.electribesim.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colours of the extended-mode screens (dark studio look, accent = device red). */
object Ui {
    val bg = Color(0xFF17141A)
    val surface = Color(0xFF221E25)
    val surface2 = Color(0xFF2D2830)
    val line = Color(0xFF3D3640)
    val text = Color(0xFFEDE7EE)
    val dim = Color(0xFF9C93A0)
    val accent = Color(0xFFD9404F)
    val ok = Color(0xFF4CC38A)
    val warn = Color(0xFFFFC14D)
}

@Composable
fun Txt(text: String, size: Int = 13, color: Color = Ui.text, bold: Boolean = false, modifier: Modifier = Modifier, maxLines: Int = 1) {
    BasicText(text, modifier, TextStyle(color = color, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal),
        overflow = TextOverflow.Ellipsis, maxLines = maxLines)
}

@Composable
fun Btn(label: String, modifier: Modifier = Modifier, selected: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier
            .background(if (selected) Ui.accent else Ui.surface2, shape)
            .border(1.dp, if (selected) Ui.accent else Ui.line, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) { Txt(label, 12, if (enabled) Ui.text else Ui.dim, bold = selected) }
}

@Composable
fun Section(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Txt(title.uppercase(), 11, Ui.dim, bold = true, modifier = Modifier.padding(bottom = 4.dp))
        content()
    }
}

/** Horizontal slider; drag or tap. */
@Composable
fun SliderRow(label: String, value: Float, min: Float, max: Float, format: (Float) -> String, onChange: (Float) -> Unit,
              labelWidth: Int = 92) {
    Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(label, 12, Ui.dim, modifier = Modifier.width(labelWidth.dp))
        val frac = ((value - min) / (max - min)).coerceIn(0f, 1f)
        Box(
            Modifier.weight(1f).height(22.dp)
                .pointerInput(min, max) {
                    detectTapGestures { p -> onChange(min + (p.x / size.width).coerceIn(0f, 1f) * (max - min)) }
                }
                .pointerInput(min, max) {
                    detectDragGestures { ch, _ -> onChange(min + (ch.position.x / size.width).coerceIn(0f, 1f) * (max - min)) }
                }
                .drawBehind {
                    val y = size.height / 2
                    drawRoundRect(Ui.line, Offset(0f, y - 3), Size(size.width, 6f), CornerRadius(3f))
                    drawRoundRect(Ui.accent, Offset(0f, y - 3), Size(size.width * frac, 6f), CornerRadius(3f))
                    drawCircle(Ui.text, 8f, Offset(size.width * frac, y))
                }
        )
        Txt(format(value), 12, modifier = Modifier.width(64.dp).padding(start = 8.dp))
    }
}

@Composable
fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(34.dp).height(18.dp).background(if (value) Ui.accent else Ui.line, RoundedCornerShape(9.dp)),
            contentAlignment = if (value) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.padding(2.dp).width(14.dp).height(14.dp).background(Ui.text, RoundedCornerShape(7.dp)))
        }
        Txt(label, 13, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
fun Stepper(label: String, value: Int, min: Int, max: Int, format: (Int) -> String = { "$it" }, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Txt(label, 12, Ui.dim, modifier = Modifier.width(92.dp))
        Btn("−") { onChange((value - 1).coerceIn(min, max)) }
        Txt(format(value), 13, bold = true, modifier = Modifier.width(80.dp))
        Btn("+") { onChange((value + 1).coerceIn(min, max)) }
    }
}

@Composable
fun TextInput(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    BasicTextField(value, onChange, modifier.background(Ui.surface2, RoundedCornerShape(6.dp)).border(1.dp, Ui.line, RoundedCornerShape(6.dp))
        .padding(horizontal = 10.dp, vertical = 8.dp), singleLine = true,
        textStyle = TextStyle(color = Ui.text, fontSize = 14.sp), cursorBrush = SolidColor(Ui.accent))
}

@Composable
fun ListRow(selected: Boolean, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().background(if (selected) Ui.surface2 else Color.Transparent).clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) { content() }
}
