package com.lumy.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumy.brain.LumyFile
import com.lumy.brain.MemKind
import com.lumy.brain.MemoryStore
import com.lumy.brain.ProjectStore
import com.lumy.nn.InferenceEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StatsScreen() {
    val projects by ProjectStore.projects.collectAsState()
    val memory by MemoryStore.entries.collectAsState()
    var selId by remember { mutableStateOf(ProjectStore.APP_ID) }
    val sel = projects.firstOrNull { it.id == selId } ?: projects.firstOrNull()
    val timeFmt = SimpleDateFormat("d MMM HH:mm:ss", Locale("ru"))

    LazyColumn(Modifier.fillMaxSize()) {
        item { KHeader("Статистика", "Модель и каждый проект отдельно") }

        item {
            KCard {
                KLabel("МОДЕЛЬ")
                KGap(6)
                Pair2("Параметров", if (InferenceEngine.isMicroLoaded) LumyFile.paramsLabel(InferenceEngine.paramCount) else "не загружена")
                Pair2("Словарь, символов", InferenceEngine.vocabSize.toString())
                Pair2("Шагов обучения", InferenceEngine.trainedSteps.toString())
                Pair2("Записей в памяти", memory.size.toString())
                Pair2("Выучено пар и фактов", (memory.count { it.kind == MemKind.PAIR || it.kind == MemKind.FACT }).toString())
                Pair2("Запросов всего", projects.sumOf { it.requests }.toString())
            }
        }

        item {
            LazyRow(Modifier.padding(vertical = 6.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(projects, key = { it.id }) { p ->
                    val on = p.id == sel?.id
                    Text(
                        p.name, fontSize = 12.sp, color = if (on) LumyColors.Bg else LumyColors.Text,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp))
                            .then(if (on) Modifier.background(LumyColors.AccentGradient) else Modifier.border(1.dp, LumyColors.Line, RoundedCornerShape(10.dp)))
                            .clickable { selId = p.id }.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        if (sel != null) {
            item {
                KCard {
                    KLabel("ПРОЕКТ · ${sel.name.uppercase()}")
                    KGap(6)
                    Pair2("Запросов", sel.requests.toString())
                    Pair2("Ошибок", sel.errors.toString())
                    Pair2("Средняя задержка", "${sel.avgMs} мс")
                    Pair2("Символов получено / отдано", "${sel.inChars} / ${sel.outChars}")
                    Pair2("Последний запрос", if (sel.lastUsed == 0L) "—" else timeFmt.format(Date(sel.lastUsed)))
                    KGap(10)
                    KLabel("ЗАПРОСОВ ПО ДНЯМ (14 ДНЕЙ)")
                    KGap(6)
                    Bars(ProjectStore.lastDays(sel, 14).map { it.second })
                    KGap(8)
                    KButton("Сбросить статистику", { ProjectStore.resetStats(sel.id) }, danger = true)
                }
            }
            item { Text("Последние запросы", color = LumyColors.Dim, fontSize = 11.sp, modifier = Modifier.padding(20.dp, 8.dp, 20.dp, 2.dp)) }
            if (sel.log.isEmpty()) item {
                Text("Запросов ещё не было.", color = LumyColors.Dim, fontSize = 12.sp, modifier = Modifier.padding(20.dp, 4.dp))
            }
            items(sel.log) { l ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 3.dp)) {
                    Text(if (l.ok) "✓" else "✗", color = if (l.ok) LumyColors.AccentEnd else androidx.compose.ui.graphics.Color(0xFFFF5A6E), fontSize = 12.sp)
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        Text("${timeFmt.format(Date(l.ts))} · ${l.ms} мс · ${l.inChars}→${l.outChars}", color = LumyColors.Text, fontSize = 11.sp)
                        if (l.note.isNotBlank()) Text(l.note, color = LumyColors.Dim, fontSize = 10.sp)
                    }
                }
            }
        }
        item { KGap(24) }
    }
}

@Composable
private fun Pair2(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, color = LumyColors.Dim, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(value, color = LumyColors.Text, fontSize = 12.sp)
    }
}

@Composable
private fun Bars(values: List<Int>) {
    val a = LumyColors.AccentStart
    val b = LumyColors.Line
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().height(70.dp)) {
        val n = values.size.coerceAtLeast(1)
        val gap = 4.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        values.forEachIndexed { i, v ->
            val h = if (v == 0) 2.dp.toPx() else size.height * v / max
            drawRect(
                color = if (v == 0) b else a,
                topLeft = Offset(i * (w + gap), size.height - h),
                size = Size(w, h)
            )
        }
    }
}
