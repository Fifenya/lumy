package com.lumy.nn

import android.util.Log

/**
 * JNI-мост к llama.cpp. Работает только если в APK собран
 * liblumy_llama.so для arm64-v8a. Пока библиотеки нет — методы
 * возвращают null/false и Pro-режим честно говорит «недоступно».
 *
 * Сборка .so (в Termux или на CI):
 *   git clone https://github.com/ggerganov/llama.cpp
 *   cd llama.cpp && mkdir build-android && cd build-android
 *   cmake .. -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake \
 *            -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 \
 *            -DLLAMA_BUILD_TESTS=OFF -DLLAMA_BUILD_EXAMPLES=OFF \
 *            -DBUILD_SHARED_LIBS=ON
 *   make -j8
 *   # libllama.so + libggml.so + свои обёртки → в jniLibs/arm64-v8a/
 */
object LlamaBridge {

    private const val TAG = "LumyLlama"
    private const val LIB_NAME = "lumy_llama"

    @Volatile private var loaded = false
    @Volatile private var loadError: String? = null

    val isAvailable: Boolean get() = loaded
    val errorMessage: String? get() = loadError

    /**
     * Пробует загрузить нативную библиотеку. Возвращает true при успехе.
     * Можно вызывать многократно — повторно не грузит.
     */
    fun ensureLoaded(): Boolean {
        if (loaded) return true
        if (loadError != null) return false
        return try {
            System.loadLibrary(LIB_NAME)
            loaded = true
            Log.i(TAG, "liblumy_llama загружена")
            true
        } catch (t: Throwable) {
            loadError = "библиотека $LIB_NAME не собрана: ${t.message}"
            Log.w(TAG, loadError!!)
            false
        }
    }

    // ─── Нативный API ───────────────────────────────────────────
    // Все методы возвращают безопасные значения, если .so нет.

    /** Загрузить GGUF. Возвращает handle (0 — ошибка). */
    external fun nativeLoad(
        path: String,
        contextSize: Int,
        gpuLayers: Int,
        threads: Int
    ): Long

    /** Выгрузить модель. */
    external fun nativeFree(handle: Long)

    /**
     * Сгенерировать продолжение. Возвращает готовый текст или null.
     * Стриминг пока не реализован — Pro отдаёт ответ одним куском.
     */
    external fun nativeGenerate(
        handle: Long,
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topK: Int,
        topP: Float,
        repeatPenalty: Float,
        seed: Long
    ): String?

    /** Версия llama.cpp, вшитая в .so. */
    external fun nativeVersion(): String

    // ─── Безопасные обёртки ─────────────────────────────────────

    fun load(
        path: String,
        contextSize: Int = 2048,
        gpuLayers: Int = 0,
        threads: Int = 0
    ): Long {
        if (!ensureLoaded()) return 0L
        return runCatching {
            nativeLoad(path, contextSize, gpuLayers, threads)
        }.getOrElse {
            Log.e(TAG, "nativeLoad упал", it)
            0L
        }
    }

    fun free(handle: Long) {
        if (!loaded || handle == 0L) return
        runCatching { nativeFree(handle) }
    }

    fun generate(
        handle: Long,
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topK: Int,
        topP: Float = 0.95f,
        repeatPenalty: Float = 1.1f,
        seed: Long = -1L
    ): String? {
        if (!loaded || handle == 0L) return null
        return runCatching {
            nativeGenerate(handle, prompt, maxTokens, temperature, topK, topP, repeatPenalty, seed)
        }.getOrElse {
            Log.e(TAG, "nativeGenerate упал", it)
            null
        }
    }

    fun version(): String {
        if (!ensureLoaded()) return "не собрана"
        return runCatching { nativeVersion() }.getOrDefault("?")
    }
}