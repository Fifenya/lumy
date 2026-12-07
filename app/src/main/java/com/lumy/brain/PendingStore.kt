package com.lumy.brain

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Предложение помощника: «на такой вопрос надо отвечать так». Ждёт решения владельца. */
data class Suggestion(
    val id: Long,
    val projectId: String,
    val who: String,
    val q: String,
    val a: String,
    val ts: Long
)

object PendingStore {

    private const val MAX = 200
    private lateinit var file: File
    private val _items = MutableStateFlow<List<Suggestion>>(emptyList())
    val items: StateFlow<List<Suggestion>> = _items.asStateFlow()

    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(context.applicationContext.filesDir, "pending.json")
        _items.value = runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                Suggestion(o.getLong("id"), o.getString("p"), o.getString("w"), o.getString("q"), o.getString("a"), o.getLong("t"))
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun add(projectId: String, who: String, q: String, a: String) {
        val s = Suggestion(System.currentTimeMillis() * 1000 + (System.nanoTime() and 0x3FFL), projectId, who, q, a, System.currentTimeMillis())
        commit((listOf(s) + _items.value).take(MAX))
    }

    @Synchronized
    fun reject(id: Long) = commit(_items.value.filter { it.id != id })

    /** Принять: пара уходит в память и в обучение. */
    suspend fun approve(id: Long) {
        val s = _items.value.firstOrNull { it.id == id } ?: return
        reject(id)
        Brain.teach(s.q, s.a, s.who)
    }

    private fun commit(list: List<Suggestion>) {
        _items.value = list
        runCatching {
            file.writeText(JSONArray().also { arr ->
                list.forEach {
                    arr.put(JSONObject().put("id", it.id).put("p", it.projectId).put("w", it.who)
                        .put("q", it.q).put("a", it.a).put("t", it.ts))
                }
            }.toString())
        }
    }
}
