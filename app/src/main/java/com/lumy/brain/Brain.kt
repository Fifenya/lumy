package com.lumy.brain

import android.content.Context
import com.lumy.data.ActiveModel
import com.lumy.data.Checkpoints
import com.lumy.data.ExtraSettings
import com.lumy.data.Settings
import com.lumy.nn.CheckpointInfo
import com.lumy.nn.GenEvent
import com.lumy.nn.GenStats
import com.lumy.nn.InferenceEngine
import com.lumy.nn.ModelStore
import com.lumy.nn.ProEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/**
 * Единая точка входа для чата в приложении и для API-запросов.
 *
 * Порядок ответа:
 *   1. агент (калькулятор, время, память, Википедия);
 *   2. выученная пара/факт из памяти — если вопрос достаточно похож;
 *   3. генерация нейросетью.
 *
 * Обучение:
 *   • знания  — learnKnowledge(): без маски, на всём тексте (Википедия, корпус).
 *   • диалог  — learnPairLocked(): с маской на токенах ответа, обучаем только
 *               предсказанию ответа Lumy, а не продолжению реплики пользователя.
 */
object Brain {

    private lateinit var app: Context
    private val lock = Mutex()
    private val bg = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var dirty = false
    @Volatile private var lastSave = 0L

    fun init(context: Context) {
        app = context.applicationContext
        MemoryStore.init(app)
        ProjectStore.init(app)
        PendingStore.init(app)
        RemoteStore.init(app)
    }

    // ─── ответ ─────────────────────────────────────────────────────

    fun canAnswerWithoutModel(text: String): Boolean =
        ExtraSettings.state.value.agentEnabled && Agent.matches(text) ||
                MemoryStore.bestPair(text, ExtraSettings.state.value.recallThreshold) != null

