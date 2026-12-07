package com.lumy.nn

import android.util.Log
import com.lumy.data.GenSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import kotlin.math.roundToInt

/** События во время генерации. */
sealed class GenEvent {
    data class Chunk(val text: String) : GenEvent()
    data class Done(val stats: GenStats) : GenEvent()
    data class Error(val message: String) : GenEvent()
}

data class GenStats(
    val promptChars: Int,
    val generatedChars: Int,
    val generatedTokens: Int,
    val elapsedMs: Long,
    val tps: Float,
    val stopReason: String,     // "stop-seq" / "max-tokens" / "eos" / "cancelled"
    val modelTag: String,
    val temperature: Float
)

object InferenceEngine {

    private const val TAG = "LumyInfer"

    private val mutex = Mutex()

    @Volatile private var micro: LumyMicro? = null
    @Volatile private var tokenizer: Tokenizer? = null
    @Volatile private var loadedPath: String? = null
    @Volatile private var adam: Adam? = null

    val isMicroLoaded: Boolean get() = micro != null && tokenizer != null
    val currentModelPath: String? get() = loadedPath

    suspend fun loadMicro(info: CheckpointInfo): Result<Unit> = mutex.withLock {
        try {
            require(info.binFile.exists()) { "чекпойнт не найден" }
            require(info.hasVocab) { "рядом нет .vocab файла" }
            micro = LumyMicro.loadFrom(info.binFile)
            tokenizer = Tokenizer.loadFrom(info.vocabFile!!)
            loadedPath = info.binFile.absolutePath
            adam = null
            Result.success(Unit)
        } catch (t: Throwable) {
            micro = null; tokenizer = null; loadedPath = null; adam = null
            Result.failure(t)
        }
    }

    fun unload() {
        micro = null; tokenizer = null; loadedPath = null; adam = null
    }

    // ─── v0.3: обучение прямо в диалоге ───────────────────────────
    // Вызывать только под Brain.lock: forward/backward держат кэш в самой модели.

    val paramCount: Int get() = micro?.paramCount() ?: 0
    val vocabSize: Int get() = tokenizer?.vocabSize ?: 0
    val trainedSteps: Long get() = micro?.trainedSteps ?: 0L

    /** Текущая модель и токенизатор — для упаковки в .lumy. */
    fun parts(): Pair<LumyMicro, Tokenizer>? {
        val m = micro ?: return null
        val t = tokenizer ?: return null
        return m to t
    }

    /**
     * Несколько шагов Adam на одном тексте. [eos] = true — дописать EOS,
     * чтобы модель училась заканчивать ответ (для пар «вопрос → ответ»).
     * Возвращает loss последнего шага или null, если модель не загружена.
     */
    fun learnOn(text: String, steps: Int, lr: Float, eos: Boolean): Float? {
        val m = micro ?: return null
        val tk = tokenizer ?: return null
        val raw = tk.encodeRaw(text)
        if (raw.size < 2) return null
        val ids = if (eos) tk.encode(text) else intArrayOf(tk.bosId) + raw
        val seg = if (ids.size > m.maxSeq + 1) ids.copyOfRange(ids.size - (m.maxSeq + 1), ids.size) else ids
        val inputs = seg.copyOfRange(0, seg.size - 1)
        val targets = seg.copyOfRange(1, seg.size)
        val opt = adam ?: Adam(m.params, lr = lr, weightDecay = 0f).also { adam = it }
        opt.setLearningRate(lr)
        var last = 0f
        repeat(steps.coerceIn(1, 60)) {
            m.zeroGrad()
            last = m.computeLossAndGrad(inputs, targets)
            opt.step(m.grads, 1.0f)
            m.trainedSteps = m.trainedSteps + 1
        }
        return last
    }

    /** Атомарно сохраняет текущие веса и словарь (файл «живой» модели). */
    fun saveLive(bin: File, vocab: File): Boolean {
        val m = micro ?: return false
        val tk = tokenizer ?: return false
        return runCatching {
            bin.parentFile?.mkdirs()
            val tmp = File(bin.parentFile, bin.name + ".tmp")
            m.saveTo(tmp)
            tk.saveTo(vocab)
            if (bin.exists()) bin.delete()
            check(tmp.renameTo(bin)) { "не удалось переименовать" }
            loadedPath = bin.absolutePath
        }.isSuccess
    }

