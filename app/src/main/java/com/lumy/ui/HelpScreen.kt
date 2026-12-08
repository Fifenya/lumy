package com.lumy.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumy.brain.PendingStore
import com.lumy.brain.Remote
import com.lumy.brain.RemoteClient
import com.lumy.brain.RemoteStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Ссылка lumy://join?…, пришедшая снаружи (из мессенджера). */
object InviteInbox {
    val link = MutableStateFlow<String?>(null)
}

@Composable
fun HelpScreen() {
    val pending by PendingStore.items.collectAsState()
    val remotes by RemoteStore.items.collectAsState()
    val invite by InviteInbox.link.collectAsState()
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf<Remote?>(null) }
    var adding by remember { mutableStateOf(false) }

    val opened = open
    if (opened != null) {
        BackHandler { open = null }
        RemoteChat(opened) { open = null }
        return
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item { KHeader("Помощь", "Учить чужую Lumy или принимать помощь от друзей", LumyIcons.Users) }

        // ─── я владелец: очередь предложений ───
        item {
            KCard {
                KLabel("ПРЕДЛОЖЕНИЯ ОТ ПОМОЩНИКОВ · ${pending.size}")
                KGap(4)
                Text(
                    "Помощник присылает пары «вопрос → ответ». Пока ты не принял — в память и в обучение они не попадают. " +
                            "Чтобы помощник учил без проверки, выключи «только с моего одобрения» в его проекте.",
                    color = LumyColors.Dim, fontSize = 11.sp, lineHeight = 14.sp
                )
                if (pending.isNotEmpty()) {
                    KGap(8)
                    KButtonRow {
                        KButton("Принять все", { scope.launch { pending.map { it.id }.forEach { PendingStore.approve(it) } } }, primary = true)
                        KButton("Отклонить все", { pending.map { it.id }.forEach { PendingStore.reject(it) } }, danger = true)
                    }
                }
            }
        }
        items(pending, key = { it.id }) { s ->
            KCard {
                Text(s.who, color = LumyColors.AccentEnd, fontSize = 11.sp)
                Text(s.q, color = LumyColors.Text, fontSize = 13.sp)
                Text("→ ${s.a}", color = LumyColors.Text, fontSize = 13.sp)
                KGap(6)
                KButtonRow {
                    KButton("Принять", { scope.launch { PendingStore.approve(s.id) } }, primary = true)
                    KButton("Отклонить", { PendingStore.reject(s.id) })
                }
            }
        }

        // ─── я помощник: подключения к чужим Lumy ───
        item {
            KCard {
                KLabel("Я ПОМОГАЮ ДРУГОЙ LUMY")
                KGap(4)
                Text(
                    "Вставь ссылку-приглашение lumy://… или адрес (ip:порт, ссылка trycloudflare, адрес Tailscale) и ключ, который дал владелец. " +
                            "Делать можно только то, что он разрешил.",
                    color = LumyColors.Dim, fontSize = 11.sp, lineHeight = 14.sp
                )
                KGap(8)
                KButton("Подключиться", { adding = true }, primary = true, icon = LumyIcons.Plus)
            }
        }
        items(remotes, key = { it.id }) { r ->
            KCard {
                Text(r.name, color = LumyColors.Text, fontSize = 15.sp)
                Text(r.url, color = LumyColors.Dim, fontSize = 11.sp)
                KGap(6)
                KButtonRow {
                    KButton("Открыть", { open = r }, primary = true)
                    KButton("Удалить", { RemoteStore.delete(r.id) }, danger = true)
                }
            }
        }
        item { KGap(24) }
    }

    if (adding || invite != null) {
        val parsed = invite?.let { RemoteClient.parseInvite(it) }
        AddRemoteDialog(
            initName = parsed?.first.orEmpty(), initUrl = parsed?.second.orEmpty(), initKey = parsed?.third.orEmpty(),
            onOk = { n, u, k -> RemoteStore.add(n, u, k); adding = false; InviteInbox.link.value = null },
            onCancel = { adding = false; InviteInbox.link.value = null }
        )
    }
}

