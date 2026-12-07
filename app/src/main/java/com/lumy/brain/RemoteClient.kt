package com.lumy.brain

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Чужая Lumy, к которой я подключён как помощник. */
data class Remote(val id: String, val name: String, val url: String, val key: String)

object RemoteStore {
    private lateinit var file: File
    private val _items = MutableStateFlow<List<Remote>>(emptyList())
    val items: StateFlow<List<Remote>> = _items.asStateFlow()

    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(context.applicationContext.filesDir, "remotes.json")
        _items.value = runCatching {
            val a = JSONArray(file.readText())
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                Remote(o.getString("id"), o.getString("name"), o.getString("url"), o.getString("key"))
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun add(name: String, url: String, key: String): Remote {
        val r = Remote("r" + System.currentTimeMillis().toString(36), name.ifBlank { "Lumy друга" }, RemoteClient.normalize(url), key.trim())
        commit(_items.value + r)
        return r
    }

    @Synchronized
    fun delete(id: String) = commit(_items.value.filter { it.id != id })

    private fun commit(list: List<Remote>) {
        _items.value = list
        runCatching {
            file.writeText(JSONArray().also { a ->
                list.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url).put("key", it.key)) }
            }.toString())
        }
    }
}

/**
 * Клиент для помощника. Работает с любым адресом, где доступен сервер Lumy:
 * ip:порт в сети или VPN (Tailscale), https-ссылка туннеля (trycloudflare) и т.п.
 */
object RemoteClient {

    data class Me(val name: String, val model: String, val chat: Boolean, val learn: Boolean, val approval: Boolean, val left: Int)

    /** "192.168.1.5:8080" → "http://192.168.1.5:8080/v1", "https://x.trycloudflare.com" → "https://x.trycloudflare.com/v1" */
    fun normalize(raw: String): String {
        var u = raw.trim().trimEnd('/')
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://$u"
        if (!u.endsWith("/v1")) u += "/v1"
        return u
    }

    fun inviteLink(name: String, url: String, key: String): String =
        "lumy://join?url=${Uri.encode(normalize(url))}&key=${Uri.encode(key)}&name=${Uri.encode(name)}"

    /** (имя, адрес, ключ) из ссылки lumy://join?… или null. */
    fun parseInvite(link: String): Triple<String, String, String>? {
        val u = runCatching { Uri.parse(link.trim()) }.getOrNull() ?: return null
        if (u.scheme != "lumy" || u.host != "join") return null
        val url = u.getQueryParameter("url") ?: return null
        val key = u.getQueryParameter("key") ?: return null
        return Triple(u.getQueryParameter("name") ?: "Lumy друга", url, key)
    }

    private suspend fun call(r: Remote, method: String, path: String, body: JSONObject?): JSONObject =
        withContext(Dispatchers.IO) {
            val c = URL(r.url + path).openConnection() as HttpURLConnection
            try {
                c.requestMethod = method
                c.connectTimeout = 10_000
                c.readTimeout = 120_000
                c.setRequestProperty("Authorization", "Bearer ${r.key}")
                c.setRequestProperty("User-Agent", "Lumy/0.3 (Android)")
                if (body != null) {
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                }
                val code = c.responseCode
                val text = (if (code in 200..299) c.inputStream else c.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                if (code !in 200..299) {
                    val msg = json?.optJSONObject("error")?.optString("message").orEmpty()
                    throw IllegalStateException(msg.ifBlank { "HTTP $code" })
                }
                json ?: throw IllegalStateException("пустой ответ сервера")
            } finally {
                c.disconnect()
            }
        }

    suspend fun me(r: Remote): Me {
        val j = call(r, "GET", "/me", null)
        return Me(
            j.optString("name"), j.optString("model"), j.optBoolean("allow_chat"),
            j.optBoolean("allow_learn"), j.optBoolean("require_approval"), j.optInt("learn_left", -1)
        )
    }

    suspend fun chat(r: Remote, history: List<Pair<String, Boolean>>): String {
        val msgs = JSONArray()
        history.takeLast(8).forEach { (t, user) ->
            msgs.put(JSONObject().put("role", if (user) "user" else "assistant").put("content", t))
        }
        val j = call(r, "POST", "/chat/completions", JSONObject().put("messages", msgs))
        return j.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content")
    }

    /** Возвращает "learned" или "pending" (ждёт одобрения владельца). */
    suspend fun learn(r: Remote, q: String, a: String): String {
        val j = call(r, "POST", "/learn", JSONObject().put("prompt", q).put("completion", a))
        return j.optString("status")
    }
}
