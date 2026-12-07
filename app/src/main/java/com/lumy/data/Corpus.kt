package com.lumy.data

import android.content.Context
import java.io.File
import java.util.Random

/**
 * Корпус обучения. Источники:
 *   1. assets/corpus/ — встроенный стартовый корпус
 *   2. Lumy models/Corpus/ — рекурсивно все .txt из подпапок (по темам)
 *
 * Для SFT (диалогов) используется отдельная папка dialogs_sft, 
 * которая игнорируется при обучении базовой модели.
 */
object Corpus {

    private const val ASSETS_DIR = "corpus"
    private const val SFT_DIR_NAME = "dialogs_sft"
    private const val SEP = "\n\n"

    data class Source(
        val name: String,
        val relativePath: String,
        val chars: Int,
        val external: Boolean
    )

    data class Info(
        val chars: Int,
        val distinctChars: Int,
        val lines: Int,
        val sources: List<Source>,
        val preview: String,
        val externalDir: String,
        val externalFileCount: Int,
        val topicFolders: List<String>
    ) {
        val totalFiles: Int get() = sources.size
        val externalChars: Int get() = sources.filter { it.external }.sumOf { it.chars }
        val builtinChars: Int get() = sources.filter { !it.external }.sumOf { it.chars }
    }

    private fun listTxtRecursive(root: File, excludeDir: String? = null): List<File> {
        if (!root.exists() || !root.isDirectory) return emptyList()
        val out = ArrayList<File>()
        fun walk(dir: File) {
            val children = dir.listFiles() ?: return
            val sorted = children.sortedBy { it.name.lowercase() }
            for (f in sorted) {
                if (f.isDirectory) {
                    if (excludeDir != null && f.name == excludeDir) continue
                    walk(f)
                } else if (f.isFile && f.name.endsWith(".txt", ignoreCase = true)) {
                    out.add(f)
                }
            }
        }
        walk(root)
        return out
    }

    private fun relativePath(root: File, file: File): String {
        val rootPath = root.absolutePath
        val filePath = file.absolutePath
        return if (filePath.startsWith(rootPath)) {
            filePath.substring(rootPath.length).trimStart('/')
        } else file.name
    }

    /**
     * Загружает базовый корпус (Pretrain).
     * Игнорирует папку dialogs_sft, чтобы не смешивать этапы.
     */
    fun load(context: Context): String {
        val sb = StringBuilder()

        val loc = Checkpoints.locate(context, Checkpoints.TYPE_CORPUS)
        // Исключаем папку с диалогами из базового обучения
        val externalFiles = listTxtRecursive(loc.dir, excludeDir = SFT_DIR_NAME)
        for (f in externalFiles) {
            runCatching {
                sb.append(f.readText(Charsets.UTF_8))
                sb.append(SEP)
            }
        }

        val am = context.assets
        val builtin = am.list(ASSETS_DIR)?.filter { it.endsWith(".txt") }?.sorted() ?: emptyList()
        for (name in builtin) {
            am.open("$ASSETS_DIR/$name").use { input ->
                sb.append(input.bufferedReader(Charsets.UTF_8).readText())
            }
            sb.append(SEP)
        }

        return sb.toString()
    }

    /**
     * Загружает только датасет для SFT (дообучение на диалогах).
     */
    fun loadSft(context: Context): String {
        val sb = StringBuilder()
        val loc = Checkpoints.locate(context, Checkpoints.TYPE_CORPUS)
        val sftDir = File(loc.dir, SFT_DIR_NAME)
        
        val externalFiles = listTxtRecursive(sftDir)
        for (f in externalFiles) {
            runCatching {
                sb.append(f.readText(Charsets.UTF_8))
                sb.append(SEP)
            }
        }

        // На случай, если встроенные диалоги будут в assets
        try {
            val am = context.assets
            val builtinSft = am.list("corpus_sft")?.filter { it.endsWith(".txt") }?.sorted() ?: emptyList()
            for (name in builtinSft) {
                am.open("corpus_sft/$name").use { input ->
                    sb.append(input.bufferedReader(Charsets.UTF_8).readText())
                }
                sb.append(SEP)
            }
        } catch (_: Exception) {}

        return sb.toString()
    }

    /**
     * Разбивает текст на train и val случайным образом по чанкам.
     */
    fun split(
        text: String,
        valFraction: Float,
        seed: Long = 42L
    ): Pair<String, String> {
        if (valFraction <= 0f || text.length < 2000) return text to ""

        val chunkSize = 512
        val chunks = ArrayList<String>(text.length / chunkSize + 1)
        var i = 0
        while (i < text.length) {
            val end = (i + chunkSize).coerceAtMost(text.length)
            chunks.add(text.substring(i, end))
            i = end
        }

        val rng = Random(seed)
        for (j in chunks.indices.reversed()) {
            val k = rng.nextInt(j + 1)
            val tmp = chunks[j]
            chunks[j] = chunks[k]
            chunks[k] = tmp
        }

        val valCount = (chunks.size * valFraction).toInt().coerceAtLeast(1)
        val trainChunks = chunks.subList(0, chunks.size - valCount)
        val valChunks = chunks.subList(chunks.size - valCount, chunks.size)

        return trainChunks.joinToString("") to valChunks.joinToString("")
    }

    /** Старый метод больше не используется, оставлен для совместимости. */
    @Deprecated("use split(fullText, valFraction)")
    fun loadSplit(context: Context, valFraction: Float): Pair<String, String> {
        val full = load(context)
        return split(full, valFraction)
    }

    fun info(context: Context): Info {
        val sources = ArrayList<Source>()
        val sb = StringBuilder()

        val loc = Checkpoints.locate(context, Checkpoints.TYPE_CORPUS)
        // Информация тоже только по базовому корпусу
        val externalFiles = listTxtRecursive(loc.dir, excludeDir = SFT_DIR_NAME)
        val topicSet = LinkedHashSet<String>()

        for (f in externalFiles) {
            val t = runCatching { f.readText(Charsets.UTF_8) }.getOrDefault("")
            val rel = relativePath(loc.dir, f)
            val topic = rel.substringBefore('/').takeIf { it != rel }
            if (topic != null) topicSet.add(topic)
            sources.add(Source(f.name, rel, t.length, external = true))
            sb.append(t).append(SEP)
        }

        val am = context.assets
        val builtin = am.list(ASSETS_DIR)?.filter { it.endsWith(".txt") }?.sorted() ?: emptyList()
        for (name in builtin) {
            val t = runCatching {
                am.open("$ASSETS_DIR/$name").use { it.bufferedReader(Charsets.UTF_8).readText() }
            }.getOrDefault("")
            sources.add(Source(name, name, t.length, external = false))
            sb.append(t).append(SEP)
        }

        val text = sb.toString()
        return Info(
            chars = text.length,
            distinctChars = text.toSet().size,
            lines = text.count { it == '\n' } + 1,
            sources = sources,
            preview = text.take(60).replace("\n", " ").trim(),
            externalDir = loc.dir.absolutePath,
            externalFileCount = externalFiles.size,
            topicFolders = topicSet.toList()
        )
    }
}