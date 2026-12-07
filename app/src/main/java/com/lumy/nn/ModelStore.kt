package com.lumy.nn

import android.content.Context
import com.lumy.data.Checkpoints
import java.io.File

data class CheckpointInfo(
    val binFile: File,
    val vocabFile: File?,
    val name: String,
    val version: String,
    val paramsLabel: String,
    val sizeBytes: Long,
    val modifiedMs: Long,
    val usingFallback: Boolean
) {
    val hasVocab: Boolean get() = vocabFile != null && vocabFile.exists()
}

object ModelStore {

    /**
     * Сканирует папку типа LLM.
     * Сначала primary, если там пусто — fallback.
     */
    fun list(context: Context, type: String = Checkpoints.TYPE_LLM): List<CheckpointInfo> {
        val primary = File("/storage/emulated/0/Projects/Lumy models/$type")
        val primaryList = scan(primary, usingFallback = false)
        if (primaryList.isNotEmpty()) return primaryList

        val fb = context.getExternalFilesDir(null)
            ?.let { File(it, "Lumy models/$type") }
        return if (fb != null) scan(fb, usingFallback = true) else emptyList()
    }

    fun latest(context: Context, type: String = Checkpoints.TYPE_LLM): CheckpointInfo? =
        list(context, type).firstOrNull()

    private fun scan(dir: File, usingFallback: Boolean): List<CheckpointInfo> {
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".bin") }
            ?.map { bin ->
                val vocab = File(bin.parentFile, bin.nameWithoutExtension + ".vocab")
                val (ver, params) = parseName(bin.nameWithoutExtension)
                CheckpointInfo(
                    binFile = bin,
                    vocabFile = if (vocab.exists()) vocab else null,
                    name = bin.nameWithoutExtension,
                    version = ver,
                    paramsLabel = params,
                    sizeBytes = bin.length(),
                    modifiedMs = bin.lastModified(),
                    usingFallback = usingFallback
                )
            }
            ?.sortedByDescending { it.modifiedMs }
            ?: emptyList()
    }

    private fun parseName(base: String): Pair<String, String> {
        val noPrefix = base.removePrefix("lumy")
        val parts = noPrefix.split("_")
        return if (parts.size >= 2) parts[0] to parts[1] else (noPrefix to "?")
    }
}