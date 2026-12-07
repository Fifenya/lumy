package com.lumy.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumy.brain.Brain
import com.lumy.brain.LumyFile
import com.lumy.data.ExtraSettings
import com.lumy.nn.InferenceEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val SWATCHES = listOf(
    0xFF7C5CFF, 0xFF4ECBFF, 0xFFFF6B35, 0xFFFFB627, 0xFF4CAF50,
    0xFF8BC34A, 0xFFE91E63, 0xFFFF5A6E, 0xFF00B4D8, 0xFFB388FF
)

@Composable
private fun Swatches(current: Long, onPick: (Long) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
        Text(
            "тема", fontSize = 10.sp, color = LumyColors.Dim,
            modifier = Modifier.clip(CircleShape)
                .border(1.dp, if (current == 0L) LumyColors.Text else LumyColors.Line, CircleShape)
                .clickable { onPick(0L) }.padding(horizontal = 8.dp, vertical = 6.dp)
        )
        for (c in SWATCHES) {
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(Color(c))
                    .border(2.dp, if (current == c) LumyColors.Text else Color.Transparent, CircleShape)
                    .clickable { onPick(c) }
            )
        }
    }
}

/** Блоки настроек v0.3. Вставляются в SettingsDialog. */
@Composable
fun BrainSettingsSection() {
    val ctx = LocalContext.current
    val x by ExtraSettings.state.collectAsState()
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var pendingName by remember { mutableStateOf(x.modelName) }

    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) scope.launch {
            val r = ctx.contentResolver.openOutputStream(uri)?.use { Brain.exportLumy(it) }
            status = r?.fold({ "Сохранено: $it" }, { "Ошибка: ${it.message}" }) ?: "Не удалось открыть файл"
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            status = "Читаю и проверяю подпись…"
            val bytes = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            }
            status = if (bytes == null) "Не удалось прочитать файл"
            else Brain.importLumy(bytes).fold({ "Загружено: $it" }, { "Отклонено: ${it.message}" })
        }
    }

    // ─── Обучение и агент ──────────────────────────────────────
    KCard {
        KLabel("ОБУЧЕНИЕ В ДИАЛОГЕ")
        KGap(6)
        KSwitch("Учиться на разговорах", "Реплики собеседника попадают в память, сеть делает пару шагов обучения", x.learnOnline,
            { v -> ExtraSettings.update { it.copy(learnOnline = v) } })
        KSlider("ШАГОВ НА РЕПЛИКУ", x.learnSteps.toFloat(), 1f..8f, "%.0f") { v -> ExtraSettings.update { it.copy(learnSteps = v.toInt()) } }
        KSlider("ШАГОВ НА ПРАВКУ", x.teachSteps.toFloat(), 4f..40f, "%.0f") { v -> ExtraSettings.update { it.copy(teachSteps = v.toInt()) } }
        KSlider("СКОРОСТЬ ОБУЧЕНИЯ", x.learnLr * 1e5f, 1f..30f, "%.0f e-5") { v -> ExtraSettings.update { it.copy(learnLr = v / 1e5f) } }
        KSlider("ПОРОГ ПАМЯТИ-ОТВЕТА", x.recallThreshold, 0.3f..0.95f, "%.2f") { v -> ExtraSettings.update { it.copy(recallThreshold = v) } }
        KSlider("ЛИМИТ СВЕЖЕЙ ПАМЯТИ", x.hotLimit.toFloat(), 20f..500f, "%.0f") { v -> ExtraSettings.update { it.copy(hotLimit = v.toInt()) } }
        KSwitch("Агент", "Калькулятор, время, «запомни / забудь / вспомни», «учи вопрос => ответ», Википедия", x.agentEnabled,
            { v -> ExtraSettings.update { it.copy(agentEnabled = v) } })
    }

    // ─── Дизайн ────────────────────────────────────────────────
    KCard {
        KLabel("ДИЗАЙН")
        KGap(6)
        Text("Акцент, начало", color = LumyColors.Dim, fontSize = 11.sp)
        Swatches(x.accentStart) { c -> ExtraSettings.update { it.copy(accentStart = c) } }
        Text("Акцент, конец", color = LumyColors.Dim, fontSize = 11.sp)
        Swatches(x.accentEnd) { c -> ExtraSettings.update { it.copy(accentEnd = c) } }
        KSlider("РАЗМЕР ТЕКСТА В ЧАТЕ", x.fontScale, 0.8f..1.4f, "%.2f×") { v -> ExtraSettings.update { it.copy(fontScale = v) } }
        KSlider("СКРУГЛЕНИЕ ПУЗЫРЕЙ", x.bubbleRadius.toFloat(), 4f..28f, "%.0f") { v -> ExtraSettings.update { it.copy(bubbleRadius = v.toInt()) } }
    }

    // ─── Файл .lumy ────────────────────────────────────────────
    KCard {
        KLabel("МОДЕЛЬ В ФАЙЛЕ .LUMY")
        KGap(6)
        KField(pendingName, { pendingName = it; ExtraSettings.update { s -> s.copy(modelName = LumyFile.sanitize(it)) } }, "Имя нейросети")
        KGap(6)
        val params = InferenceEngine.paramCount
        Text(
            if (InferenceEngine.isMicroLoaded) "Файл: ${LumyFile.fileName(x.modelName, params)}" else "Модель не загружена — экспортировать нечего",
            color = LumyColors.Dim, fontSize = 11.sp
        )
        KGap(8)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KButton("Сохранить", {
                if (!InferenceEngine.isMicroLoaded) { status = "Сначала загрузи или обучи модель"; return@KButton }
                scope.launch {
                    val f: File = Brain.exportFolderFile(x.modelName, params)
                    val r = withContext(Dispatchers.IO) { f.outputStream().use { Brain.exportLumy(it) } }
                    status = r.fold({ "Сохранено: ${f.absolutePath}" }, { "Ошибка: ${it.message}" })
                }
            }, primary = true)
            KButton("Сохранить как…", {
                if (InferenceEngine.isMicroLoaded) saveAs.launch(LumyFile.fileName(x.modelName, params)) else status = "Сначала загрузи или обучи модель"
            })
            KButton("Открыть", { open.launch(arrayOf("*/*")) })
        }
        if (status.isNotEmpty()) Text(status, color = LumyColors.Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        Text(
            "Внутри: веса, словарь и память. Файл подписан — изменённый или чужой не откроется. Ключи проектов в файл не попадают.",
            color = LumyColors.Dim, fontSize = 10.sp, lineHeight = 13.sp, modifier = Modifier.padding(top = 6.dp)
        )
    }
}
