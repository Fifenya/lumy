package com.lumy.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumy.brain.Project
import com.lumy.brain.ProjectStore
import com.lumy.brain.RemoteClient
import com.lumy.data.ExtraSettings
import com.lumy.server.ApiService
import com.lumy.server.LumyServer

private fun copy(ctx: Context, label: String, text: String) {
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
        .setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
fun ProjectsScreen() {
    val ctx = LocalContext.current
    val server by LumyServer.status.collectAsState()
    val act by LumyServer.activity.collectAsState()
    val extra by ExtraSettings.state.collectAsState()
    val projects by ProjectStore.projects.collectAsState()
    var creating by remember { mutableStateOf(false) }
    var helperCreating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Project?>(null) }
    var revealed by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf("") }

    val list = projects.filter { !it.isApp }
    val baseUrl = server.urls.lastOrNull() ?: "http://127.0.0.1:${extra.serverPort}/v1"

    LazyColumn(Modifier.fillMaxSize()) {
        item { KHeader("Проекты", "Подключай Lumy к своим программам по API, как к OpenAI", LumyIcons.Network) }

        item {
            KCard {
                KLabel("API-СЕРВЕР")
                KGap(6)
                KSwitch(
                    if (server.running) "Работает" else "Выключен",
                    if (server.running) server.urls.joinToString("\n") else server.error.ifEmpty { "Включи, чтобы проекты могли обращаться к Lumy" },
                    server.running,
                    { if (it) ApiService.start(ctx) else ApiService.stop(ctx) }
                )
                if (server.running) Text(
                    "Сейчас запросов: ${act.active} · всего: ${act.total}" +
                            if (act.lastAt != 0L) " · последний: " + java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(act.lastAt)) +
                                    (if (act.lastProject.isNotEmpty()) " (${act.lastProject})" else "") else "",
                    color = LumyColors.Dim, fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp)
                )
                KSwitch("Доступ из сети Wi-Fi", "Выкл — только это устройство (127.0.0.1). Вкл — любое устройство в сети с ключом. Применится при перезапуске сервера.",
                    extra.serverLan, { v -> ExtraSettings.update { it.copy(serverLan = v) } })
                KSwitch("Запускать вместе с приложением", "", extra.serverAutostart, { v -> ExtraSettings.update { it.copy(serverAutostart = v) } })
                KField(extra.publicUrl, { v -> ExtraSettings.update { it.copy(publicUrl = v.trim()) } },
                    "Публичный адрес для друзей (необязательно)")
                Text(
                    "Через интернет: в Termux `cloudflared tunnel --url http://127.0.0.1:${extra.serverPort}` даст https://….trycloudflare.com — " +
                            "вставь его сюда. Через Tailscale: включи «Доступ из сети» и впиши http://100.x.x.x:${extra.serverPort}. " +
                            "Без ключа никто ничего не сделает, после 10 неверных ключей адрес блокируется на 10 минут.",
                    color = LumyColors.Dim, fontSize = 10.sp, lineHeight = 13.sp, modifier = Modifier.padding(vertical = 6.dp)
                )
                KSlider("ПОРТ", extra.serverPort.toFloat(), 1024f..65000f, "%.0f") { v -> ExtraSettings.update { it.copy(serverPort = v.toInt()) } }
            }
        }

        item {
            KButtonRow(Modifier.padding(16.dp, 8.dp)) {
                KButton("Новый проект", { creating = true }, primary = true, icon = LumyIcons.Plus)
                KButton("Помощник", { helperCreating = true }, icon = LumyIcons.Users)
            }
        }

        if (list.isEmpty()) item {
            Text("Проектов пока нет. Создай — получишь ключ и адрес для подключения.", color = LumyColors.Dim, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
        }

        items(list, key = { it.id }) { p ->
            KCard {
                Text(p.name, color = LumyColors.Text, fontSize = 15.sp)
                Text(
                    "${p.requests} запросов · ${p.errors} ошибок · ${p.avgMs} мс в среднем" +
                            if (p.lastUsed != 0L && System.currentTimeMillis() - p.lastUsed < 60_000) " · активен" else "",
                    color = LumyColors.Dim, fontSize = 11.sp
                )
                KGap(8)
                KLabel("КЛЮЧ")
                Text(
                    if (revealed == p.id) p.key else p.key.take(9) + "••••••••••••••••••••",
                    color = LumyColors.Text, fontSize = 12.sp, fontFamily = FontFamily.Monospace
                )
                KGap(6)
                KButtonRow {
                    KButton(if (revealed == p.id) "Скрыть" else "Показать", { revealed = if (revealed == p.id) null else p.id }, icon = LumyIcons.Eye)
                    KButton(if (copied == p.id + "k") "Скопировано" else "Ключ", { copy(ctx, "key", p.key); copied = p.id + "k" }, icon = LumyIcons.Key)
                    KButton(if (copied == p.id + "u") "Скопировано" else "Адрес", { copy(ctx, "url", baseUrl); copied = p.id + "u" })
                    KButton(if (copied == p.id + "i") "Скопировано" else "Приглашение", {
                        copy(ctx, "invite", RemoteClient.inviteLink(p.name, extra.publicUrl.ifBlank { baseUrl }, p.key))
                        copied = p.id + "i"
                    })
                    KButton(if (copied == p.id + "c") "Скопировано" else "curl", {
                        copy(ctx, "curl",
                            "curl $baseUrl/chat/completions -H \"Authorization: Bearer ${p.key}\" " +
                                    "-H \"Content-Type: application/json\" " +
                                    "-d '{\"messages\":[{\"role\":\"user\",\"content\":\"Привет\"}]}'")
                        copied = p.id + "c"
                    })
                }
                KGap(6)
                KSwitch("Может переписываться", "", p.allowChat, { v -> ProjectStore.update(p.id) { it.copy(allowChat = v) } })
                KSwitch("Обучение — только с моего одобрения", "Пары попадают во вкладку «Помощь» и ждут твоего решения", p.requireApproval,
                    { v -> ProjectStore.update(p.id) { it.copy(requireApproval = v) } })
                KSlider("ЛИМИТ ОБУЧЕНИЯ В СУТКИ (0 = БЕЗ ЛИМИТА)", p.learnLimit.toFloat(), 0f..500f, "%.0f") { v ->
                    ProjectStore.update(p.id) { it.copy(learnLimit = v.toInt()) }
                }
                KSwitch("Включён", "", p.enabled, { v -> ProjectStore.update(p.id) { it.copy(enabled = v) } })
                KSwitch("Может учить Lumy", "Его реплики пойдут в память и обучение; разрешён /v1/learn", p.allowLearn,
                    { v -> ProjectStore.update(p.id) { it.copy(allowLearn = v) } })
                KSwitch("Может вызывать агента", "Калькулятор, время, память, Википедия", p.allowAgent,
                    { v -> ProjectStore.update(p.id) { it.copy(allowAgent = v) } })
                KButtonRow {
                    KButton("Новый ключ", { ProjectStore.regenerateKey(p.id) })
                    KButton("Удалить", { deleting = p }, danger = true, icon = LumyIcons.Trash)
                }
            }
        }
        item { KGap(24) }
    }

    if (creating) KPrompt("Новый проект", "Название, например «Мой бот»", ok = "Создать", onOk = {
        ProjectStore.create(it); creating = false
    }, onCancel = { creating = false })

    if (helperCreating) KPrompt("Пригласить помощника", "Имя друга", ok = "Создать", onOk = {
        ProjectStore.create(it, helper = true); helperCreating = false
    }, onCancel = { helperCreating = false })

    deleting?.let { p ->
        KConfirm("Удалить «${p.name}»?", "Ключ перестанет работать, статистика проекта удалится.", "Удалить",
            onYes = { ProjectStore.delete(p.id); deleting = null }, onNo = { deleting = null })
    }
}
