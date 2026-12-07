package com.lumy.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumy.brain.Brain
import com.lumy.data.ActiveModel
import com.lumy.data.ExtraSettings
import com.lumy.data.Corpus
import com.lumy.data.Settings
import com.lumy.nn.GenEvent
import com.lumy.nn.GenStats
import com.lumy.nn.InferenceEngine
import com.lumy.nn.ModelStore
import com.lumy.nn.ProEngine
import com.lumy.nn.Tokenizer
import com.lumy.service.TrainingPhase
import com.lumy.service.TrainingService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import java.io.File

/** Чат живёт между переключениями вкладок. */
object ChatHistory {
    val messages = mutableStateListOf<ChatMessage>()
    @Volatile var started = false
}

data class ChatMessage(
    val text: String,
    val fromUser: Boolean,
    val modelTag: String? = null,
    val streaming: Boolean = false,
    val stats: GenStats? = null,
    /** Системное сообщение — рендерится не как пузырь, а как разделитель. */
    val isSystem: Boolean = false
)

@Composable
fun ChatScreen(
    hasFileAccess: Boolean,
    chatOnlyEdition: Boolean,
    onRequestAccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = remember { CoroutineScope(Job() + Dispatchers.Main) }
    val settings by Settings.state.collectAsState()
    val trainingState by TrainingService.state.collectAsState()

    var input by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var showFaq by remember { mutableStateOf(false) }
    var showTraining by remember { mutableStateOf(false) }
    var showProSetup by remember { mutableStateOf(false) }
    var generating by remember { mutableStateOf(false) }
    var generationJob by remember { mutableStateOf<Job?>(null) }

    val messages = ChatHistory.messages
    var teachIdx by remember { mutableStateOf<Int?>(null) }
    val listState = rememberLazyListState()

    // ─── Первичная загрузка ────────────────────────────────────────
    LaunchedEffect(Unit) {
        if (ChatHistory.started) return@LaunchedEffect
        ChatHistory.started = true
        messages.add(
            ChatMessage(
                "Привет. Я Lumy — маленькая нейросеть прямо на твоём телефоне.",
                false
            )
        )

        if (chatOnlyEdition) {
            // В chat-версии ждём готовый чекпойнт, иначе — сообщение
            val ckpt = withContext(Dispatchers.IO) { ModelStore.latest(context) }
            if (ckpt == null) {
                messages.add(
                    ChatMessage(
                        "Модель не найдена. Открой настройки и подключи GGUF в режиме Pro.",
                        false, isSystem = true
                    )
                )
            } else if (ckpt.hasVocab) {
                val res = InferenceEngine.loadMicro(ckpt)
                if (res.isSuccess) {
                    messages.add(
                        ChatMessage(
                            "Micro готова: ${ckpt.name} (${formatSize(ckpt.sizeBytes)}).",
                            false, isSystem = true
                        )
                    )
                } else {
                    messages.add(
                        ChatMessage(
                            "Не удалось загрузить ${ckpt.name}: ${res.exceptionOrNull()?.message}",
                            false, isSystem = true
                        )
                    )
                }
            }
        } else {
            // full-версия — показываем статистику корпуса
            val info = withContext(Dispatchers.IO) { Corpus.info(context) }
            val text = withContext(Dispatchers.IO) { Corpus.load(context) }
            val tk = if (text.isNotEmpty()) Tokenizer.build(text) else null
            if (text.isEmpty() || tk == null) {
                messages.add(
                    ChatMessage(
                        "Корпус пуст. Положи .txt в assets/corpus/ или в папку Corpus.",
                        false, isSystem = true
                    )
                )
            } else {
                val ext = if (info.externalFileCount > 0) ", внешних ${info.externalFileCount}" else ""
                messages.add(
                    ChatMessage(
                        "Корпус: ${info.chars} символов, ${info.distinctChars} уникальных, " +
                                "файлов ${info.totalFiles}$ext, vocab ${tk.vocabSize}.",
                        false, isSystem = true
                    )
                )
            }

            val ckpt = withContext(Dispatchers.IO) { ModelStore.latest(context) }
            if (ckpt == null) {
                messages.add(
                    ChatMessage(
                        "Пока не обучена. Открой панель обучения — потом возвращайся.",
                        false, isSystem = true
                    )
                )
            } else if (!ckpt.hasVocab) {
                messages.add(
                    ChatMessage(
                        "Чекпойнт ${ckpt.name} найден, но рядом нет .vocab.",
                        false, isSystem = true
                    )
                )
            } else {
                val res = InferenceEngine.loadMicro(ckpt)
                if (res.isSuccess) {
                    messages.add(
                        ChatMessage(
                            "Micro загружена: ${ckpt.name} (${formatSize(ckpt.sizeBytes)}).",
                            false, isSystem = true
                        )
                    )
                } else {
                    messages.add(
                        ChatMessage(
                            "Не смогла загрузить ${ckpt.name}: ${res.exceptionOrNull()?.message}",
                            false, isSystem = true
                        )
                    )
                }
            }
        }
    }

    // Автозагрузка Pro при выборе модели
    LaunchedEffect(settings.activeModel, settings.pro.modelPath) {
        if (settings.activeModel == ActiveModel.Pro && settings.pro.isConfigured) {
            val f = File(settings.pro.modelPath)
            if (f.exists() && (!ProEngine.isLoaded || ProEngine.currentPath != f.absolutePath)) {
                val res = ProEngine.load(
                    file = f,
                    contextSize = settings.pro.contextSize,
                    gpuLayers = settings.pro.gpuLayers,
                    threads = settings.pro.threads
                )
                if (res.isSuccess) {
                    messages.add(
                        ChatMessage("Pro загружена: ${f.name}", false, isSystem = true)
                    )
                } else {
                    messages.add(
                        ChatMessage(
                            "Pro не загрузилась: ${res.exceptionOrNull()?.message}",
                            false, isSystem = true
                        )
                    )
                }
            }
        }
    }

    // Автоперезагрузка Micro после обучения
    var lastTrainingPhase by remember { mutableStateOf<TrainingPhase?>(null) }
    LaunchedEffect(trainingState.phase) {
        val prev = lastTrainingPhase
        lastTrainingPhase = trainingState.phase
        if (prev == TrainingPhase.TRAINING && trainingState.phase == TrainingPhase.IDLE) {
            val ckpt = withContext(Dispatchers.IO) { ModelStore.latest(context) }
            if (ckpt != null && ckpt.hasVocab) {
                val res = InferenceEngine.loadMicro(ckpt)
                if (res.isSuccess) {
                    messages.add(
                        ChatMessage(
                            "Micro обновлена: ${ckpt.name} (${formatSize(ckpt.sizeBytes)}).",
                            false, isSystem = true
                        )
                    )
                }
            }
        }
    }

    LaunchedEffect(messages.size, messages.lastOrNull()?.text) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    fun buildHistoryForPrompt(upToIndex: Int): List<Pair<String, Boolean>> {
        val out = ArrayList<Pair<String, Boolean>>()
        for (i in 0..minOf(upToIndex, messages.size - 1)) {
            val m = messages[i]
            if (m.isSystem) continue
            if (m.modelTag != null || m.fromUser) {
                if (m.text.isBlank()) continue
                out.add(m.text to m.fromUser)
            }
        }
        return out
    }

    fun launchGeneration(userText: String, historyEnd: Int) {
        generating = true
        val placeholderIdx = messages.size
        messages.add(ChatMessage("", false, modelTag = "…", streaming = true))

        generationJob = scope.launch {
            try {
                val history = buildHistoryForPrompt(historyEnd)
                val sb = StringBuilder()
                val isPro = settings.activeModel == ActiveModel.Pro

                // агент → выученная память → модель; после ответа Lumy учится на реплике
                val flow = Brain.chat(history, "app", learn = true, allowAgent = true)

                flow.collect { ev ->
                    when (ev) {
                        is GenEvent.Chunk -> {
                            sb.append(ev.text)
                            messages[placeholderIdx] = ChatMessage(
                                sb.toString(),
                                false,
                                modelTag = if (isPro) "Pro" else "Micro",
                                streaming = true
                            )
                        }
                        is GenEvent.Done -> {
                            messages[placeholderIdx] = ChatMessage(
                                sb.toString().ifEmpty { "…" },
                                false,
                                modelTag = if (isPro) "Pro" else "Micro",
                                streaming = false,
                                stats = ev.stats
                            )
                        }
                        is GenEvent.Error -> {
                            messages[placeholderIdx] = ChatMessage(
                                "Ошибка: ${ev.message}",
                                false,
                                modelTag = if (isPro) "Pro" else "Micro",
                                streaming = false
                            )
                        }
                    }
                }
            } catch (t: Throwable) {
                messages[placeholderIdx] = ChatMessage(
                    "Ошибка генерации: ${t.message}",
                    false, streaming = false
                )
            } finally {
                generating = false
            }
        }
    }

    fun send() {
        val text = input.trim()
        if (text.isEmpty() || generating) return
        input = ""
        val idx = messages.size
        messages.add(ChatMessage(text, true))

        val model = settings.activeModel
        if (model == ActiveModel.Pro) {
            if (!ProEngine.isLoaded) {
                messages.add(
                    ChatMessage(
                        "Pro не загружена. Открой настройки → Pro и выбери .gguf.",
                        false, isSystem = true
                    )
                )
                return
            }
        } else {
            if (!InferenceEngine.isMicroLoaded && !Brain.canAnswerWithoutModel(text)) {
                messages.add(
                    ChatMessage(
                        "Micro не загружена. Запусти обучение или выбери Pro.",
                        false, isSystem = true
                    )
                )
                return
            }
        }

        launchGeneration(text, historyEnd = idx)
    }

    fun regenerateAt(index: Int) {
        if (generating) return
        val msg = messages.getOrNull(index) ?: return
        if (msg.fromUser || msg.isSystem) return
        var userIdx = -1
        for (i in index - 1 downTo 0) {
            if (messages[i].fromUser) { userIdx = i; break }
        }
        if (userIdx < 0) return

        messages.removeAt(index)
        launchGeneration(messages[userIdx].text, historyEnd = userIdx)
    }

    Scaffold(
        containerColor = LumyColors.Bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopBar(
                activeModel = settings.activeModel,
                microReady = InferenceEngine.isMicroLoaded,
                proReady = ProEngine.isLoaded,
                trainingActive = trainingState.phase == TrainingPhase.TRAINING,
                chatOnlyEdition = chatOnlyEdition,
                onModelChange = { Settings.setActiveModel(it) },
                onProSetupClick = { showProSetup = true },
                onTrainingClick = { if (!chatOnlyEdition) showTraining = true },
                onSettingsClick = { showSettings = true }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
        ) {
            if (!hasFileAccess && !chatOnlyEdition) {
                PermissionBanner(onClick = onRequestAccess)
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages.size) { idx ->
                    val msg = messages[idx]
                    if (msg.isSystem) {
                        SystemDivider(msg.text)
                    } else {
                        MessageBubble(
                            msg = msg,
                            onCopy = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                        as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Lumy", msg.text))
                            },
                            onRegenerate = { regenerateAt(idx) },
                            onTeach = { teachIdx = idx },
                            onDelete = { messages.removeAt(idx) }
                        )
                    }
                }
            }
            InputBar(
                value = input,
                generating = generating,
                placeholder = when {
                    generating -> "генерирую…"
                    settings.activeModel == ActiveModel.Pro -> "Спроси Pro…"
                    else -> "Спроси Micro…"
                },
                onValueChange = { input = it },
                onSend = { send() },
                onStop = {
                    generationJob?.cancel()
                    generationJob = null
                    generating = false
                }
            )
        }
    }

    teachIdx?.let { ti ->
        val msg = messages.getOrNull(ti)
        if (msg != null) {
            var q = msg.text
            if (!msg.fromUser) {
                q = ""
                for (i in ti - 1 downTo 0) if (messages[i].fromUser) { q = messages[i].text; break }
            }
            val question = q
            KPrompt(
                title = if (msg.fromUser) "Что отвечать на это?" else "Как нужно было ответить?",
                hint = "Правильный ответ", ok = "Научить",
                onOk = { a ->
                    teachIdx = null
                    scope.launch {
                        Brain.teach(question, a, "app")
                        messages.add(ChatMessage("Выучила: «${question.take(40)}» → «${a.take(40)}»", false, isSystem = true))
                    }
                },
                onCancel = { teachIdx = null }
            )
        }
    }

    if (showSettings) {
        Dialog(
            onDismissRequest = { showSettings = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            SettingsDialog(
                chatOnlyEdition = chatOnlyEdition,
                onClose = { showSettings = false },
                onOpenFaq = {
                    showSettings = false
                    showFaq = true
                }
            )
        }
    }

    if (showFaq) {
        Dialog(
            onDismissRequest = { showFaq = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            FaqScreen(onClose = { showFaq = false })
        }
    }

    if (showTraining && !chatOnlyEdition) {
        Dialog(
            onDismissRequest = { showTraining = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            TrainingPanel(onClose = { showTraining = false })
        }
    }

    if (showProSetup) {
        Dialog(
            onDismissRequest = { showProSetup = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            ProSetupScreen(onClose = { showProSetup = false })
        }
    }
}

@Composable
private fun SystemDivider(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(LumyColors.Line)
        )
        Text(
            text = "  $text  ",
            color = LumyColors.Dim,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(LumyColors.Line)
        )
    }
}

@Composable
private fun PermissionBanner(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(LumyColors.Panel)
            .border(1.dp, LumyColors.AccentStart, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(LumyIcons.Warning, null, tint = LumyColors.AccentStart, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "Нужен доступ к файлам",
                color = LumyColors.Text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.size(2.dp))
            Text(
                "Без него чекпойнты уходят в служебную папку. Нажми, чтобы открыть настройки.",
                color = LumyColors.Dim,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}

@Composable
private fun TopBar(
    activeModel: ActiveModel,
    microReady: Boolean,
    proReady: Boolean,
    trainingActive: Boolean,
    chatOnlyEdition: Boolean,
    onModelChange: (ActiveModel) -> Unit,
    onProSetupClick: () -> Unit,
    onTrainingClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(LumyColors.Bg)
            .windowInsetsPadding(WindowInsets.statusBars)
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
            AnimatedSpark(
                modifier = Modifier.size(20.dp),
                tint = LumyColors.Bg,
                active = trainingActive
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("Lumy", color = LumyColors.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (chatOnlyEdition) "chat edition" else "v0.5.0-alpha",
                color = LumyColors.Dim, fontSize = 11.sp
            )
        }
        ModelPicker(
            selected = activeModel,
            microReady = microReady,
            proReady = proReady,
            onSelect = { model ->
                if (model == ActiveModel.Pro && !proReady) {
                    onProSetupClick()
                } else {
                    onModelChange(model)
                }
            }
        )
        if (!chatOnlyEdition) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(LumyColors.Panel)
                    .border(1.dp, LumyColors.Line, RoundedCornerShape(10.dp))
                    .clickable { onTrainingClick() },
                contentAlignment = Alignment.Center
            ) {
                AnimatedTune(
                    modifier = Modifier.size(18.dp),
                    tint = LumyColors.Text,
                    active = trainingActive
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(LumyColors.Panel)
                .border(1.dp, LumyColors.Line, RoundedCornerShape(10.dp))
                .clickable { onSettingsClick() },
            contentAlignment = Alignment.Center
        ) {
            Icon(LumyIcons.Settings, "Settings", tint = LumyColors.Text, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    msg: ChatMessage,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit,
    onTeach: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val ex by ExtraSettings.state.collectAsState()
    val rr = ex.bubbleRadius.dp
    val rs = (ex.bubbleRadius / 3).coerceAtLeast(2).dp
    val boxAlignment = if (msg.fromUser) Alignment.CenterEnd else Alignment.CenterStart
    val columnAlignment = if (msg.fromUser) Alignment.End else Alignment.Start

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = boxAlignment
    ) {
        Column(horizontalAlignment = columnAlignment) {
            Box {
                Box(
                    modifier = Modifier
                        .widthIn(max = 280.dp)
                        .clip(
                            RoundedCornerShape(
                                topStart = rr,
                                topEnd = rr,
                                bottomStart = if (msg.fromUser) rr else rs,
                                bottomEnd = if (msg.fromUser) rs else rr
                            )
                        )
                        .then(
                            if (msg.fromUser) {
                                Modifier.background(LumyColors.AccentGradient)
                            } else {
                                Modifier
                                    .background(LumyColors.Panel)
                                    .border(
                                        1.dp,
                                        LumyColors.Line,
                                        RoundedCornerShape(
                                            topStart = rr,
                                            topEnd = rr,
                                            bottomStart = rs,
                                            bottomEnd = rr
                                        )
                                    )
                            }
                        )
                        .combinedClickable(
                            onClick = { },
                            onLongClick = { menuOpen = true }
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = msg.text.ifEmpty { if (msg.streaming) "" else "…" },
                            color = if (msg.fromUser) LumyColors.Bg else LumyColors.Text,
                            fontSize = (14 * ex.fontScale).sp,
                            lineHeight = (20 * ex.fontScale).sp
                        )
                        if (msg.streaming) {
                            Spacer(Modifier.width(3.dp))
                            PulsingCursor(
                                color = if (msg.fromUser) LumyColors.Bg else LumyColors.AccentEnd,
                                height = 16.dp
                            )
                        }
                    }
                }

                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Копировать", fontSize = 13.sp) },
                        onClick = { menuOpen = false; onCopy() }
                    )
                    if (!msg.fromUser && !msg.streaming) {
                        DropdownMenuItem(
                            text = { Text("Перегенерировать", fontSize = 13.sp) },
                            onClick = { menuOpen = false; onRegenerate() }
                        )
                    }
                    if (!msg.streaming) {
                        DropdownMenuItem(
                            text = { Text(if (msg.fromUser) "Научить ответу" else "Научить правильному", fontSize = 13.sp) },
                            onClick = { menuOpen = false; onTeach() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Удалить", fontSize = 13.sp) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
            if (msg.modelTag != null) {
                Spacer(Modifier.size(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        msg.modelTag.lowercase(),
                        color = LumyColors.Dim,
                        fontSize = 9.sp
                    )
                    if (msg.stats != null) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "${msg.stats.generatedTokens} tok · ${"%.1f".format(msg.stats.tps)} t/s",
                            color = LumyColors.Dim,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InputBar(
    value: String,
    generating: Boolean,
    placeholder: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(LumyColors.Bg)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(LumyColors.Panel)
                .border(1.dp, LumyColors.Line, RoundedCornerShape(22.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (value.isEmpty()) {
                Text(placeholder, color = LumyColors.Dim, fontSize = 14.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = !generating,
                textStyle = TextStyle(
                    color = LumyColors.Text,
                    fontSize = 14.sp,
                    lineHeight = 18.sp
                ),
                cursorBrush = SolidColor(LumyColors.AccentEnd),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(22.dp))
                .then(
                    if (generating) Modifier.background(LumyColors.Panel)
                    else Modifier.background(LumyColors.AccentGradient)
                )
                .border(
                    1.dp,
                    if (generating) LumyColors.Line else Color.Transparent,
                    RoundedCornerShape(22.dp)
                )
                .clickable { if (generating) onStop() else onSend() },
            contentAlignment = Alignment.Center
        ) {
            if (generating) {
                Icon(LumyIcons.Stop, "Stop", tint = LumyColors.Text, modifier = Modifier.size(18.dp))
            } else {
                AnimatedSpark(
                    modifier = Modifier.size(20.dp),
                    tint = LumyColors.Bg,
                    active = false
                )
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576f)
    bytes >= 1024 -> "%.1f KB".format(bytes / 1024f)
    else -> "$bytes B"
}