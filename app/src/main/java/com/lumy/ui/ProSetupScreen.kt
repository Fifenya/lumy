package com.lumy.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumy.data.Settings
import com.lumy.nn.LlamaBridge
import com.lumy.nn.ProEngine
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun ProSetupScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by Settings.state.collectAsState()

    var statusMessage by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            // Берём читаемый путь. Storage Access Framework даёт content://,
            // но llama.cpp умеет работать только с file path, поэтому копируем
            // в app-specific папку.
            val name = queryFileName(context, uri) ?: "model.gguf"
            val target = File(context.filesDir, "pro/$name").also { it.parentFile?.mkdirs() }
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            }.onSuccess {
                Settings.updatePro { p -> p.copy(modelPath = target.absolutePath) }
                statusMessage = "Файл скопирован: ${target.name} (${target.length() / 1024 / 1024} МБ)"
            }.onFailure {
                statusMessage = "Не удалось скопировать: ${it.message}"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LumyColors.Bg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
    ) {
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
                Icon(LumyIcons.Spark, null, tint = LumyColors.Bg, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Lumy Pro", color = LumyColors.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text("llama.cpp · GGUF", color = LumyColors.Dim, fontSize = 11.sp)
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

        SectionCard {
            SectionLabel("СОСТОЯНИЕ")
            Spacer(Modifier.height(6.dp))
            InfoRow("Нативная библиотека", if (LlamaBridge.isAvailable) "загружена" else "не собрана")
            InfoRow("Версия llama.cpp", LlamaBridge.version())
            if (!LlamaBridge.isAvailable && LlamaBridge.errorMessage != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    LlamaBridge.errorMessage ?: "",
                    color = LumyColors.AccentEnd,
                    fontSize = 10.sp, lineHeight = 14.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Spacer(Modifier.height(6.dp))
            InfoRow("Модель загружена", if (ProEngine.isLoaded) "да" else "нет")
            if (ProEngine.isLoaded) {
                InfoRow("Имя", ProEngine.currentName)
                InfoRow("Контекст", ProEngine.currentContextSize.toString())
            }
        }

        SectionCard {
            SectionLabel("GGUF ФАЙЛ")
            Spacer(Modifier.height(6.dp))
            Text(
                "Выбери .gguf файл. Подойдут Qwen2.5-0.5B-Instruct, TinyLlama-1.1B-Chat, " +
                        "Qwen2.5-1.5B-Instruct и подобные в Q4_K_M или Q5_K_M.",
                color = LumyColors.Dim, fontSize = 10.sp, lineHeight = 14.sp
            )
            Spacer(Modifier.height(10.dp))
            if (state.pro.isConfigured) {
                InfoRow("Файл", File(state.pro.modelPath).name)
                InfoRow("Путь", state.pro.modelPath)
            } else {
                InfoRow("Файл", "не выбран")
            }
            Spacer(Modifier.height(10.dp))

            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(LumyColors.AccentGradient)
                        .clickable(enabled = !loading) {
                            picker.launch(arrayOf("*/*"))
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Выбрать .gguf", color = LumyColors.Bg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                if (state.pro.isConfigured) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(LumyColors.Panel)
                            .border(1.dp, LumyColors.Line, RoundedCornerShape(12.dp))
                            .clickable(enabled = !loading) {
                                loading = true
                                scope.launch {
                                    val f = File(state.pro.modelPath)
                                    val res = ProEngine.load(
                                        file = f,
                                        contextSize = state.pro.contextSize,
                                        gpuLayers = state.pro.gpuLayers,
                                        threads = state.pro.threads
                                    )
                                    loading = false
                                    statusMessage = res.fold(
                                        onSuccess = { "Модель загружена: ${f.name}" },
                                        onFailure = { "Ошибка: ${it.message}" }
                                    )
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (loading) "Загрузка…" else "Загрузить",
                            color = LumyColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        if (statusMessage != null) {
            SectionCard {
                SectionLabel("СТАТУС")
                Spacer(Modifier.height(6.dp))
                Text(
                    statusMessage ?: "",
                    color = LumyColors.Text,
                    fontSize = 11.sp, lineHeight = 15.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        SectionCard {
            SectionLabel("КАК ПОЛУЧИТЬ .GGUF")
            Spacer(Modifier.height(6.dp))
            Text(
                "1. Открой huggingface.co и найди модель, например Qwen/Qwen2.5-0.5B-Instruct-GGUF.\n" +
                        "2. Скачай файл с суффиксом .gguf (Q4_K_M — оптимальный баланс).\n" +
                        "3. Здесь выбери его через кнопку выше.\n\n" +
                        "Для работы Pro нужна собранная liblumy_llama.so — см. FAQ.",
                color = LumyColors.Dim, fontSize = 10.sp, lineHeight = 15.sp
            )
        }

        Spacer(Modifier.height(32.dp))
    }
}

private fun queryFileName(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }.getOrNull()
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
    ) { content() }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text, color = LumyColors.Dim, fontSize = 10.sp,
        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, letterSpacing = 1.sp
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = LumyColors.Dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.weight(1f))
        Text(value, color = LumyColors.Text, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
    }
}