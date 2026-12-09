package com.lumy.brain

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

/**
 * Виды записей:
 *  USER — реплика собеседника (эпизодическая память, со временем уходит в архив)
 *  PAIR — выученная пара «вопрос → ответ» (обучает диалогу, masked-loss)
 *  FACT — «запомни: …» (обучает диалогу, masked-loss)
 *  NOTE — выдержка из внешнего источника (знания, без маски)
 */
enum class MemKind { USER, PAIR, FACT, NOTE }

data class MemEntry(
    val id: Long,
    val kind: MemKind,
    val q: String,
    val a: String,
    val ts: Long,
    val source: String,
    val archived: Boolean = false,
    val count: Int = 1
)

object MemoryStore {

    private const val MAX_ENTRIES = 3000
    private lateinit var file: File
    private val _entries = MutableStateFlow<List<MemEntry>>(emptyList())
    val entries: StateFlow<List<MemEntry>> = _entries.asStateFlow()

    /** Что перечитывать при «Пересобрать»: диалог — с маской, знания — без. */
    sealed class ReplayItem {
        data class Pair(val q: String, val a: String, val steps: Int) : ReplayItem()
        data class Text(val text: String, val steps: Int) : ReplayItem()
    }

    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(context.applicationContext.filesDir, "memory.json")
        _entries.value = runCatching { parse(file.readText()) }.getOrDefault(emptyList())
    }

    // ─── запись ────────────────────────────────────────────────────

    @Synchronized
    fun add(kind: MemKind, q: String, a: String = "", source: String = "app"): MemEntry {
        val e = MemEntry(
            id = System.currentTimeMillis() * 1000 + (System.nanoTime() and 0x3FFL),
            kind = kind, q = q.trim(), a = a.trim(), ts = System.currentTimeMillis(), source = source
        )
        var list = listOf(e) + _entries.value
        if (list.size > MAX_ENTRIES) {
            val drop = list.size - MAX_ENTRIES
            val victims = list.filter { it.archived }.takeLast(drop).map { it.id }.toSet()
            list = list.filter { it.id !in victims }.take(MAX_ENTRIES)
        }
        commit(list)
        return e
    }

    @Synchronized
    fun delete(id: Long): Boolean {
        val before = _entries.value
        val after = before.filter { it.id != id }
        if (after.size == before.size) return false
        commit(after)
        return true
    }

    @Synchronized
    fun deleteMatching(needle: String): Int {
        val n = needle.trim().lowercase()
        if (n.isEmpty()) return 0
        val before = _entries.value
        val after = before.filter { !(it.q + " " + it.a).lowercase().contains(n) }
        if (after.size != before.size) commit(after)
        return before.size - after.size
    }

    @Synchronized
    fun clear(kind: MemKind? = null) {
        commit(if (kind == null) emptyList() else _entries.value.filter { it.kind != kind })
    }

    @Synchronized
    fun compact(hotLimit: Int): Int {
        val all = _entries.value
        val hot = all.filter { !it.archived && it.kind == MemKind.USER }
        if (hot.size <= hotLimit) return 0
        val old = hot.drop(hotLimit)
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val volumes = old.groupBy { fmt.format(Date(it.ts)) + "|" + it.source }.map { (key, items) ->
            val day = key.substringBefore('|')
            val src = key.substringAfter('|')
            MemEntry(
                id = items.maxOf { it.id },
                kind = MemKind.USER,
                q = keywords(items.joinToString(" ") { it.q }, 12),
                a = "том за $day",
                ts = items.maxOf { it.ts },
                source = src,
                archived = true,
                count = items.size
            )
        }
        val oldIds = old.map { it.id }.toSet()
        commit((all.filter { it.id !in oldIds } + volumes).sortedByDescending { it.ts })
        return old.size
    }

    // ─── чтение ────────────────────────────────────────────────────

    fun bestPair(query: String, threshold: Float): MemEntry? {
        val qa = words(query)
        if (qa.isEmpty()) return null
        var best: MemEntry? = null
        var bs = 0f
        for (e in _entries.value) {
            if (e.kind != MemKind.PAIR && e.kind != MemKind.FACT) continue
            val s = sim(qa, words(e.q))
            if (s > bs) { bs = s; best = e }
        }
        return if (bs >= threshold) best else null
    }

    fun search(query: String, k: Int): List<MemEntry> {
        val qa = words(query)
        if (qa.isEmpty()) return emptyList()
        return _entries.value
            .map { it to sim(qa, words(it.q + " " + it.a)) }
            .filter { it.second > 0f }
            .sortedByDescending { it.second }
            .take(k).map { it.first }
    }

    fun count(kind: MemKind? = null, archived: Boolean? = null): Int =
        _entries.value.count { (kind == null || it.kind == kind) && (archived == null || it.archived == archived) }

    /**
     * Данные для «Пересобрать».
     *  • PAIR и FACT → диалоговая пара (обучаем с маской)
     *  • NOTE        → знания (обучаем без маски)
     *  • USER        → эпизодика, в обучение не идёт
     */
    fun replayItems(userSteps: Int, teachSteps: Int): List<ReplayItem> =
        _entries.value.filter { !it.archived }.reversed().mapNotNull { e ->
            when (e.kind) {
                MemKind.USER -> null
                MemKind.PAIR -> if (e.a.isNotBlank()) ReplayItem.Pair(e.q, e.a, teachSteps) else null
                MemKind.FACT -> ReplayItem.Pair("запомни ${e.q}", "Запомнила: ${e.q}", teachSteps)
                MemKind.NOTE -> ReplayItem.Text(e.a.ifBlank { e.q }.take(400), userSteps)
            }
        }

    // ─── экспорт / импорт (для .lumy) ──────────────────────────────

    fun exportJson(): String = toJson(_entries.value).toString()

    @Synchronized
    fun importJson(json: String) = commit(parse(json))

    // ─── внутреннее ────────────────────────────────────────────────

    private fun commit(list: List<MemEntry>) {
        _entries.value = list
        runCatching { file.writeText(toJson(list).toString()) }
    }

    private fun toJson(list: List<MemEntry>): JSONArray = JSONArray().also { arr ->
        for (e in list) arr.put(
            JSONObject().put("id", e.id).put("k", e.kind.name).put("q", e.q).put("a", e.a)
                .put("t", e.ts).put("s", e.source).put("r", e.archived).put("n", e.count)
        )
    }

    private fun parse(json: String): List<MemEntry> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            MemEntry(
                id = o.getLong("id"),
                kind = runCatching { MemKind.valueOf(o.getString("k")) }.getOrDefault(MemKind.USER),
                q = o.getString("q"), a = o.optString("a"), ts = o.getLong("t"),
                source = o.optString("s", "app"), archived = o.optBoolean("r"), count = o.optInt("n", 1)
            )
        }
    }

    private fun words(s: String): Set<String> =
        s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }.map { it.take(6) }.toSet()

    private fun sim(a: Set<String>, b: Set<String>): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        val inter = a.count { it in b }
        return inter / sqrt((a.size * b.size).toFloat())
    }

    private fun keywords(text: String, n: Int): String =
        text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 4 }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value * 10 + it.key.length }
            .take(n).joinToString(" ") { it.key }.ifBlank { "…" }
}