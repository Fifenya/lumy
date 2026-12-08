package com.lumy.server

import com.lumy.brain.Brain
import com.lumy.brain.MemoryStore
import com.lumy.brain.PendingStore
import com.lumy.brain.LumyFile
import com.lumy.brain.Project
import com.lumy.brain.ProjectStore
import com.lumy.data.ExtraSettings
import com.lumy.nn.GenEvent
import com.lumy.nn.InferenceEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections

/**
 * Lumy как сервер. Другая программа (на этом же телефоне, в Termux, в твоей сети)
 * подключается так же, как к OpenAI-совместимому API:
 *
 *   POST /v1/chat/completions   Authorization: Bearer lumy-…   {"messages":[…], "stream":false}
 *   POST /v1/learn              {"prompt":"…","completion":"…"}   — научить Lumy ответу
 *   GET  /v1/models
 *   GET  /health                (без ключа)
 *
 * Каждый ключ = один проект, у каждого своя статистика и свои права.
 */
object LumyServer {

    data class Status(
        val running: Boolean = false,
        val port: Int = 0,
        val lan: Boolean = false,
        val error: String = "",
        val urls: List<String> = emptyList()
    )

    /** Живая активность: сколько запросов выполняется сейчас, сколько было всего, кто обращался последним. */
    data class Activity(
        val active: Int = 0,
        val total: Long = 0,
        val lastAt: Long = 0,
        val lastProject: String = "",
        val lastFailed: Boolean = false
    )

    private val _activity = MutableStateFlow(Activity())
    val activity: StateFlow<Activity> = _activity.asStateFlow()

    private const val MAX_BODY = 1_000_000
    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    private var socket: ServerSocket? = null
    private var scope: CoroutineScope? = null

    @Synchronized
    fun start(): Boolean {
        if (socket != null) return true
        val x = ExtraSettings.state.value
        return try {
            val ss = ServerSocket()
            ss.reuseAddress = true
            ss.bind(InetSocketAddress(if (x.serverLan) "0.0.0.0" else "127.0.0.1", x.serverPort))
            socket = ss
            val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            scope = sc
            sc.launch { acceptLoop(ss, sc) }
            _status.value = Status(true, x.serverPort, x.serverLan, "", urls(x.serverPort, x.serverLan))
            true
        } catch (e: Exception) {
            _status.value = Status(error = e.message ?: "не удалось запустить сервер")
            false
        }
    }

    @Synchronized
    fun stop() {
        runCatching { socket?.close() }
        socket = null
        scope?.cancel()
        scope = null
        _status.value = Status()
    }

