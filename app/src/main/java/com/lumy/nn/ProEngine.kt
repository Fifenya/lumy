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

/**
 * Движок LumyPro — обёртка над llama.cpp через LlamaBridge.
 *
 * Отличия от InferenceEngine (Micro):
 *  - модель не обучается на телефоне, только inference
 *  - работает с GGUF-файлами (Q4, Q5, Q8)
 *  - стриминга нет: ответ возвращается одним куском
 *  - можно грузить модели до 7B (в Q4)
 */
object ProEngine {

    private const val TAG = "LumyPro"

    private val mutex = Mutex()
    @Volatile private var handle: Long = 0L
    @Volatile private var modelPath: String? = null
    @Volatile private var modelName: String = ""
    @Volatile private var contextSize: Int = 2048

    val isLoaded: Boolean get() = handle != 0L
    val currentPath: String? get() = modelPath
    val currentName: String get() = modelName
    val currentContextSize: Int get() = contextSize
    val isRuntimeAvailable: Boolean get() = LlamaBridge.ensureLoaded()

    /** Загрузить GGUF-модель. */
    suspend fun load(
        file: File,
        contextSize: Int = 2048,
        gpuLayers: Int = 0,
        threads: Int = 0
    ): Result<Unit> = mutex.withLock {
        try {
            if (!LlamaBridge.ensureLoaded()) {
                throw IllegalStateException(
                    LlamaBridge.errorMessage ?: "нативная библиотека не собрана"
                )
            }
            require(file.exists()) { "файл не найден: ${file.absolutePath}" }
            require(file.name.endsWith(".gguf", ignoreCase = true)) {
                "нужен .gguf, а не ${file.name}"
            }

            // Выгружаем старую модель, если была
            if (handle != 0L) {
                LlamaBridge.free(handle)
                handle = 0L
            }

            val h = LlamaBridge.load(
                path = file.absolutePath,
                contextSize = contextSize,
                gpuLayers = gpuLayers,
                threads = threads
            )
            if (h == 0L) throw IllegalStateException("llama.cpp не смог загрузить модель")

            handle = h
            modelPath = file.absolutePath
            modelName = file.nameWithoutExtension
            this.contextSize = contextSize
            Log.i(TAG, "Pro загружена: $modelName (ctx=$contextSize, gpu=$gpuLayers)")
            Result.success(Unit)
        } catch (t: Throwable) {
            handle = 0L; modelPath = null
            Log.e(TAG, "load failed", t)
            Result.failure(t)
        }
    }

    suspend fun unload() = mutex.withLock {
        if (handle != 0L) {
            LlamaBridge.free(handle)
            handle = 0L
        }
        modelPath = null
        modelName = ""
    }

    /**
     * Собирает промпт из истории в формате ChatML — так работают
     * большинство instruct-моделей (Qwen, TinyLlama-chat и т.п.).
     */
    fun buildChatPrompt(history: List<Pair<String, Boolean>>): String {
        val sb = StringBuilder()
        for ((text, fromUser) in history) {
            if (fromUser) {
                sb.append("<|im_start|>user\n").append(text.trim()).append("<|im_end|>\n")
            } else {
                sb.append("<|im_start|>assistant\n").append(text.trim()).append("<|im_end|>\n")
            }
        }
        sb.append("<|im_start|>assistant\n")
        return sb.toString()
    }

    /**
     * Генерирует ответ одним куском. Стриминг не поддерживается —
     * эмулируем чанком, чтобы UI не отличал.
     */
    fun generate(
        prompt: String,
        settings: GenSettings,
        seed: Long = System.nanoTime()
    ): Flow<GenEvent> = flow {
        val h = handle
        if (h == 0L) {
            emit(GenEvent.Error("Pro не загружена"))
            return@flow
        }

        val t0 = System.currentTimeMillis()
        val text = LlamaBridge.generate(
            handle = h,
            prompt = prompt,
            maxTokens = settings.maxTokens,
            temperature = settings.temperature,
            topK = settings.topK,
            topP = 0.95f,
            repeatPenalty = settings.repetitionPenalty,
            seed = seed
        )

        if (text == null) {
            emit(GenEvent.Error("llama.cpp вернул null"))
            return@flow
        }

        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            emit(GenEvent.Error("пустой ответ"))
            return@flow
        }

        // Эмулируем чанк — обрезаем по 32 символа для визуального потока
        var i = 0
        while (i < trimmed.length) {
            val end = (i + 32).coerceAtMost(trimmed.length)
            emit(GenEvent.Chunk(trimmed.substring(i, end)))
            i = end
        }

        val elapsed = (System.currentTimeMillis() - t0).coerceAtLeast(1)
        val approxTokens = trimmed.length / 4
        emit(
            GenEvent.Done(
                GenStats(
                    promptChars = prompt.length,
                    generatedChars = trimmed.length,
                    generatedTokens = approxTokens,
                    elapsedMs = elapsed,
                    tps = approxTokens * 1000f / elapsed,
                    stopReason = "max-tokens",
                    modelTag = "pro",
                    temperature = settings.temperature
                )
            )
        )
        Log.i(TAG, "gen done: ${trimmed.length} симв за ${elapsed}ms")
    }.flowOn(Dispatchers.Default)
}