package com.lumy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun KCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(LumyColors.Panel)
            .border(1.dp, LumyColors.Line, RoundedCornerShape(16.dp))
            .padding(14.dp),
        content = content
    )
}

@Composable
fun KLabel(text: String) {
    Text(
        text, color = LumyColors.Dim, fontSize = 10.sp,
        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, letterSpacing = 1.sp
    )
}

@Composable
fun KHeader(title: String, subtitle: String = "") {
    Column(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(title, color = LumyColors.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        if (subtitle.isNotEmpty()) Text(subtitle, color = LumyColors.Dim, fontSize = 11.sp, lineHeight = 14.sp)
    }
}

@Composable
fun KButton(text: String, onClick: () -> Unit, primary: Boolean = false, danger: Boolean = false, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Text(
        text,
        color = if (primary) LumyColors.Bg else if (danger) androidx.compose.ui.graphics.Color(0xFFFF5A6E) else LumyColors.Text,
        fontSize = 12.sp, fontWeight = FontWeight.Medium,
        modifier = modifier
            .clip(shape)
            .then(if (primary) Modifier.background(LumyColors.AccentGradient) else Modifier.background(LumyColors.Bg).border(1.dp, LumyColors.Line, shape))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 9.dp)
    )
}

@Composable
fun KSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = LumyColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            if (subtitle.isNotEmpty()) Text(subtitle, color = LumyColors.Dim, fontSize = 10.sp, lineHeight = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = LumyColors.Bg, checkedTrackColor = LumyColors.AccentStart,
                uncheckedThumbColor = LumyColors.Dim, uncheckedTrackColor = LumyColors.Panel,
                uncheckedBorderColor = LumyColors.Line
            )
        )
    }
}

@Composable
fun KSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, format: String = "%.2f", onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = LumyColors.Dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.weight(1f))
        Text(format.format(value), color = LumyColors.Text, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
    }
    Slider(
        value = value, onValueChange = onChange, valueRange = range,
        colors = SliderDefaults.colors(
            thumbColor = LumyColors.AccentStart, activeTrackColor = LumyColors.AccentStart,
            inactiveTrackColor = LumyColors.Line
        )
    )
}

@Composable
fun KField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    androidx.compose.foundation.layout.Box(
        modifier.fillMaxWidth().clip(shape).background(LumyColors.Bg)
            .border(1.dp, LumyColors.Line, shape).padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (value.isEmpty()) Text(placeholder, color = LumyColors.Dim, fontSize = 13.sp)
        BasicTextField(
            value = value, onValueChange = onChange,
            textStyle = TextStyle(color = LumyColors.Text, fontSize = 13.sp),
            cursorBrush = SolidColor(LumyColors.AccentEnd), modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun KConfirm(title: String, text: String, yes: String = "Да", onYes: () -> Unit, onNo: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo,
        containerColor = LumyColors.Panel,
        title = { Text(title, color = LumyColors.Text, fontSize = 16.sp) },
        text = { Text(text, color = LumyColors.Dim, fontSize = 13.sp) },
        confirmButton = { TextButton(onClick = onYes) { Text(yes, color = LumyColors.AccentStart) } },
        dismissButton = { TextButton(onClick = onNo) { Text("Отмена", color = LumyColors.Dim) } }
    )
}

/** Диалог с одним текстовым полем. */
@Composable
fun KPrompt(title: String, hint: String, initial: String = "", ok: String = "Готово", onOk: (String) -> Unit, onCancel: () -> Unit) {
    val v = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = LumyColors.Panel,
        title = { Text(title, color = LumyColors.Text, fontSize = 16.sp) },
        text = { KField(v.value, { v.value = it }, hint) },
        confirmButton = { TextButton(onClick = { if (v.value.isNotBlank()) onOk(v.value.trim()) }) { Text(ok, color = LumyColors.AccentStart) } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Отмена", color = LumyColors.Dim) } }
    )
}

@Composable
fun KGap(h: Int = 8) = Spacer(Modifier.height(h.dp))

val RowSpacing = Arrangement.spacedBy(8.dp)
