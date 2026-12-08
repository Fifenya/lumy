package com.lumy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Единые размеры и цвета состояний. Цвета темы — по-прежнему LumyColors. */
object Ds {
    val Danger = Color(0xFFFF5A6E)
    val Control = RoundedCornerShape(10.dp)   // кнопки, чипы, поля, плитки значков
    val Surface = RoundedCornerShape(16.dp)   // карточки и строки списков
    val Edge = 16.dp                          // боковой отступ экрана
}

@Composable
fun KIcon(icon: ImageVector, tint: Color = LumyColors.Text, size: Dp = 18.dp) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size))
}

@Composable
fun KCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Ds.Edge, vertical = 6.dp)
            .clip(Ds.Surface)
            .background(LumyColors.Panel)
            .border(1.dp, LumyColors.Line, Ds.Surface)
            .padding(14.dp),
        content = content
    )
}

@Composable
fun KLabel(text: String) {
    Text(
        text.uppercase(), color = LumyColors.Dim, fontSize = 10.sp,
        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, letterSpacing = 1.sp
    )
}

/** Шапка экрана — как в чате: плитка с градиентом и значком, заголовок и подпись. */
@Composable
fun KHeader(title: String, subtitle: String = "", icon: ImageVector = LumyIcons.Spark) {
    Row(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = Ds.Edge, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(36.dp).clip(Ds.Control).background(LumyColors.AccentGradient),
            contentAlignment = Alignment.Center
        ) { KIcon(icon, LumyColors.Bg, 20.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = LumyColors.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle.isNotEmpty()) Text(subtitle, color = LumyColors.Dim, fontSize = 11.sp, lineHeight = 14.sp)
        }
    }
}

@Composable
fun KButton(
    text: String, onClick: () -> Unit,
    primary: Boolean = false, danger: Boolean = false,
    icon: ImageVector? = null, modifier: Modifier = Modifier
) {
    val fg = when {
        primary -> LumyColors.Bg
        danger -> Ds.Danger
        else -> LumyColors.Text
    }
    Row(
        modifier = modifier
            .clip(Ds.Control)
            .then(
                if (primary) Modifier.background(LumyColors.AccentGradient)
                else Modifier.background(LumyColors.Bg).border(1.dp, LumyColors.Line, Ds.Control)
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (icon != null) KIcon(icon, fg, 16.dp)
        if (text.isNotEmpty()) Text(text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
    }
}

/** Квадратная кнопка со значком, как «настройки» в шапке чата. */
@Composable
fun KIconButton(icon: ImageVector, onClick: () -> Unit, primary: Boolean = false, danger: Boolean = false, size: Dp = 36.dp) {
    val fg = when {
        primary -> LumyColors.Bg
        danger -> Ds.Danger
        else -> LumyColors.Text
    }
    Box(
        Modifier.size(size).clip(Ds.Control)
            .then(
                if (primary) Modifier.background(LumyColors.AccentGradient)
                else Modifier.background(LumyColors.Panel).border(1.dp, LumyColors.Line, Ds.Control)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { KIcon(icon, fg, 18.dp) }
}

@Composable
fun KChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label, fontSize = 12.sp, maxLines = 1, softWrap = false,
        color = if (selected) LumyColors.Bg else LumyColors.Text,
        modifier = Modifier.clip(Ds.Control)
            .then(
                if (selected) Modifier.background(LumyColors.AccentGradient)
                else Modifier.border(1.dp, LumyColors.Line, Ds.Control)
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp)
    )
}

@Composable
fun KDot(ok: Boolean) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(if (ok) LumyColors.AccentEnd else Ds.Danger))
}

@Composable
fun KStatusDot(color: Color, size: Dp = 8.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

/**
 * Ряд кнопок или чипов, который переносится на новую строку, а не выходит за край экрана.
 * Кнопки не сжимаются: текст внутри не ломается в столбик.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KButtonRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) { content() }
}

data class NavItem(val icon: ImageVector, val label: String)

/** Нижняя навигация в стиле приложения: тонкая линия сверху, градиентная метка у активной вкладки. */
@Composable
fun KNavBar(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().background(LumyColors.Panel)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(LumyColors.Line))
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)) {
            items.forEachIndexed { i, item ->
                val on = i == selected
                Column(
                    Modifier.weight(1f).clickable { onSelect(i) }.padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.width(22.dp).height(3.dp)
                            .clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
                            .then(if (on) Modifier.background(LumyColors.AccentGradient) else Modifier)
                    )
                    Spacer(Modifier.height(8.dp))
                    KIcon(item.icon, if (on) LumyColors.AccentStart else LumyColors.Dim, 22.dp)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        item.label.uppercase(), fontSize = 8.sp, letterSpacing = 0.6.sp, maxLines = 1, softWrap = false,
                        fontFamily = FontFamily.Monospace,
                        color = if (on) LumyColors.Text else LumyColors.Dim,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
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
        Text(label, color = LumyColors.Dim, fontSize = 10.sp, fontFamily = FontFamily.Monospace, letterSpacing = 0.5.sp)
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
    Box(
        modifier.fillMaxWidth().clip(Ds.Control).background(LumyColors.Bg)
            .border(1.dp, LumyColors.Line, Ds.Control).padding(horizontal = 12.dp, vertical = 10.dp)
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
    val v = remember { mutableStateOf(initial) }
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