    fun chat(
        history: List<Pair<String, Boolean>>,
        projectId: String,
        learn: Boolean,
        allowAgent: Boolean
    ): Flow<GenEvent> = flow {
        val x = ExtraSettings.state.value
        val userText = history.lastOrNull { it.second }?.first.orEmpty().trim()
        val inChars = history.sumOf { it.first.length }
        val t0 = System.currentTimeMillis()
        val out = StringBuilder()
        var ok = true
        var note = "model"

        suspend fun finish(tag: String) {
            val ms = System.currentTimeMillis() - t0
            emit(GenEvent.Done(GenStats(inChars, out.length, out.length, ms, out.length * 1000f / max(1L, ms), "eos", tag, 0f)))
        }

        try {
            // 1. агент
            val agentRes = if (x.agentEnabled && allowAgent) Agent.tryHandle(userText, projectId, learn) else null
            if (agentRes != null) {
                note = "agent:" + agentRes.tool
                out.append(agentRes.text)
                emit(GenEvent.Chunk(agentRes.text))
                finish("agent")
                agentRes.learnText?.let { txt ->
                    // Если агент вернул пару (учи/запомни) — учим как диалог.
                    // Если знания (Википедия) — учим как knowledge.
                    val m = Regex("^Пользователь:\\s*(.+?)\\nLumy:\\s*(.+?)\\s*$", RegexOption.DOT_MATCHES_ALL).find(txt)
                    if (m != null) {
                        val q = m.groupValues[1].trim()
                        val a = m.groupValues[2].trim()
                        bg.launch { learnPairLocked(q, a, x.teachSteps) }
                    } else {
                        bg.launch { learnKnowledge(txt, x.teachSteps) }
                    }
                }
                return@flow
            }

            // 2. выученное
            val pair = MemoryStore.bestPair(userText, x.recallThreshold)
            if (pair != null) {
                note = "memory"
                out.append(pair.a)
                emit(GenEvent.Chunk(pair.a))
                finish("memory")
                return@flow
            }

            // 3. генерация
            val s = Settings.state.value
            val gen = if (s.activeModel == ActiveModel.Pro && ProEngine.isLoaded) {
                note = "pro"
                ProEngine.generate(ProEngine.buildChatPrompt(history), s.gen)
            } else {
                val maxPrompt = max(32, s.train.seqLen - s.gen.maxTokens)
                InferenceEngine.generateMicro(InferenceEngine.buildPrompt(history, maxPrompt), s.gen)
            }
            lock.withLock {
                gen.collect { ev ->
                    when (ev) {
                        is GenEvent.Chunk -> out.append(ev.text)
                        is GenEvent.Error -> ok = false
                        else -> {}
                    }
                    emit(ev)
                }
            }

            // 4. эпизодическая память: сохраняем ВСЕГДА (для поиска/истории).
            //    В обучение не идёт.
            if (userText.isNotBlank()) {
                MemoryStore.add(MemKind.USER, userText, "", projectId)
                MemoryStore.compact(x.hotLimit)
            }

            // 5. онлайн-обучение диалогу — только если включено.
            //    Учимся на паре (вопрос → ответ Lumy), с маской лосса.
            //    Фильтр от вырождения: слишком короткие/битые ответы пропускаем.
            if (learn && x.learnOnline && ok && userText.isNotBlank()) {
                val reply = out.toString().trim()
                if (reply.length in 4..400 && !reply.contains("Ошибка", ignoreCase = true)) {
                    MemoryStore.add(MemKind.PAIR, userText, reply, "auto:$projectId")
                    bg.launch { learnPairLocked(userText, reply, x.learnSteps) }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            ok = false
            note = e.message ?: "error"
            emit(GenEvent.Error(note))
        } finally {
            ProjectStore.record(projectId, ok, System.currentTimeMillis() - t0, inChars, out.length, note)
        }
    }

    // ─── обучение ──────────────────────────────────────────────────

    /** Явное обучение диалогу: пользователь показывает правильный ответ. */
    suspend fun teach(q: String, a: String, source: String) {
        val x = ExtraSettings.state.value
        MemoryStore.add(MemKind.PAIR, q, a, source)
        learnPairLocked(q, a, x.teachSteps)
    }

    /** Факт «запомни …» — обучаем как диалоговую пару. */
    suspend fun remember(fact: String, source: String) {
        val x = ExtraSettings.state.value
        MemoryStore.add(MemKind.FACT, fact, fact, source)
        learnPairLocked("запомни $fact", "Запомнила: $fact", x.teachSteps)
    }

    /** Пополнение знаний (Википедия, выдержки): без маски, без EOS. */
    private suspend fun learnKnowledge(text: String, steps: Int) {
        val x = ExtraSettings.state.value
        lock.withLock {
            withContext(Dispatchers.Default) {
                val loss = InferenceEngine.learnOn(text, steps, x.learnLr, eos = false)
                if (loss != null) {
                    dirty = true
                    saveLiveIfDue(force = false)
                }
            }
        }
    }

    /** Обучение диалогу: пара (вопрос → ответ), маска на токенах ответа. */
    private suspend fun learnPairLocked(prompt: String, answer: String, steps: Int) {
        val x = ExtraSettings.state.value
        lock.withLock {
            withContext(Dispatchers.Default) {
                val loss = InferenceEngine.learnOnSft(prompt, answer, steps, x.learnLr)
                if (loss != null) {
                    dirty = true
                    saveLiveIfDue(force = false)
                }
            }
        }
    }

    private fun liveFiles(): Pair<File, File> {
        val dir = Checkpoints.locate(app, Checkpoints.TYPE_LLM).dir
        return File(dir, "lumy_live.bin") to File(dir, "lumy_live.vocab")
    }

    /** Вызывать под lock. */
    private fun saveLiveIfDue(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!dirty || (!force && now - lastSave < 30_000)) return
        val (bin, vocab) = liveFiles()
        if (InferenceEngine.saveLive(bin, vocab)) {
            dirty = false
            lastSave = now
        }
    }

    fun flush() {
        bg.launch { lock.withLock { saveLiveIfDue(force = true) } }
    }

    /**
     * «Забыть по-настоящему»: берём исходную модель (не «живую») и заново
     * обучаем на том, что осталось в памяти.
     *   PAIR/FACT → диалог (masked-loss)
     *   NOTE      → знания (без маски)
     */
    suspend fun rebuild(onProgress: (Float) -> Unit): Result<Int> = lock.withLock {
        withContext(Dispatchers.Default) {
            runCatching {
                val base = ModelStore.list(app)
                    .filter { !it.binFile.name.startsWith("lumy_live") && !it.binFile.name.contains(".best") && it.hasVocab }
                    .firstOrNull()
                    ?: ModelStore.list(app).firstOrNull { !it.binFile.name.startsWith("lumy_live") && it.hasVocab }
                    ?: error("нет исходной модели: сначала обучи её в панели обучения")
                InferenceEngine.loadMicro(base).getOrThrow()
                val x = ExtraSettings.state.value
                val items = MemoryStore.replayItems(x.learnSteps, x.teachSteps)
                items.forEachIndexed { i, item ->
                    when (item) {
                        is MemoryStore.ReplayItem.Pair ->
                            InferenceEngine.learnOnSft(item.q, item.a, item.steps, x.learnLr)
                        is MemoryStore.ReplayItem.Text ->
                            InferenceEngine.learnOn(item.text, item.steps, x.learnLr, eos = false)
                    }
                    onProgress((i + 1f) / items.size)
                }
                dirty = true
                saveLiveIfDue(force = true)
                items.size
            }
        }
    }

    // ─── файл .lumy ────────────────────────────────────────────────

    suspend fun exportLumy(out: java.io.OutputStream): Result<String> = lock.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                saveLiveIfDue(force = true)
                LumyFile.write(out, ExtraSettings.state.value.modelName, app.cacheDir)
            }
        }
    }

    suspend fun importLumy(bytes: ByteArray): Result<String> = lock.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                val (bin, vocab) = liveFiles()
                val info = LumyFile.read(bytes, bin, vocab)
                val ckpt = CheckpointInfo(
                    binFile = bin, vocabFile = vocab, name = bin.nameWithoutExtension,
                    version = "", paramsLabel = "", sizeBytes = bin.length(),
                    modifiedMs = bin.lastModified(), usingFallback = false
                )
                InferenceEngine.loadMicro(ckpt).getOrThrow()
                dirty = false
                info
            }
        }
    }

    fun exportFolderFile(name: String, params: Int): File {
        val dir = Checkpoints.locate(app, Checkpoints.TYPE_EXPORT).dir
        return File(dir, LumyFile.fileName(name, params))
    }
}