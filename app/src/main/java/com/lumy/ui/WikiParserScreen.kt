package com.lumy.ui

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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumy.data.Corpus
import com.lumy.data.wiki.ParseProgress
import com.lumy.data.wiki.WikiParser
import com.lumy.data.wiki.WikipediaClient
import com.lumy.data.wiki.WikiTopic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class TopicRow(
    var category: String,
    var langCode: String,
    var weight: Float
)

private val AUTO_TOPICS = listOf(
    Triple("Физика", "ru", 1.0f),
    Triple("Химия", "ru", 0.8f),
    Triple("Биология", "ru", 0.8f),
    Triple("Математика", "ru", 0.8f),
    Triple("История", "ru", 1.0f),
    Triple("География", "ru", 0.6f),
    Triple("Астрономия", "ru", 0.7f),
    Triple("Программирование", "ru", 0.7f),
    Triple("Фізіка", "be", 0.4f),
    Triple("Гісторыя", "be", 0.4f)
)

@Composable
fun WikiParserScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = remember { CoroutineScope(Job() + Dispatchers.Main) }

    val topics = remember { mutableStateListOf(TopicRow("Физика", "ru", 1f)) }

    var autoMode by remember { mutableStateOf(true) }
    var totalArticles by remember { mutableStateOf(30) }
    var minChars by remember { mutableStateOf(3000) }
    var newTopicText by remember { mutableStateOf("") }
    var newTopicLang by remember { mutableStateOf("ru") }

    var progress by remember { mutableStateOf<ParseProgress?>(null) }
    var running by remember { mutableStateOf(false) }
    var parseJob by remember { mutableStateOf<Job?>(null) }
    var corpusInfo by remember { mutableStateOf<Corpus.Info?>(null) }

    LaunchedEffect(Unit) {
        corpusInfo = withContext(Dispatchers.IO) { Corpus.info(context) }
    }

    fun refreshCorpus() {
        scope.launch {
            corpusInfo = withContext(Dispatchers.IO) { Corpus.info(context) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LumyColors.Bg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
    ) {
        // Header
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
                Icon(LumyIcons.Book, null, tint = LumyColors.Bg, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Парсер Википедии", color = LumyColors.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text("темы · веса · автосохранение", color = LumyColors.Dim, fontSize = 11.sp)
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

        // Состояние корпуса
        Card {
            SectionLabel("CORPUS")
            Spacer(Modifier.height(6.dp))
            val info = corpusInfo
            if (info != null) {
                InfoRow("Файлов", info.totalFiles.toString())
                InfoRow("Внешних", info.externalFileCount.toString())
                InfoRow("Символов", formatCount(info.chars))
                InfoRow("Vocab", info.distinctChars.toString())
                if (info.topicFolders.isNotEmpty()) {
                    InfoRow("Тем", info.topicFolders.joinToString(", "))
                }
                InfoRow("Папка", info.externalDir.substringAfterLast('/'))
            } else {
                InfoRow("Состояние", "загрузка…")
            }
        }

        // Режим
        Card {
            SectionLabel("РЕЖИМ")
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Автоматический подбор",
                        color = LumyColors.Text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (autoMode) "10 категорий: физика, химия, история, программирование, бел. физика…"
                        else "Категории задаёшь сам",
                        color = LumyColors.Dim,
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = autoMode,
                    onCheckedChange = { autoMode = it },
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

        // Ручные темы (только когда авто off)
        if (!autoMode) {
            Card {
                SectionLabel("ТЕМЫ")
                Spacer(Modifier.height(6.dp))
                Text(
                    "Каждая тема — категория Википедии. Вес определяет, сколько статей по ней тянем.",
                    color = LumyColors.Dim, fontSize = 10.sp, lineHeight = 14.sp
                )
                Spacer(Modifier.height(10.dp))

                topics.forEachIndexed { idx, topic ->
                    TopicEditor(
                        topic = topic,
                        onWeightChange = { topics[idx] = topics[idx].copy(weight = it) },
                        onRemove = { topics.removeAt(idx) }
                    )
                    Spacer(Modifier.height(8.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(LumyColors.Bg)
                            .border(1.dp, LumyColors.Line, RoundedCornerShape(10.dp))
                            .padding(2.dp)
                    ) {
                        listOf("ru" to "RU", "be" to "BE").forEach { (code, label) ->
                            val active = newTopicLang == code
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .then(if (active) Modifier.background(LumyColors.AccentGradient) else Modifier)
                                    .clickable { newTopicLang = code }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    label,
                                    color = if (active) LumyColors.Bg else LumyColors.Dim,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(LumyColors.Bg)
                            .border(1.dp, LumyColors.Line, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        if (newTopicText.isEmpty()) {
                            Text("Категория (напр. Физика)", color = LumyColors.Dim, fontSize = 12.sp)
                        }
                        BasicTextField(
                            value = newTopicText,
                            onValueChange = { newTopicText = it },
                            textStyle = TextStyle(color = LumyColors.Text, fontSize = 13.sp),
                            cursorBrush = SolidColor(LumyColors.AccentEnd),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(LumyColors.AccentGradient)
                            .clickable(enabled = !running && newTopicText.isNotBlank()) {
                                topics.add(TopicRow(newTopicText.trim(), newTopicLang, 1f))
                                newTopicText = ""
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("+", color = LumyColors.Bg, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Параметры
        Card {
            SectionLabel("ПАРАМЕТРЫ")
            Spacer(Modifier.height(6.dp))
            SliderRow("ВСЕГО СТАТЕЙ", totalArticles.toFloat(), 5f..200f, "%.0f", !running) {
                totalArticles = it.toInt()
            }
            SliderRow("МИН. ДЛИНА", minChars.toFloat(), 500f..10000f, "%.0f", !running) {
                minChars = it.toInt()
            }
            Text(
                "Статьи короче мин. длины после очистки отбрасываются.",
                color = LumyColors.Dim, fontSize = 10.sp, lineHeight = 14.sp
            )
        }

        // Прогресс
        val p = progress
        if (p != null) {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("ПРОГРЕСС")
                    Spacer(Modifier.width(8.dp))
                    if (running) PulseDot(color = LumyColors.AccentEnd, size = 6.dp)
                }
                Spacer(Modifier.height(6.dp))
                InfoRow("Фаза", p.phase)
                if (p.topicTotal > 0) {
                    InfoRow("Тема", "${p.topicIndex + 1}/${p.topicTotal}: ${p.currentTopic}")
                }
                if (p.articleTotal > 0) {
                    InfoRow("Статья", "${p.articleIndex}/${p.articleTotal}: ${p.currentArticle.take(30)}")
                }
                InfoRow("Сохранено", p.articlesSaved.toString())
                InfoRow("Пропущено", p.articlesSkipped.toString())
                InfoRow("Символов", formatCount(p.charsSaved.toInt()))

                if (p.messages.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(LumyColors.Line)
                    )
                    Spacer(Modifier.height(8.dp))
                    p.messages.forEach { m ->
                        Text(
                            m,
                            color = if (m.startsWith("✗") || p.phase == "error") LumyColors.AccentEnd else LumyColors.Dim,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 14.sp
                        )
                    }
                }
            }
        }

        // Кнопка
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            if (running) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(LumyColors.Panel)
                        .border(1.dp, LumyColors.Line, RoundedCornerShape(16.dp))
                        .clickable {
                            parseJob?.cancel()
                            parseJob = null
                            running = false
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(LumyIcons.Stop, null, tint = LumyColors.Text, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Остановить", color = LumyColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .then(Modifier.background(LumyColors.AccentGradient))
                        .clickable {
                            running = true
                            val wikiTopics: List<WikiTopic> = if (autoMode) {
                                AUTO_TOPICS.map { (cat, lang, w) ->
                                    WikiTopic(
                                        category = cat,
                                        lang = if (lang == "be") WikipediaClient.WikiLang.Belarusian
                                        else WikipediaClient.WikiLang.Russian,
                                        weight = w
                                    )
                                }
                            } else {
                                topics.map {
                                    WikiTopic(
                                        category = it.category,
                                        lang = if (it.langCode == "be") WikipediaClient.WikiLang.Belarusian
                                        else WikipediaClient.WikiLang.Russian,
                                        weight = it.weight
                                    )
                                }
                            }
                            val parser = WikiParser(context)
                            parseJob = scope.launch {
                                try {
                                    parser.parse(wikiTopics, totalArticles, minChars)
                                        .collect { progress = it }
                                } finally {
                                    running = false
                                    refreshCorpus()
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AnimatedSpark(
                            modifier = Modifier.size(16.dp),
                            tint = LumyColors.Bg,
                            active = false
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Начать парсинг",
                            color = LumyColors.Bg,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun TopicEditor(
    topic: TopicRow,
    onWeightChange: (Float) -> Unit,
    onRemove: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(LumyColors.Bg)
            .border(1.dp, LumyColors.Line, RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(LumyColors.AccentStart.copy(alpha = 0.15f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    topic.langCode.uppercase(),
                    color = LumyColors.AccentEnd,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                topic.category,
                color = LumyColors.Text,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Text(
                "%.0f%%".format(topic.weight * 100),
                color = LumyColors.AccentEnd,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(LumyColors.Panel)
                    .border(1.dp, LumyColors.Line, RoundedCornerShape(8.dp))
                    .clickable { onRemove() },
                contentAlignment = Alignment.Center
            ) {
                Icon(LumyIcons.Close, null, tint = LumyColors.Dim, modifier = Modifier.size(12.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        Slider(
            value = topic.weight,
            onValueChange = onWeightChange,
            valueRange = 0.1f..5f,
            colors = SliderDefaults.colors(
                thumbColor = LumyColors.AccentStart,
                activeTrackColor = LumyColors.AccentStart,
                inactiveTrackColor = LumyColors.Line
            )
        )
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
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = LumyColors.Dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.weight(1f))
        Text(value, color = LumyColors.Text, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: String,
    enabled: Boolean = true,
    onChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = LumyColors.Dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.weight(1f))
        Text(format.format(value), color = LumyColors.Text, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
    }
    Slider(
        value = value,
        onValueChange = onChange,
        valueRange = range,
        enabled = enabled,
        colors = SliderDefaults.colors(
            thumbColor = if (enabled) LumyColors.AccentStart else LumyColors.Dim,
            activeTrackColor = if (enabled) LumyColors.AccentStart else LumyColors.Line,
            inactiveTrackColor = LumyColors.Line
        )
    )
}

private fun formatCount(n: Int): String = when {
    n >= 1_000_000 -> "%.2fM".format(n / 1_000_000f)
    n >= 1_000 -> "%.1fk".format(n / 1_000f)
    else -> n.toString()
}