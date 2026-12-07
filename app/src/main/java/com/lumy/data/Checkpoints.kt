package com.lumy.data

import android.content.Context
import java.io.File

/**
 * Пути для чекпойнтов, логов и пользовательского корпуса.
 *
 * Приоритет 1: /storage/emulated/0/Projects/Lumy models/{type}/
 * Приоритет 2 (если нет MANAGE_EXTERNAL_STORAGE): {getExternalFilesDir}/Lumy models/{type}/
 *
 * Типы: LLM (LumyMicro/LumyPro), RNN (задел), Corpus (пользовательский корпус).
 */
object Checkpoints {

    const val TYPE_LLM = "LLM"
    const val TYPE_RNN = "RNN"
    const val TYPE_CORPUS = "Corpus"

    private const val PRIMARY_BASE = "/storage/emulated/0/Projects/Lumy models"

    data class Location(
        val dir: File,
        val usingFallback: Boolean,
        val type: String
    )

    fun locate(context: Context, type: String): Location {
        val primary = File(PRIMARY_BASE, type)
        if (Permissions.hasFileAccess(context)) {
            if (!primary.exists()) runCatching { primary.mkdirs() }
            if (primary.exists() && primary.canWrite()) {
                return Location(primary, usingFallback = false, type = type)
            }
        }

        val fbRoot = context.getExternalFilesDir(null)
            ?.let { File(it, "Lumy models") }
            ?: File(context.filesDir, "Lumy models")
        val fallback = File(fbRoot, type)
        if (!fallback.exists()) runCatching { fallback.mkdirs() }
        return Location(fallback, usingFallback = true, type = type)
    }

    /** Путь к .bin-файлу модели. */
    fun fileFor(
        context: Context,
        type: String,
        version: String,
        paramCount: Int
    ): File {
        val loc = locate(context, type)
        val p = when {
            paramCount >= 1_000_000 -> "${paramCount / 1_000_000}M"
            paramCount >= 1_000 -> "${paramCount / 1_000}k"
            else -> "$paramCount"
        }
        return File(loc.dir, "lumy${version}_${p}.bin")
    }

    /** Путь к .log.txt для конкретного чекпойнта. */
    fun logFileFor(binFile: File): File =
        File(binFile.parentFile, binFile.nameWithoutExtension + ".log.txt")
}