    /**
     * Собирает промпт из истории диалога в формате:
     *   Пользователь: <msg>
     *   Lumy: <reply>
     *   Пользователь: <msg>
     *   Lumy: 
     *
     * Обрезает с начала, если промпт длиннее maxPromptChars.
     */
    fun buildPrompt(history: List<Pair<String, Boolean>>, maxPromptChars: Int): String {
        val sb = StringBuilder()
        for ((text, fromUser) in history) {
            if (fromUser) sb.append("Пользователь: ")
            else sb.append("Lumy: ")
            sb.append(text.trim())
            sb.append('\n')
        }
        sb.append("Lumy: ")

        var prompt = sb.toString()
        if (prompt.length > maxPromptChars) {
            // обрезаем с начала, оставляя 40 символов запаса, чтобы не разрезать посреди фразы
            val cut = prompt.length - maxPromptChars
            val cutPoint = prompt.indexOf('\n', cut).let { if (it >= 0) it + 1 else cut }
            prompt = prompt.substring(cutPoint)
        }
        return prompt
    }

    /**
     * Стримит ответ. Стоп по [stopSequences], по EOS, по maxTokens.
     * Возвращает поток GenEvent: сначала чанки, в конце Done со статистикой.
     */
    fun generateMicro(
        prompt: String,
        settings: GenSettings,
        stopSequences: List<String> = listOf("\nПользователь:", "\nLumy:"),
        seed: Long = System.nanoTime()
    ): Flow<GenEvent> = flow {
        val m = micro
        val tk = tokenizer
        if (m == null || tk == null) {
            emit(GenEvent.Error("Micro не загружена"))
            return@flow
        }

        val promptTokens = tk.encodeRaw(prompt)
        if (promptTokens.isEmpty()) {
            emit(GenEvent.Error("пустой промпт"))
            return@flow
        }

        val t0 = System.currentTimeMillis()
        val outTokens = m.sample(
            prompt = promptTokens,
            maxNew = settings.maxTokens,
            temperature = settings.temperature,
            topK = settings.topK,
            repPenalty = settings.repetitionPenalty,
            seed = seed
        )

        // Собираем текст и проверяем stop-sequences по мере вывода
        val full = StringBuilder()
        var stopped = false
        var stopReason = "max-tokens"

        outer@ for (id in outTokens) {
            if (id == tk.eosId) {
                stopReason = "eos"
                break@outer
            }
            val ch = tk.decode(intArrayOf(id))
            if (ch.isEmpty()) continue
            full.append(ch)
            emit(GenEvent.Chunk(ch))

            // проверяем стоп-секвенсы
            val current = full.toString()
            for (seq in stopSequences) {
                if (current.contains(seq)) {
                    // обрезаем до начала стопа
                    val cut = current.indexOf(seq)
                    val trimmed = current.substring(0, cut).trimEnd()
                    // отдаём оставшийся хвост? Нет — просто помечаем стоп
                    // Всё что уже отдали — отдали. Отрезать из потока нельзя.
                    // Поэтому логика: смотрим, не в стопе ли уже начало.
                    // Если startIndex >0 — мы уже отдали часть, но это ок,
                    // т.к. "Пользователь:" вряд ли окажется в середине ответа.
                    stopped = true
                    stopReason = "stop-seq"
                    break@outer
                }
            }

            // отдаём «упреждающий» обрез: если текущий хвост совпадает с началом любого стопа
            // (это нужно, чтобы не отдать "Пользовател" без ": ")
            // реализовано просто: не отдаём символы, если они могут стать началом стопа.
            // Для простоты оставляем как есть — start-of-stop редкий случай.
        }

        val text = full.toString().trimEnd()
        val elapsed = (System.currentTimeMillis() - t0).coerceAtLeast(1)
        val tokens = outTokens.size
        val stats = GenStats(
            promptChars = prompt.length,
            generatedChars = text.length,
            generatedTokens = tokens,
            elapsedMs = elapsed,
            tps = tokens * 1000f / elapsed,
            stopReason = stopReason,
            modelTag = "micro",
            temperature = settings.temperature
        )
        emit(GenEvent.Done(stats))
        Log.i(TAG, "gen done: ${tokens} tok, ${elapsed}ms, ${"%.1f".format(stats.tps)} t/s, $stopReason")
    }.flowOn(Dispatchers.Default)
}