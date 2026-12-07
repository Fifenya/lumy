package com.lumy.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumy.data.ArchitectureLimits
import com.lumy.data.LrSchedule
import com.lumy.data.ModelPreset
import com.lumy.data.Settings
import com.lumy.data.ThemeMode
import java.io.File

@Composable
fun SettingsDialog(
    chatOnlyEdition: Boolean,
    onClose: () -> Unit,
    onOpenFaq: () -> Unit
) {
    val context = LocalContext.current
    val state by Settings.state.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LumyColors.Bg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
    ) {
        // ─── Header ────────────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Настройки", color = LumyColors.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (chatOnlyEdition) "lumy chat · 0.2.0-alpha" else "lumy · 0.2.0-alpha",
                    color = LumyColors.Dim, fontSize = 11.sp
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(LumyColors.Panel)
                    .border(1.dp, LumyColors.Line, RoundedCornerShape(10.dp))
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(LumyIcons.Close, null, tint = LumyColors.Text, modifier = Modifier.size(16.dp))
            }
        }

        // ─── FAQ ───────────────────────────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(LumyColors.Panel)
                .border(1.dp, LumyColors.AccentStart, RoundedCornerShape(16.dp))
                .clickable { onOpenFaq() }
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(LumyColors.AccentGradient),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(LumyIcons.Book, null, tint = LumyColors.Bg, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Справка и FAQ", color = LumyColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "Про Micro, Pro, обучение, корпус и логи",
                        color = LumyColors.Dim, fontSize = 11.sp, lineHeight = 14.sp
                    )
                }
            }
        }

        // ─── Тема ──────────────────────────────────────────────────
        Card {
            Label("ОФОРМЛЕНИЕ")
            Spacer(Modifier.height(10.dp))
            ThemeRow(
                current = state.ui.theme,
                onSelect = { Settings.updateUi { u -> u.copy(theme = it) } }
            )
            Spacer(Modifier.height(8.dp))
            SwitchRow(
                title = "Системные сообщения в чате",
                subtitle = "Показывать разделители «Micro загружена» и т.п.",
                checked = state.ui.showSystemMessages,
                onChange = { Settings.updateUi { u -> u.copy(showSystemMessages = it) } }
            )
            SwitchRow(
                title = "Показывать графики",
                subtitle = "Loss и val-loss на панели обучения",
                checked = state.ui.showCharts,
                onChange = { Settings.updateUi { u -> u.copy(showCharts = it) } }
            )
        }

        // ─── v0.3: обучение, агент, дизайн, .lumy ───────────────────
        BrainSettingsSection()

        // ─── Pro ───────────────────────────────────────────────────
        Card {
            Label("LUMY PRO")
            Spacer(Modifier.height(6.dp))
            Text(
                "Большие модели через llama.cpp. Нужен .gguf файл и собранная .so.",
                color = LumyColors.Dim, fontSize = 10.sp, lineHeight = 14.sp
            )
            Spacer(Modifier.height(10.dp))

            if (state.pro.isConfigured) {
                StatRow("Файл", File(state.pro.modelPath).name)
            } else {
                StatRow("Файл", "не выбран")
            }

            Spacer(Modifier.height(8.dp))
            SliderRow(
                label = "GPU СЛОИ",
                value = state.pro.gpuLayers.toFloat(),
                range = 0f..64f,
                format = "%.0f",
                onChange = { Settings.updatePro { p -> p.copy(gpuLayers = it.toInt()) } }
            )
            SliderRow(
                label = "ПОТОКИ",
                value = state.pro.threads.toFloat(),
                range = 0f..16f,
                format = "%.0f",
                onChange = { Settings.updatePro { p -> p.copy(threads = it.toInt()) } }
            )
            SliderRow(
                label = "КОНТЕКСТ",
                value = state.pro.contextSize.toFloat(),
                range = 512f..32768f,
                format = "%.0f",
                onChange = { Settings.updatePro { p -> p.copy(contextSize = it.toInt()) } }
            )
            SliderRow(
                label = "BATCH",
                value = state.pro.batchSize.toFloat(),
                range = 64f..2048f,
                format = "%.0f",
                onChange = { Settings.updatePro { p -> p.copy(batchSize = it.toInt()) } }
            )
        }

        // ─── Генерация ─────────────────────────────────────────────
        Card {
            Label("ГЕНЕРАЦИЯ ОТВЕТА")
            Spacer(Modifier.height(10.dp))
            SliderRow(
                label = "TEMPERATURE",
                value = state.gen.temperature,
                range = 0.05f..2f,
                format = "%.2f",
                onChange = { Settings.updateGen { g -> g.copy(temperature = it) } }
            )
            SliderRow(
                label = "TOP-K",
                value = state.gen.topK.toFloat(),
                range = 1f..200f,
                format = "%.0f",
                onChange = { Settings.updateGen { g -> g.copy(topK = it.toInt()) } }
            )
            SliderRow(
                label = "MAX TOKENS",
                value = state.gen.maxTokens.toFloat(),
                range = 16f..2048f,
                format = "%.0f",
                onChange = { Settings.updateGen { g -> g.copy(maxTokens = it.toInt()) } }
            )
            SliderRow(
                label = "REP. PENALTY",
                value = state.gen.repetitionPenalty,
                range = 1f..2f,
                format = "%.2f",
                onChange = { Settings.updateGen { g -> g.copy(repetitionPenalty = it) } }
            )
            SwitchRow(
                title = "Стоп по «Пользователь:»",
                subtitle = "Обрывать ответ, если модель начала продолжать пользователя",
                checked = state.gen.stopOnUserMarker,
                onChange = { Settings.updateGen { g -> g.copy(stopOnUserMarker = it) } }
            )
        }

        // ─── Парсер ────────────────────────────────────────────────
        if (!chatOnlyEdition) {
            Card {
                Label("ПАРСЕР ВИКИПЕДИИ")
                Spacer(Modifier.height(10.dp))
                SliderRow(
                    label = "ВСЕГО СТАТЕЙ",
                    value = state.parser.totalArticles.toFloat(),
                    range = 5f..5000f,
                    format = "%.0f",
                    onChange = { Settings.updateParser { p -> p.copy(totalArticles = it.toInt()) } }
                )
                SliderRow(
                    label = "МИН. ДЛИНА",
                    value = state.parser.minChars.toFloat(),
                    range = 500f..50000f,
                    format = "%.0f",
                    onChange = { Settings.updateParser { p -> p.copy(minChars = it.toInt()) } }
                )
                SliderRow(
                    label = "МАКС. СТАТЕЙ / ТЕМУ",
                    value = state.parser.maxArticlesPerTopic.toFloat(),
                    range = 20f..2000f,
                    format = "%.0f",
                    onChange = { Settings.updateParser { p -> p.copy(maxArticlesPerTopic = it.toInt()) } }
                )
                SliderRow(
                    label = "ГЛУБИНА ПОДКАТЕГОРИЙ",
                    value = state.parser.maxSubcategoryDepth.toFloat(),
                    range = 0f..4f,
                    format = "%.0f",
                    onChange = { Settings.updateParser { p -> p.copy(maxSubcategoryDepth = it.toInt()) } }
                )
                SliderRow(
                    label = "ПАУЗА, МС",
                    value = state.parser.requestDelayMs.toFloat(),
                    range = 100f..2000f,
                    format = "%.0f",
                    onChange = { Settings.updateParser { p -> p.copy(requestDelayMs = it.toInt()) } }
                )
            }
        }

        // ─── Обучение ──────────────────────────────────────────────
        if (!chatOnlyEdition) {
            Card {
                Label("ОБУЧЕНИЕ")
                Spacer(Modifier.height(10.dp))
                SliderRow(
                    label = "LEARNING RATE",
                    value = state.train.learningRate,
                    range = 1e-5f..3e-3f,
                    format = "%.5f",
                    onChange = { Settings.updateTrain { t -> t.copy(learningRate = it) } }
                )
                SliderRow(
                    label = "WEIGHT DECAY",
                    value = state.train.weightDecay,
                    range = 0f..0.2f,
                    format = "%.3f",
                    onChange = { Settings.updateTrain { t -> t.copy(weightDecay = it) } }
                )
                SliderRow(
                    label = "GRAD CLIP",
                    value = state.train.gradClip,
                    range = 0.1f..10f,
                    format = "%.2f",
                    onChange = { Settings.updateTrain { t -> t.copy(gradClip = it) } }
                )
                SliderRow(
                    label = "SEQ LEN",
                    value = state.train.seqLen.toFloat(),
                    range = ArchitectureLimits.MIN_SEQ_LEN.toFloat()..
                            ArchitectureLimits.MAX_SEQ_LEN.toFloat(),
                    format = "%.0f",
                    onChange = { Settings.updateTrain { t -> t.copy(seqLen = it.toInt()) } }
                )
                SliderRow(
                    label = "SAVE EVERY",
                    value = state.train.saveEvery.toFloat(),
                    range = 50f..20000f,
                    format = "%.0f",
                    onChange = { Settings.updateTrain { t -> t.copy(saveEvery = it.toInt()) } }
                )
                SliderRow(
                    label = "WARMUP",
                    value = state.train.warmupSteps.toFloat(),
                    range = 0f..5000f,
                    format = "%.0f",
                    onChange = { Settings.updateTrain { t -> t.copy(warmupSteps = it.toInt()) } }
                )
                SliderRow(
                    label = "LR DECAY STEPS",
                    value = state.train.lrDecaySteps.toFloat(),
                    range = 500f..200000f,
                    format = "%.0f",
                    onChange = { Settings.updateTrain { t -> t.copy(lrDecaySteps = it.toInt()) } }
                )
                SliderRow(
                    label = "VAL SPLIT %",
                    value = state.train.valSplitPercent * 100f,
                    range = 1f..30f,
                    format = "%.0f",
                    onChange = { Settings.updateTrain { t -> t.copy(valSplitPercent = it / 100f) } }
                )
                SliderRow(
                    label = "VAL CHECK EVERY",
                    value = state.train.valCheckEvery.toFloat(),
                    range = 50f..5000f,
                    format = "%.0f",
                    onChange = { Settings.updateTrain { t -> t.copy(valCheckEvery = it.toInt()) } }
                )
                SliderRow(
                    label = "EARLY STOP PATIENCE",
                    value = state.train.earlyStopPatience.toFloat(),
                    range = 0f..30f,
                    format = "%.0f",
                    onChange = { Settings.updateTrain { t -> t.copy(earlyStopPatience = it.toInt()) } }
                )
                Spacer(Modifier.height(6.dp))
                SwitchRow(
                    title = "Сохранять best-чекпойнт",
                    subtitle = "Копия модели с лучшим val-loss",
                    checked = state.train.saveBestCheckpoint,
                    onChange = { Settings.updateTrain { t -> t.copy(saveBestCheckpoint = it) } }
                )
                SwitchRow(
                    title = "LR schedule",
                    subtitle = state.train.lrSchedule.name,
                    checked = state.train.lrSchedule != LrSchedule.Constant,
                    onChange = {
                        Settings.updateTrain { t ->
                            t.copy(lrSchedule = if (it) LrSchedule.Cosine else LrSchedule.Constant)
                        }
                    }
                )
            }

            // ─── Архитектура ───────────────────────────────────────
            Card {
                Label("АРХИТЕКТУРА MICRO")
                Spacer(Modifier.height(6.dp))
                Text(
                    "Пресеты меняют dModel, головы, слои, seq и lr сразу. Custom — ручная настройка.",
                    color = LumyColors.Dim, fontSize = 10.sp, lineHeight = 14.sp
                )
                Spacer(Modifier.height(10.dp))

                PresetRow(
                    current = state.train.preset,
                    onSelect = { Settings.applyPreset(it) }
                )

                val params = ModelPreset.estimateParams(
                    vocabSize = 200,
                    dModel = state.train.dModel,
                    nLayers = state.train.nLayers
                )
                val mem = ModelPreset.estimateMemoryMb(params)

                Spacer(Modifier.height(10.dp))
                StatRow("ПАРАМЕТРЫ (оценка)", formatCount(params.toInt()))
                StatRow("ПАМЯТЬ (веса+Adam)", "$mem МБ")
                if (mem >= ArchitectureLimits.MEMORY_WARNING_MB) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            LumyIcons.Warning,
                            null,
                            tint = LumyColors.AccentEnd,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Большая модель. Обучение займёт очень долго и может упасть по памяти.",
                            color = LumyColors.AccentEnd,
                            fontSize = 10.sp, lineHeight = 14.sp
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                SliderRow(
                    label = "D_MODEL",
                    value = state.train.dModel.toFloat(),
                    range = ArchitectureLimits.MIN_D_MODEL.toFloat()..
                            ArchitectureLimits.MAX_D_MODEL.toFloat(),
                    format = "%.0f",
                    onChange = {
                        Settings.updateTrain { t ->
                            t.copy(dModel = it.toInt(), preset = ModelPreset.Custom)
                        }
                    }
                )
                SliderRow(
                    label = "N_HEADS",
                    value = state.train.nHeads.toFloat(),
                    range = ArchitectureLimits.MIN_HEADS.toFloat()..
                            ArchitectureLimits.MAX_HEADS.toFloat(),
                    format = "%.0f",
                    onChange = {
                        Settings.updateTrain { t ->
                            t.copy(nHeads = it.toInt(), preset = ModelPreset.Custom)
                        }
                    }
                )
                SliderRow(
                    label = "N_LAYERS",
                    value = state.train.nLayers.toFloat(),
                    range = ArchitectureLimits.MIN_LAYERS.toFloat()..
                            ArchitectureLimits.MAX_LAYERS.toFloat(),
                    format = "%.0f",
                    onChange = {
                        Settings.updateTrain { t ->
                            t.copy(nLayers = it.toInt(), preset = ModelPreset.Custom)
                        }
                    }
                )
                if (state.train.dModel % state.train.nHeads != 0) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "N_Heads должен делить dModel нацело. Сейчас ${state.train.dModel % state.train.nHeads} в остатке.",
                        color = LumyColors.AccentEnd, fontSize = 10.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(LumyColors.Panel)
            .border(1.dp, LumyColors.Line, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) { content() }
}

@Composable
private fun Label(text: String) {
    Text(
        text, color = LumyColors.Dim, fontSize = 10.sp,
        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, letterSpacing = 1.sp
    )
}

@Composable
private fun StatRow(label: String, value: String, accent: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = LumyColors.Dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.weight(1f))
        Text(
            value,
            color = if (accent) LumyColors.AccentEnd else LumyColors.Text,
            fontSize = 12.sp, fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: String = "%.2f",
    onChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = LumyColors.Dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.weight(1f))
        Text(
            format.format(value),
            color = LumyColors.Text, fontSize = 12.sp, fontFamily = FontFamily.Monospace
        )
    }
    Slider(
        value = value,
        onValueChange = onChange,
        valueRange = range,
        colors = SliderDefaults.colors(
            thumbColor = LumyColors.AccentStart,
            activeTrackColor = LumyColors.AccentStart,
            inactiveTrackColor = LumyColors.Line
        )
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = LumyColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = LumyColors.Dim, fontSize = 10.sp, lineHeight = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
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

@Composable
private fun ThemeRow(current: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    val themes = listOf(
        ThemeMode.Dark to "Dark",
        ThemeMode.Light to "Light",
        ThemeMode.System to "Auto",
        ThemeMode.Ocean to "Ocean",
        ThemeMode.Sunset to "Sunset",
        ThemeMode.Forest to "Forest"
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        themes.forEach { (mode, label) ->
            val active = mode == current
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .then(
                        if (active) Modifier.background(LumyColors.AccentGradient)
                        else Modifier
                            .background(LumyColors.Bg)
                            .border(1.dp, LumyColors.Line, RoundedCornerShape(10.dp))
                    )
                    .clickable { onSelect(mode) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    color = if (active) LumyColors.Bg else LumyColors.Dim,
                    fontSize = 10.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun PresetRow(current: ModelPreset, onSelect: (ModelPreset) -> Unit) {
    val presets = listOf(
        ModelPreset.Nano,
        ModelPreset.Micro,
        ModelPreset.Small,
        ModelPreset.Medium,
        ModelPreset.Large,
        ModelPreset.Custom
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        presets.chunked(3).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                row.forEach { preset ->
                    val active = preset == current
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .then(
                                if (active) Modifier.background(LumyColors.AccentGradient)
                                else Modifier
                                    .background(LumyColors.Bg)
                                    .border(1.dp, LumyColors.Line, RoundedCornerShape(10.dp))
                            )
                            .clickable { onSelect(preset) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            preset.shortLabel,
                            color = if (active) LumyColors.Bg else LumyColors.Text,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
                // Если в последней строке меньше 3, заполняем пустыми
                repeat(3 - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            current.description,
            color = LumyColors.Dim, fontSize = 10.sp, lineHeight = 14.sp
        )
        if (current.warning != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                current.warning,
                color = LumyColors.AccentEnd, fontSize = 10.sp, lineHeight = 14.sp
            )
        }
    }
}

private fun formatCount(n: Int): String = when {
    n >= 1_000_000_000 -> "%.2fB".format(n / 1_000_000_000f)
    n >= 1_000_000 -> "%.2fM".format(n / 1_000_000f)
    n >= 1_000 -> "%.1fk".format(n / 1_000f)
    else -> n.toString()
}