@Composable
private fun AddRemoteDialog(
    initName: String, initUrl: String, initKey: String,
    onOk: (String, String, String) -> Unit, onCancel: () -> Unit
) {
    var name by remember { mutableStateOf(initName) }
    var url by remember { mutableStateOf(initUrl) }
    var key by remember { mutableStateOf(initKey) }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = LumyColors.Panel,
        title = { Text("Подключение к Lumy", color = LumyColors.Text, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                KField(name, { name = it }, "Название (необязательно)")
                KField(url, {
                    url = it
                    RemoteClient.parseInvite(it)?.let { (n, u, k) -> name = n; url = u; key = k }
                }, "Ссылка lumy://… или адрес")
                KField(key, { key = it }, "Ключ lumy-…")
            }
        },
        confirmButton = {
            TextButton(onClick = { if (url.isNotBlank() && key.isNotBlank()) onOk(name, url, key) }) {
                Text("Подключить", color = LumyColors.AccentStart)
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Отмена", color = LumyColors.Dim) } }
    )
}

private data class RMsg(val text: String, val user: Boolean, val system: Boolean = false)

@Composable
private fun RemoteChat(r: Remote, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var me by remember { mutableStateOf<RemoteClient.Me?>(null) }
    var error by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var teachIdx by remember { mutableStateOf<Int?>(null) }
    val msgs = remember { mutableStateListOf<RMsg>() }
    val list = rememberLazyListState()

    var online by remember { mutableStateOf<Boolean?>(null) }
    // проверяем связь каждые 15 секунд, пока открыт чат
    LaunchedEffect(r.id) {
        while (true) {
            runCatching { RemoteClient.me(r) }
                .onSuccess { me = it; error = ""; online = true }
                .onFailure { error = it.message ?: "нет связи"; online = false }
            kotlinx.coroutines.delay(15_000)
        }
    }
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) list.animateScrollToItem(msgs.size - 1) }

    fun send() {
        val t = input.trim()
        if (t.isEmpty() || busy) return
        input = ""
        msgs.add(RMsg(t, true))
        busy = true
        scope.launch {
            val hist = msgs.filter { !it.system }.map { it.text to it.user }
            runCatching { RemoteClient.chat(r, hist) }
                .onSuccess { msgs.add(RMsg(it.ifBlank { "…" }, false)) }
                .onFailure { msgs.add(RMsg("Ошибка: ${it.message}", false, system = true)) }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.padding(16.dp, 12.dp)) {
            Row(Modifier.clickable { onBack() }.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                KIcon(LumyIcons.Back, LumyColors.AccentStart, 16.dp)
                Text("Назад", color = LumyColors.AccentStart, fontSize = 13.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.name, color = LumyColors.Text, fontSize = 18.sp, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(10.dp))
                KStatusDot(
                    when (online) { true -> LumyColors.AccentEnd; false -> Ds.Danger; null -> LumyColors.Dim }
                )
                Text(
                    when (online) { true -> "  на связи"; false -> "  нет связи"; null -> "  проверяю" },
                    color = LumyColors.Dim, fontSize = 11.sp, maxLines = 1, softWrap = false
                )
            }
            val m = me
            Text(
                when {
                    error.isNotEmpty() -> "Нет связи: $error"
                    m == null -> "Проверяю права…"
                    else -> buildString {
                        append(if (m.chat) "переписка: можно" else "переписка: нельзя")
                        append(" · ")
                        append(if (!m.learn) "обучение: нельзя" else if (m.approval) "обучение: с одобрением владельца" else "обучение: можно")
                        if (m.learn && m.left >= 0) append(" · осталось сегодня ${m.left}")
                    }
                },
                color = if (error.isNotEmpty()) androidx.compose.ui.graphics.Color(0xFFFF5A6E) else LumyColors.Dim,
                fontSize = 11.sp, lineHeight = 14.sp
            )
        }

        LazyColumn(Modifier.weight(1f), state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(msgs.size) { i ->
                val m = msgs[i]
                Column(Modifier.fillMaxWidth(), horizontalAlignment = if (m.user) Alignment.End else Alignment.Start) {
                    Text(
                        m.text,
                        color = if (m.user) LumyColors.Bg else LumyColors.Text, fontSize = 14.sp,
                        modifier = Modifier.widthIn(max = 290.dp).clip(RoundedCornerShape(16.dp))
                            .then(if (m.user) Modifier.background(LumyColors.AccentGradient) else Modifier.background(LumyColors.Panel))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                    if (!m.user && !m.system && me?.learn == true) {
                        Row(Modifier.clickable { teachIdx = i }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            KIcon(LumyIcons.Pencil, LumyColors.Dim, 12.dp)
                            Text(" Научить правильному", color = LumyColors.Dim, fontSize = 10.sp)
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            KField(input, { input = it }, if (busy) "жду ответ…" else "Сообщение", Modifier.weight(1f))
            KIconButton(LumyIcons.ArrowUp, { send() }, primary = true, size = 40.dp)
        }
    }

    val ti = teachIdx
    if (ti != null && ti in msgs.indices) {
        var q = ""
        for (i in ti - 1 downTo 0) if (msgs[i].user) { q = msgs[i].text; break }
        val question = q
        KPrompt("Как нужно было ответить?", "Правильный ответ", ok = "Отправить", onOk = { a ->
            teachIdx = null
            scope.launch {
                runCatching { RemoteClient.learn(r, question, a) }
                    .onSuccess {
                        msgs.add(RMsg(if (it == "pending") "Отправлено владельцу на одобрение." else "Lumy выучила.", false, system = true))
                        runCatching { me = RemoteClient.me(r) }
                    }
                    .onFailure { msgs.add(RMsg("Не принято: ${it.message}", false, system = true)) }
            }
        }, onCancel = { teachIdx = null })
    }
}
