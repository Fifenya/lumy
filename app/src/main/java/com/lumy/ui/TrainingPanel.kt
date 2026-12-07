package com.lumy.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumy.service.DeviceMonitor
import com.lumy.service.TrainingPhase
import com.lumy.service.TrainingService
import kotlin.math.max

@Composable
fun TrainingPanel(onClose: () -> Unit) {
    val context = LocalContext.current
    val state by TrainingService.state.collectAsState()
    val device by DeviceMonitor.state.collectAsState()
    var showWiki by remember { mutableStateOf(false) }
    val history = remember { mutableStateListOf<Float>() }
    val valHistory = remember { mutableStateListOf<Float>() }

    LaunchedEffect(state.step) {
        if (state.running && state.loss > 0f) {
            history.add(state.loss)
            if (history.size > 120) history.removeAt(0)
        }
    }
    LaunchedEffect(state.lastValStep) {
        if (!state.valLoss.isNaN() && state.lastValStep >= 0) {
            valHistory.add(state.valLoss)
            if (valHistory.size > 60) valHistory.removeAt(0)
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LumyColors.Bg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
    ) {
        // ─── Header ─────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(LumyColors.AccentGradient),
                contentAlignment = Alignment.Center
            ) {
                AnimatedTune(
                    modifier = Modifier.size(20.dp),
                    tint = LumyColors.Bg,
                    active = state.phase == TrainingPhase.TRAINING
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Обучение",
                    color = LumyColors.Text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Lumy Micro · transformer",
                    color = LumyColors.Dim,
                    fontSize = 11.sp
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(LumyColors.Panel)
                    .border(1.dp, LumyColors.Line, RoundedCornerShape(10.dp))
                    .clickable { showWiki = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(LumyIcons.Book, "Wiki", tint = LumyColors.Text, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(LumyColors.Panel)
                    .border(1.dp, LumyColors.Line, RoundedCornerShape(10.dp))
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(LumyIcons.Close, "Close", tint = LumyColors.Text, modifier = Modifier.size(16.dp))
            }
        }

        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Неубиваемое обучение",
                        color = LumyColors.Text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Foreground-сервис + WakeLock. Обучение продолжается, даже если свернуть приложение.",
                        color = LumyColors.Dim,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = state.unkillable,
                    onCheckedChange = { enabled ->
                        TrainingService.setUnkillable(context, enabled)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = LumyColors.Bg,
                        checkedTrackColor = LumyColors.AccentStart,
                        uncheckedThumbColor = LumyColors.Dim,
                        uncheckedTrackColor = LumyColors.Panel,
                        uncheckedBorderColor = LumyColors.Line
                    )
                )
            }
        }

        // ─── Статус обучения ────────────────────────────────
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("TRAINING")
                Spacer(Modifier.width(8.dp))
                if (state.phase == TrainingPhase.TRAINING) {
                    PulseDot(color = LumyColors.AccentEnd, size = 6.dp)
                }
                if (state.phase == TrainingPhase.VALIDATING) {
                    PulseDot(color = Color(0xFFFFC857), size = 6.dp)
                }
                if (state.resumedFromCheckpoint) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(LumyColors.AccentStart.copy(alpha = 0.18f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "RESUMED",
                            color = LumyColors.AccentStart,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            StatRow("STEP", state.step.toString())
            StatRow("LOSS", "%.4f".format(state.loss), accent = true)
            StatRow("VAL LOSS", if (state.valLoss.isNaN()) "—" else "%.4f".format(state.valLoss))
            StatRow("ELAPSED", formatElapsed(state.elapsedMs))
            StatRow("RATE", "%.2f step/s".format(state.rate))
            if (state.checkpointPath.isNotEmpty()) {
                StatRow("CKPT", state.checkpointPath.substringAfterLast('/'))
                if (state.lastSavedStep >= 0) {
                    StatRow("SAVED", "step ${state.lastSavedStep}")
                }
            }
            if (state.bestCheckpointPath.isNotEmpty()) {
                StatRow("BEST CKPT", state.bestCheckpointPath.substringAfterLast('/'))
            }
            if (state.logPath.isNotEmpty()) {
                StatRow("LOG", state.logPath.substringAfterLast('/'))
            }
            if (state.saveDir.isNotEmpty()) {
                StatRow("SAVE DIR", state.saveDir.substringAfterLast('/'))
                if (state.usingFallback) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            LumyIcons.Warning,
                            contentDescription = null,
                            tint = LumyColors.AccentEnd,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Нет доступа к /Projects/. Сохраняем в app-specific папку. " +
                                "Чтобы писать в Projects — дай разрешение «Доступ ко всем файлам».",
                            color = LumyColors.AccentEnd,
                            fontSize = 10.sp,
                            lineHeight = 14.sp
                        )
                    }
                }
                if (state.saveError.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "save error: ${state.saveError}",
                        color = LumyColors.AccentEnd,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // ─── Корпус ────────────────────────────────────────
        SectionCard {
            SectionLabel("CORPUS")
            Spacer(Modifier.height(6.dp))
            StatRow("FILES", state.corpusFiles.toString())
            StatRow("EXTERNAL", state.corpusExternalFiles.toString())
            StatRow("CHARS", formatCount(state.corpusChars))
            if (state.trainChars > 0) {
                StatRow("TRAIN", formatCount(state.trainChars))
                StatRow("VAL", formatCount(state.valChars))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Складывай свои .txt в папку Corpus (можно по темам) — они автоматически попадут в обучение. " +
                    "Или жми иконку книги вверху, чтобы парсить Википедию.",
                color = LumyColors.Dim,
                fontSize = 10.sp,
                lineHeight = 14.sp
            )
        }

        // ─── Ошибка ────────────────────────────────────────
        if (state.phase == TrainingPhase.ERROR) {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        LumyIcons.Warning,
                        contentDescription = null,
                        tint = LumyColors.AccentEnd,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    SectionLabel("ERROR")
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    state.message,
                    color = LumyColors.AccentEnd,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 15.sp
                )
                if (state.trace.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        state.trace,
                        color = LumyColors.Dim,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 12.sp
                    )
                }
            }
        }

        // ─── Early stop ────────────────────────────────────
        if (state.phase == TrainingPhase.EARLY_STOP) {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        LumyIcons.Warning,
                        contentDescription = null,
                        tint = Color(0xFFFFC857),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    SectionLabel("EARLY STOP")
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    state.message.ifEmpty { "val_loss не улучшается. Обучение остановлено." },
                    color = Color(0xFFFFC857),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 15.sp
                )
            }
        }

        // ─── График ────────────────────────────────────────
        if (history.size >= 2) {
            SectionCard {
                SectionLabel("LOSS")
                Spacer(Modifier.height(6.dp))
                Text(
                    "train",
                    color = LumyColors.Dim,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.height(10.dp))
                LossChart(
                    points = history.toList(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                )
            }
        }
        if (valHistory.size >= 2) {
            SectionCard {
                SectionLabel("VAL LOSS")
                Spacer(Modifier.height(6.dp))
                Text(
                    "validation",
                    color = LumyColors.Dim,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.height(10.dp))
                LossChart(
                    points = valHistory.toList(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                )
            }
        }

        // ─── Кнопки ────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(LumyColors.Panel)
                    .border(1.dp, LumyColors.Line, RoundedCornerShape(16.dp))
                    .clickable(enabled = state.running) {
                        TrainingService.saveNow(context)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Сохранить",
                    color = if (state.running) LumyColors.Text else LumyColors.Dim,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .weight(2f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .then(
                        if (state.running) Modifier.background(LumyColors.Panel)
                        else Modifier.background(LumyColors.AccentGradient)
                    )
                    .border(
                        1.dp,
                        if (state.running) LumyColors.Line else Color.Transparent,
                        RoundedCornerShape(16.dp)
                    )
                    .clickable {
                        if (state.running) {
                            TrainingService.stop(context)
                        } else {
                            if (android.os.Build.VERSION.SDK_INT >= 33) {
                                permLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            }
                            TrainingService.start(context)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.running) {
                        Icon(
                            LumyIcons.Stop,
                            contentDescription = null,
                            tint = LumyColors.Text,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                    } else {
                        AnimatedSpark(
                            modifier = Modifier.size(16.dp),
                            tint = LumyColors.Bg,
                            active = false
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        if (state.running) "Остановить" else "Начать обучение",
                        color = if (state.running) LumyColors.Text else LumyColors.Bg,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Spacer(Modifier.height(32.dp))
    }

    if (showWiki) {
        Dialog(
            onDismissRequest = { showWiki = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            WikiParserScreen(onClose = { showWiki = false })
        }
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(LumyColors.Panel)
            .border(1.dp, LumyColors.Line, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        content()
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        color = LumyColors.Dim,
        fontSize = 10.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        letterSpacing = 1.sp
    )
}

@Composable
private fun StatRow(label: String, value: String, accent: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = LumyColors.Dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.weight(1f))
        Text(
            value,
            color = if (accent) LumyColors.AccentStart else LumyColors.Text,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun PulseDot(color: Color = LumyColors.AccentEnd, size: Dp = 6.dp) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "pulse")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(900),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "alpha"
    )
    Box(
        modifier = Modifier
            .size(size)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(color.copy(alpha = alpha))
    )
}

@Composable
private fun LossChart(points: List<Float>, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(
        color = LumyColors.Dim,
        fontSize = 9.sp,
        fontFamily = FontFamily.Monospace
    )
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas
        val padLeft = 44f
        val padTop = 8f
        val padRight = 8f
        val padBottom = 18f
        val chartW = size.width - padLeft - padRight
        val chartH = size.height - padTop - padBottom
        if (chartW <= 0f || chartH <= 0f) return@Canvas

        val minV = points.min()
        val maxV = points.max()
        val range = max(maxV - minV, 1e-4f)

        val yTicks = listOf(
            maxV to padTop,
            (maxV + minV) / 2f to padTop + chartH / 2f,
            minV to padTop + chartH
        )
        yTicks.forEach { (v, y) ->
            val layout = measurer.measure("%.3f".format(v), labelStyle)
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    padLeft - layout.size.width - 4f,
                    y - layout.size.height / 2f
                )
            )
        }

        val oldL = measurer.measure("old", labelStyle)
        val newL = measurer.measure("new", labelStyle)
        drawText(textLayoutResult = oldL, topLeft = Offset(padLeft, size.height - oldL.size.height))
        drawText(
            textLayoutResult = newL,
            topLeft = Offset(padLeft + chartW - newL.size.width, size.height - newL.size.height)
        )

        val stepX = chartW / (points.size - 1).toFloat()
        val path = Path()
        points.forEachIndexed { i, v ->
            val x = padLeft + i * stepX
            val y = padTop + chartH - ((v - minV) / range) * chartH
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            brush = LumyColors.AccentGradient,
            style = Stroke(width = 2.5f, cap = StrokeCap.Round)
        )

        val lastV = points.last()
        val lx = padLeft + chartW
        val ly = padTop + chartH - ((lastV - minV) / range) * chartH
        drawCircle(
            color = LumyColors.AccentEnd,
            radius = 3.5f,
            center = Offset(lx, ly)
        )
    }
}

private fun formatElapsed(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

private fun formatCount(n: Int): String = when {
    n >= 1_000_000 -> "%.2fM".format(n / 1_000_000f)
    n >= 1_000 -> "%.1fk".format(n / 1_000f)
    else -> n.toString()
}