    private fun urls(port: Int, lan: Boolean): List<String> {
        val list = ArrayList<String>()
        list += "http://127.0.0.1:$port/v1"
        if (lan) runCatching {
            for (ni in Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp || ni.isLoopback) continue
                for (a in Collections.list(ni.inetAddresses)) {
                    if (a is Inet4Address && !a.isLoopbackAddress) list += "http://${a.hostAddress}:$port/v1"
                }
            }
        }
        return list
    }

    private fun acceptLoop(ss: ServerSocket, sc: CoroutineScope) {
        while (!ss.isClosed) {
            val c = try { ss.accept() } catch (e: Exception) { break }
            sc.launch { runCatching { handle(c) } }
        }
    }

    // ─── HTTP ──────────────────────────────────────────────────────

    private class Req(val method: String, val path: String, val headers: Map<String, String>, val body: ByteArray) {
        var ip: String = ""
    }

    private fun readReq(ins: InputStream): Req? {
        fun line(): String? {
            val sb = StringBuilder()
            while (true) {
                val b = ins.read()
                if (b < 0) return if (sb.isEmpty()) null else sb.toString()
                if (b == '\n'.code) break
                if (b != '\r'.code) sb.append(b.toChar())
                if (sb.length > 8192) return null
            }
            return sb.toString()
        }

        val first = line() ?: return null
        val parts = first.split(' ')
        if (parts.size < 2) return null
        val headers = HashMap<String, String>()
        while (true) {
            val l = line() ?: return null
            if (l.isEmpty()) break
            val i = l.indexOf(':')
            if (i > 0) headers[l.substring(0, i).trim().lowercase()] = l.substring(i + 1).trim()
            if (headers.size > 64) return null
        }
        val len = headers["content-length"]?.toIntOrNull() ?: 0
        if (len < 0 || len > MAX_BODY) return Req("TOO_BIG", parts[1], headers, ByteArray(0))
        val body = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = ins.read(body, off, len - off)
            if (n < 0) return null
            off += n
        }
        val raw = parts[1]
        val q = raw.indexOf('?')
        return Req(parts[0].uppercase(), if (q >= 0) raw.substring(0, q) else raw, headers, body)
    }

    private fun reason(code: Int) = when (code) {
        200 -> "OK"; 204 -> "No Content"; 400 -> "Bad Request"; 401 -> "Unauthorized"
        403 -> "Forbidden"; 429 -> "Too Many Requests"; 404 -> "Not Found"; 413 -> "Payload Too Large"; else -> "Error"
    }

    private const val CORS = "Access-Control-Allow-Origin: *\r\n" +
            "Access-Control-Allow-Headers: authorization, content-type, x-api-key\r\n" +
            "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n"

    private fun respond(out: OutputStream, code: Int, json: String) {
        val b = json.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $code ${reason(code)}\r\nContent-Type: application/json; charset=utf-8\r\n" +
                "Content-Length: ${b.size}\r\n$CORS" + "Connection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(b)
        out.flush()
    }

    private fun err(out: OutputStream, code: Int, msg: String, type: String) =
        respond(out, code, JSONObject().put("error", JSONObject().put("message", msg).put("type", type)).toString())

    private suspend fun handle(sock: Socket) {
        sock.use { s ->
            s.soTimeout = 20_000
            val ins = BufferedInputStream(s.getInputStream())
            val out = s.getOutputStream()
            val req = readReq(ins) ?: return
            val api = req.path.startsWith("/v1")
            if (api) _activity.update { it.copy(active = it.active + 1) }
            try {
            // за туннелем (cloudflared) все соединения приходят с 127.0.0.1 — тогда верим заголовку туннеля
            req.ip = if (s.inetAddress.isLoopbackAddress)
                (req.headers["cf-connecting-ip"] ?: req.headers["x-forwarded-for"]?.substringBefore(',')?.trim()
                    ?: "127.0.0.1")
            else s.inetAddress.hostAddress ?: "?"
            when {
                req.method == "OPTIONS" -> respond(out, 204, "")
                req.method == "TOO_BIG" -> err(out, 413, "Тело запроса больше 1 МБ", "invalid_request")
                req.path == "/health" -> respond(out, 200, health())
                req.path == "/v1/me" && req.method == "GET" ->
                    auth(req, out)?.let { respond(out, 200, me(it)) }
                req.path == "/v1/models" && req.method == "GET" ->
                    auth(req, out)?.let { respond(out, 200, models()) }
                req.path == "/v1/chat/completions" && req.method == "POST" ->
                    auth(req, out)?.let { chat(req, it, out) }
                req.path == "/v1/learn" && req.method == "POST" ->
                    auth(req, out)?.let { learn(req, it, out) }
                else -> err(out, 404, "Нет такого пути", "not_found")
            }
            } finally {
                if (api) _activity.update { it.copy(active = (it.active - 1).coerceAtLeast(0), total = it.total + 1, lastAt = System.currentTimeMillis()) }
            }
        }
    }

    // защита от перебора ключей: 10 неудач с одного адреса — блок на 10 минут
    private val fails = HashMap<String, Pair<Int, Long>>()

    private fun auth(req: Req, out: OutputStream): Project? {
        val now = System.currentTimeMillis()
        synchronized(fails) {
            val f = fails[req.ip]
            if (f != null && f.second > now) {
                err(out, 429, "Слишком много неверных ключей, попробуй позже", "rate_limited"); return null
            }
        }
        val raw = req.headers["authorization"] ?: req.headers["x-api-key"] ?: ""
        val key = Regex("^Bearer\\s+", RegexOption.IGNORE_CASE).replace(raw, "").trim()
        val p = ProjectStore.byKey(key)
        if (p == null) {
            synchronized(fails) {
                val old = fails[req.ip]
                val c = (if (old != null && old.second <= now && old.second != 0L) 0 else old?.first ?: 0) + 1
                fails[req.ip] = if (c >= 10) 0 to now + 600_000L else c to 0L
            }
            _activity.update { it.copy(lastProject = "неверный ключ", lastFailed = true) }
            err(out, 401, "Неверный API-ключ", "invalid_api_key"); return null
        }
        synchronized(fails) { fails.remove(req.ip) }
        _activity.update { it.copy(lastProject = p.name, lastFailed = false) }
        if (!p.enabled) { err(out, 403, "Проект отключён в приложении", "project_disabled"); return null }
        return p
    }

    // ─── эндпоинты ─────────────────────────────────────────────────

    private fun modelId() =
        "${LumyFile.sanitize(ExtraSettings.state.value.modelName)}-${LumyFile.paramsLabel(InferenceEngine.paramCount)}"

    private fun health() = JSONObject()
        .put("status", "ok").put("model", modelId()).put("loaded", InferenceEngine.isMicroLoaded)
        .put("params", InferenceEngine.paramCount).put("memory", MemoryStore.count()).toString()

    /** Что разрешено этому ключу — для приложения помощника. */
    private fun me(p: Project) = JSONObject()
        .put("name", p.name).put("model", modelId())
        .put("allow_chat", p.allowChat).put("allow_learn", p.allowLearn)
        .put("require_approval", p.requireApproval).put("learn_left", ProjectStore.learnLeft(p))
        .toString()

    private fun models() = JSONObject().put("object", "list").put(
        "data", JSONArray().put(JSONObject().put("id", modelId()).put("object", "model").put("owned_by", "lumy"))
    ).toString()

    private fun contentOf(v: Any?): String = when (v) {
        is String -> v
        is JSONArray -> (0 until v.length()).joinToString("") { (v.optJSONObject(it)?.optString("text") ?: "") }
        else -> ""
    }

    private fun chunk(id: String, created: Long, model: String, delta: JSONObject, finish: String?) =
        JSONObject().put("id", id).put("object", "chat.completion.chunk").put("created", created).put("model", model)
            .put("choices", JSONArray().put(
                JSONObject().put("index", 0).put("delta", delta).put("finish_reason", finish ?: JSONObject.NULL)
            ))

    private suspend fun chat(req: Req, p: Project, out: OutputStream) {
        if (!p.allowChat) {
            ProjectStore.record(p.id, false, 0, 0, 0, "чат запрещён")
            err(out, 403, "Этому проекту запрещено переписываться", "forbidden"); return
        }
        val j = try { JSONObject(String(req.body, Charsets.UTF_8)) } catch (e: Exception) {
            ProjectStore.record(p.id, false, 0, 0, 0, "некорректный JSON")
            err(out, 400, "Некорректный JSON", "invalid_request"); return
        }
        val msgs = j.optJSONArray("messages")
        val history = ArrayList<Pair<String, Boolean>>()
        if (msgs != null) for (i in 0 until msgs.length()) {
            val m = msgs.optJSONObject(i) ?: continue
            val role = m.optString("role")
            if (role != "user" && role != "assistant") continue
            val c = contentOf(m.opt("content")).trim()
            if (c.isNotEmpty()) history.add(c to (role == "user"))
        }
        if (history.isEmpty() || !history.last().second) {
            ProjectStore.record(p.id, false, 0, 0, 0, "последнее сообщение не от user")
            err(out, 400, "Нужен массив messages, последнее сообщение — от user", "invalid_request"); return
        }

        val model = modelId()
        val id = "chatcmpl-" + System.currentTimeMillis().toString(36)
        val created = System.currentTimeMillis() / 1000
        val flow = Brain.chat(history, p.id, p.allowLearn, p.allowAgent)
        val inChars = history.sumOf { it.first.length }

        if (!j.optBoolean("stream", false)) {
            val sb = StringBuilder()
            var error: String? = null
            val finished = withTimeoutOrNull(120_000) {
                flow.collect { ev ->
                    when (ev) {
                        is GenEvent.Chunk -> sb.append(ev.text)
                        is GenEvent.Error -> error = ev.message
                        else -> {}
                    }
                }
            }
            val e = error
            if (finished == null) { err(out, 500, "Таймаут генерации", "timeout"); return }
            if (e != null) { err(out, 500, e, "generation_error"); return }
            val text = sb.toString().trim()
            respond(
                out, 200,
                JSONObject().put("id", id).put("object", "chat.completion").put("created", created).put("model", model)
                    .put("choices", JSONArray().put(
                        JSONObject().put("index", 0).put("finish_reason", "stop")
                            .put("message", JSONObject().put("role", "assistant").put("content", text))
                    ))
                    // у char-level модели токен = символ
                    .put("usage", JSONObject().put("prompt_tokens", inChars)
                        .put("completion_tokens", text.length).put("total_tokens", inChars + text.length))
                    .toString()
            )
        } else {
            out.write(
                ("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nCache-Control: no-cache\r\n" +
                        CORS + "Connection: close\r\n\r\n").toByteArray(Charsets.ISO_8859_1)
            )
            fun sse(o: JSONObject) { out.write(("data: $o\n\n").toByteArray(Charsets.UTF_8)); out.flush() }
            sse(chunk(id, created, model, JSONObject().put("role", "assistant"), null))
            withTimeoutOrNull(120_000) {
                flow.collect { ev ->
                    when (ev) {
                        is GenEvent.Chunk -> sse(chunk(id, created, model, JSONObject().put("content", ev.text), null))
                        is GenEvent.Error -> sse(JSONObject().put("error", JSONObject().put("message", ev.message)))
                        else -> {}
                    }
                }
            }
            sse(chunk(id, created, model, JSONObject(), "stop"))
            out.write("data: [DONE]\n\n".toByteArray())
            out.flush()
        }
    }

    private suspend fun learn(req: Req, p: Project, out: OutputStream) {
        if (!p.allowLearn) { err(out, 403, "Проекту запрещено обучать Lumy", "forbidden"); return }
        val j = try { JSONObject(String(req.body, Charsets.UTF_8)) } catch (e: Exception) {
            err(out, 400, "Некорректный JSON", "invalid_request"); return
        }
        // одна пара {prompt, completion} или до 20 пар в массиве "pairs"
        val pairs = ArrayList<Pair<String, String>>()
        val arr = j.optJSONArray("pairs")
        if (arr != null) {
            for (i in 0 until minOf(arr.length(), 20)) {
                val o = arr.optJSONObject(i) ?: continue
                pairs.add(o.optString("prompt").trim() to o.optString("completion").trim())
            }
        } else {
            pairs.add(j.optString("prompt").trim() to j.optString("completion").trim())
        }
        val valid = pairs.filter { it.first.isNotEmpty() && it.second.isNotEmpty() && it.first.length <= 2000 && it.second.length <= 2000 }
        if (valid.isEmpty()) { err(out, 400, "Нужны prompt и completion (до 2000 символов)", "invalid_request"); return }

        var accepted = 0
        for ((q, a) in valid) {
            if (!ProjectStore.tryConsumeLearn(p.id)) break
            if (p.requireApproval) PendingStore.add(p.id, p.name, q, a) else Brain.teach(q, a, p.name)
            accepted++
        }
        if (accepted == 0) {
            ProjectStore.record(p.id, false, 0, 0, 0, "дневной лимит обучения исчерпан")
            err(out, 429, "Дневной лимит обучения исчерпан", "limit"); return
        }
        ProjectStore.record(p.id, true, 0, valid.sumOf { it.first.length }, valid.sumOf { it.second.length },
            if (p.requireApproval) "learn: на одобрении ×$accepted" else "learn ×$accepted")
        respond(out, 200, JSONObject().put("status", if (p.requireApproval) "pending" else "learned")
            .put("accepted", accepted).put("learn_left", ProjectStore.learnLeft(p)).toString())
    }
}
