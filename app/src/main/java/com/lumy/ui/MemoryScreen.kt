package com.lumy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumy.brain.Brain
import com.lumy.brain.MemEntry
import com.lumy.brain.MemKind
import com.lumy.brain.MemoryStore
import com.lumy.data.ExtraSettings
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Filter(val label: String) { All("Все"), Fresh("Свежее"), Learned("Выученное"), Archive("Архив") }

@Composable
fun MemoryScreen() {
    val all by MemoryStore.entries.collectAsState()
    val extra by ExtraSettings.state.collectAsState()
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf(Filter.All) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmRebuild by remember { mutableStateOf(false) }
    var addFact by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val shown = all.filter {
        when (filter) {
            Filter.All -> true
            Filter.Fresh -> !it.archived && it.kind == MemKind.USER
            Filter.Learned -> it.kind != MemKind.USER
            Filter.Archive -> it.archived
        }
    }

    Column(Modifier.fillMaxSize()) {
        KHeader(
            "Память",
            "${MemoryStore.count(archived = false)} в свежей · ${MemoryStore.count(archived = true)} томов в архиве · " +
                    "${MemoryStore.count(MemKind.PAIR) + MemoryStore.count(MemKind.FACT)} выучено",
            LumyIcons.Archive
        )
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KButton("Факт", { addFact = true }, primary = true, icon = LumyIcons.Plus)
            KButton("В архив", icon = LumyIcons.Archive, onClick = {
                val n = MemoryStore.compact(extra.hotLimit)
                info = if (n == 0) "Сворачивать нечего (лимит свежего — ${extra.hotLimit})." else "Свёрнуто реплик: $n."
            })
            KButton(if (busy) "Пересборка…" else "Пересобрать", { if (!busy) confirmRebuild = true })
            KButton("Стереть", { confirmClear = true }, danger = true, icon = LumyIcons.Trash)
        }
        if (info.isNotEmpty()) Text(info, color = LumyColors.Dim, fontSize = 11.sp, modifier = Modifier.padding(16.dp, 8.dp))
        Row(Modifier.padding(16.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (f in Filter.entries) KChip(f.label, f == filter) { filter = f }
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (shown.isEmpty()) item {
                Text("Здесь пока пусто.", color = LumyColors.Dim, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
            }
            items(shown, key = { it.id }) { e -> MemRow(e) { MemoryStore.delete(e.id) } }
        }
    }

    if (addFact) KPrompt("Запомнить факт", "Например: меня зовут Алекс", ok = "Запомнить", onOk = {
        addFact = false
        scope.launch { Brain.remember(it, "app") }
    }, onCancel = { addFact = false })

    if (confirmClear) KConfirm("Стереть всю память?", "Записи исчезнут. Веса сети останутся — чтобы убрать и их, нажми «Пересобрать».", "Стереть",
        onYes = { MemoryStore.clear(); confirmClear = false }, onNo = { confirmClear = false })

    if (confirmRebuild) KConfirm(
        "Пересобрать нейросеть?",
        "Lumy вернётся к исходной обученной модели и заново выучит только то, что сейчас лежит в свежей памяти и в выученном. Всё удалённое будет забыто по-настоящему.",
        "Пересобрать",
        onYes = {
            confirmRebuild = false
            busy = true
            scope.launch {
                val r = Brain.rebuild { info = "Пересборка: ${(it * 100).toInt()}%" }
                busy = false
                info = r.fold({ "Готово, переучено записей: $it." }, { "Не получилось: ${it.message}" })
            }
        }, onNo = { confirmRebuild = false })
}

@Composable
private fun MemRow(e: MemEntry, onDelete: () -> Unit) {
    val icon = when {
        e.archived -> LumyIcons.Archive
        e.kind == MemKind.PAIR -> LumyIcons.Spark
        e.kind == MemKind.FACT -> LumyIcons.Pin
        e.kind == MemKind.NOTE -> LumyIcons.Book
        else -> LumyIcons.Chat
    }
    val date = SimpleDateFormat("d MMM HH:mm", Locale("ru")).format(Date(e.ts))
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp).clip(RoundedCornerShape(12.dp))
            .background(LumyColors.Panel).padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        KIcon(icon, if (e.kind == MemKind.PAIR || e.kind == MemKind.FACT) LumyColors.AccentStart else LumyColors.Dim, 18.dp)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(e.q, color = LumyColors.Text, fontSize = 13.sp)
            if (e.a.isNotBlank() && e.a != e.q) Text("→ ${e.a}", color = LumyColors.AccentEnd, fontSize = 12.sp)
            Text(
                "$date · ${if (e.source == "app") "приложение" else e.source}" + if (e.archived) " · ×${e.count}" else "",
                color = LumyColors.Dim, fontSize = 10.sp
            )
        }
        KIconButton(LumyIcons.Close, onDelete, size = 30.dp)
    }
}
