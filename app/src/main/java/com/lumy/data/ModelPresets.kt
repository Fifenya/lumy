package com.lumy.data

/**
 * Пресеты архитектуры LumyMicro.
 *
 * Все ограничены чистым Kotlin/JVM. Практический потолок для телефона —
 * ~10M параметров. Выше начинаются проблемы с памятью и скоростью.
 *
 * Большие модели (сотни миллионов и миллиарды параметров) работают
 * только через LumyPro (llama.cpp + GGUF), см. LlamaBridge.
 */
enum class ModelPreset(
    val label: String,
    val shortLabel: String,
    val description: String,
    val dModel: Int,
    val nHeads: Int,
    val nLayers: Int,
    val seqLen: Int,
    val learningRate: Float,
    val saveEvery: Int,
    val estimatedParams: Long,
    val memoryMb: Int,
    val warning: String? = null
) {
    Nano(
        label = "Nano · ~35k",
        shortLabel = "Nano",
        description = "Самый маленький. Мгновенно обучается, но говорит плохо.",
        dModel = 32, nHeads = 2, nLayers = 2, seqLen = 64,
        learningRate = 3e-4f, saveEvery = 500,
        estimatedParams = 35_000, memoryMb = 1
    ),
    Micro(
        label = "Micro · ~200k",
        shortLabel = "Micro",
        description = "Баланс скорости и качества. Хорош для демо.",
        dModel = 96, nHeads = 4, nLayers = 3, seqLen = 96,
        learningRate = 2e-4f, saveEvery = 500,
        estimatedParams = 210_000, memoryMb = 3
    ),
    Small(
        label = "Small · ~1.5M",
        shortLabel = "Small",
        description = "Заметно связнее. Уже говорит фразами.",
        dModel = 192, nHeads = 6, nLayers = 4, seqLen = 128,
        learningRate = 1.5e-4f, saveEvery = 1000,
        estimatedParams = 1_500_000, memoryMb = 12
    ),
    Medium(
        label = "Medium · ~8M",
        shortLabel = "Medium",
        description = "Хороший русский на простых темах. Учится ночь.",
        dModel = 384, nHeads = 8, nLayers = 6, seqLen = 192,
        learningRate = 1e-4f, saveEvery = 2000,
        estimatedParams = 8_200_000, memoryMb = 60,
        warning = "Обучение займёт больше суток на среднем телефоне."
    ),
    Large(
        label = "Large · ~32M",
        shortLabel = "Large",
        description = "Потолок для чистого Kotlin. Учится несколько дней.",
        dModel = 576, nHeads = 9, nLayers = 8, seqLen = 256,
        learningRate = 8e-5f, saveEvery = 3000,
        estimatedParams = 32_000_000, memoryMb = 220,
        warning = "Не для слабых телефонов. Может упасть по памяти."
    ),
    Custom(
        label = "Custom",
        shortLabel = "Custom",
        description = "Ручная настройка. Осторожно с памятью.",
        dModel = 192, nHeads = 6, nLayers = 4, seqLen = 128,
        learningRate = 1.5e-4f, saveEvery = 1000,
        estimatedParams = 0, memoryMb = 0
    );

    companion object {
        /** Оценка параметров для произвольной конфигурации. */
        fun estimateParams(vocabSize: Int, dModel: Int, nLayers: Int): Long {
            val emb = vocabSize.toLong() * dModel
            val pos = 512L * dModel
            val perBlock = 4L * dModel * dModel + 4L * dModel +
                    2L * dModel * (4L * dModel) + 5L * dModel +
                    4L * dModel
            val head = dModel.toLong() * vocabSize
            val ln = 2L * dModel
            return emb + pos + perBlock * nLayers + head + ln
        }

        /** Оценка памяти под веса + градиенты + Adam-моменты (в МБ, float32). */
        fun estimateMemoryMb(params: Long): Int {
            // weights + grads + m + v = 4 * params * 4 байта
            val bytes = params * 16L
            return (bytes / (1024L * 1024L)).toInt()
        }

        fun findBest(dModel: Int, nHeads: Int, nLayers: Int): ModelPreset {
            return entries.firstOrNull {
                it.dModel == dModel && it.nHeads == nHeads && it.nLayers == nLayers
            } ?: Custom
        }
    }
}

/**
 * Расширенный пресет — включает всё, что нужно для конфигурации архитектуры
 * на больших значениях. Верхние границы подняты радикально, но UI обязан
 * предупреждать пользователя о памяти.
 */
object ArchitectureLimits {
    const val MIN_D_MODEL = 16
    const val MAX_D_MODEL = 2048

    const val MIN_HEADS = 1
    const val MAX_HEADS = 32

    const val MIN_LAYERS = 1
    const val MAX_LAYERS = 48

    const val MIN_SEQ_LEN = 32
    const val MAX_SEQ_LEN = 4096

    /** Порог, после которого показываем красное предупреждение. */
    const val MEMORY_WARNING_MB = 512
}