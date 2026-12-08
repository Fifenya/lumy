package com.lumy.data

import android.content.Context
import java.io.File

/**
 * Постоянное место хранения — в корне памяти устройства:
 *
 *   /storage/emulated/0/Lumy models/Models/   — чекпойнты (.bin/.vocab/.log.txt), «живая» модель lumy_live.*
 *   /storage/emulated/0/Lumy models/Models/Export/ — экспорт в файлы .lumy
 *   /storage/emulated/0/Lumy models/Corpus/   — тексты для обучения (.txt)
 *
 * Если нет доступа «ко всем файлам», всё лежит в служебной папке приложения
 * Android/data/com.lumy/files/Lumy models/ с теми же подпапками.
 * Старые папки (Projects/Lumy models/LLM и т.п.) переносятся автоматически: migrateLegacy().
 */
object Checkpoints {

    const val TYPE_LLM = "LLM"
    const val TYPE_RNN = "RNN"
    const val TYPE_CORPUS = "Corpus"
    const val TYPE_EXPORT = "LUMY"

    /** Корень общего хранилища. Закреплён: не зависит от настроек и версии. */
    const val ROOT = "/storage/emulated/0/Lumy models"

    private const val LEGACY_ROOT = "/storage/emulated/0/Projects/Lumy models"

    /** Тип → подпапка внутри «Lumy models». */
    fun folderFor(type: String): String = when (type) {
        TYPE_LLM -> "Models"
        TYPE_RNN -> "Models/RNN"
        TYPE_EXPORT -> "Models/Export"
        TYPE_CORPUS -> "Corpus"
        else -> type
    }

    fun primaryDir(type: String): File = File(ROOT, folderFor(type))

    fun fallbackRoot(context: Context): File =
        context.getExternalFilesDir(null)?.let { File(it, "Lumy models") }
            ?: File(context.filesDir, "Lumy models")

    fun fallbackDir(context: Context, type: String): File = File(fallbackRoot(context), folderFor(type))

    data class Location(
        val dir: File,
        val usingFallback: Boolean,
        val type: String
    )

    fun locate(context: Context, type: String): Location {
        val primary = primaryDir(type)
        if (Permissions.hasFileAccess(context)) {
            if (!primary.exists()) runCatching { primary.mkdirs() }
            if (primary.exists() && primary.canWrite()) {
                return Location(primary, usingFallback = false, type = type)
            }
        }
        val fallback = fallbackDir(context, type)
        if (!fallback.exists()) runCatching { fallback.mkdirs() }
        return Location(fallback, usingFallback = true, type = type)
    }

    /**
     * Переносит файлы из прежних расположений в новые (ничего не перезаписывает).
     * Безопасно вызывать сколько угодно раз. Возвращает число перенесённых файлов.
     */
    @Synchronized
    fun migrateLegacy(context: Context): Int {
        var moved = 0
        val types = listOf(TYPE_LLM, TYPE_RNN, TYPE_CORPUS, TYPE_EXPORT)
        // прежние имена подпапок: LLM, RNN, Corpus, LUMY
        fun move(oldDir: File, newDir: File) {
            if (!oldDir.isDirectory || oldDir.absolutePath == newDir.absolutePath) return
            oldDir.walkTopDown().filter { it.isFile }.forEach { f ->
                val target = File(newDir, f.relativeTo(oldDir).path)
                if (target.exists()) return@forEach
                runCatching {
                    target.parentFile?.mkdirs()
                    if (!f.renameTo(target)) { f.copyTo(target); f.delete() }
                    moved++
                }
            }
        }
        if (Permissions.hasFileAccess(context)) {
            for (t in types) move(File(LEGACY_ROOT, t), primaryDir(t))
        }
        for (t in types) move(File(fallbackRoot(context), t), fallbackDir(context, t))
        return moved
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