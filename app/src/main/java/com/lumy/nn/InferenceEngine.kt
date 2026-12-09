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
import kotlin.math.min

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
    val stopReason: String,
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

    val paramCount: Int get() = micro?.paramCount() ?: 0
    val vocabSize: Int get() = tokenizer?.vocabSize ?: 0
    val trainedSteps: Long get() = micro?.trainedSteps ?: 0L

    fun parts(): Pair<LumyMicro, Tokenizer>? {
        val m = micro ?: return null
        val t = tokenizer ?: return null
        return m to t
    }

    // ─── ОБУЧЕНИЕ: ЗНАНИЯ (Википедия, корпус) ─────────────────────
    // Без маски, на всём тексте. EOS добавляем только если текст — цельный
    // «ответ» (для знаний обычно не нужен, eos=false).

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

    // ─── ОБУЧЕНИЕ: ДИАЛОГ (SFT, Пользователь:/Lumy:) ──────────────
    /**
     * SFT-шаг на паре «вопрос → ответ» с маской лосса.
     *
     * Строит последовательность:  [BOS] + promptIds + answerIds + [EOS]
     * Маска = 0 на токенах промпта (BOS + "Пользователь: …\nLumy: "),
     * маска = 1 на токенах ответа и EOS.
     *
     * Так модель учится отвечать, а не продолжать реплику пользователя.
     */
    fun learnOnSft(prompt: String, answer: String, steps: Int, lr: Float): Float? {
        val m = micro ?: return null
        val tk = tokenizer ?: return null
        if (prompt.isBlank() || answer.isBlank()) return null

        // Собираем полную последовательность и запоминаем, где начинается ответ
        val promptStr = "Пользователь: $prompt\nLumy: "
        val answerStr = "$answer"
        val promptIds = tk.encodeRaw(promptStr)
        val answerIds = tk.encodeRaw(answerStr)

        val full = IntArray(1 + promptIds.size + answerIds.size + 1)
        full[0] = tk.bosId
        System.arraycopy(promptIds, 0, full, 1, promptIds.size)
        System.arraycopy(answerIds, 0, full, 1 + promptIds.size, answerIds.size)
        full[full.size - 1] = tk.eosId

        // targets[j] = full[j + 1]. Первый таргет, относящийся к ответу:
        // targets[promptIds.size] = full[promptIds.size + 1] = первый символ ответа.
        val answerStartTarget = promptIds.size
        val totalTargets = full.size - 1
        val window = min(totalTargets, m.maxSeq)
        if (window <= 0) return null
        val start = totalTargets - window

        val inputs = IntArray(window) { full[start + it] }
        val targets = IntArray(window) { full[start + it + 1] }
        val mask = FloatArray(window) { j -> if (start + j >= answerStartTarget) 1f else 0f }

        var anyAnswer = false
        for (v in mask) if (v > 0f) { anyAnswer = true; break }
        if (!anyAnswer) return null

        val opt = adam ?: Adam(m.params, lr = lr, weightDecay = 0f).also { adam = it }
        opt.setLearningRate(lr)
        var last = 0f
        repeat(steps.coerceIn(1, 60)) {
            m.zeroGrad()
            last = m.computeLossAndGradMasked(inputs, targets, mask)
            opt.step(m.grads, 1.0f)
            m.trainedSteps = m.trainedSteps + 1
        }
        return last
    }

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
            val cut = prompt.length - maxPromptChars
            val cutPoint = prompt.indexOf('\n', cut).let { if (it >= 0) it + 1 else cut }
            prompt = prompt.substring(cutPoint)
        }
        return prompt
    }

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

        val full = StringBuilder()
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

            val current = full.toString()
            for (seq in stopSequences) {
                if (current.contains(seq)) {
                    stopReason = "stop-seq"
                    break@outer
                }
            }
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