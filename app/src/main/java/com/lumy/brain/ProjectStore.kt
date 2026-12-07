package com.lumy.brain

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LogEntry(
    val ts: Long,
    val ok: Boolean,
    val ms: Long,
    val inChars: Int,
    val outChars: Int,
    val note: String
)

/**
 * Проект — это внешняя программа, подключённая к Lumy по API.
 * У каждого проекта свой ключ, свои права и своя статистика.
 * Служебный проект "app" — это чат внутри самого приложения (ключа нет).
 */
data class Project(
    val id: String,
    val name: String,
    val key: String,
    val created: Long,
    val enabled: Boolean = true,
    val allowLearn: Boolean = true,
    val allowAgent: Boolean = true,
    /** Помощник может переписываться с Lumy. */
    val allowChat: Boolean = true,
    /** Обучение идёт в очередь, пока владелец не одобрит. */
    val requireApproval: Boolean = false,
    /** Сколько обучающих пар в сутки (0 = без лимита). */
    val learnLimit: Int = 0,
    val learnDay: String = "",
    val learnToday: Int = 0,
    val requests: Long = 0,
    val errors: Long = 0,
    val inChars: Long = 0,
    val outChars: Long = 0,
    val totalMs: Long = 0,
    val lastUsed: Long = 0,
    /** yyyy-MM-dd → число запросов */
    val daily: Map<String, Int> = emptyMap(),
    val log: List<LogEntry> = emptyList()
) {
    val isApp: Boolean get() = id == ProjectStore.APP_ID
    val avgMs: Long get() = if (requests - errors > 0) totalMs / (requests - errors) else 0L
}

object ProjectStore {

    const val APP_ID = "app"
    private const val LOG_LIMIT = 50
    private lateinit var file: File
    private val _projects = MutableStateFlow<List<Project>>(emptyList())
    val projects: StateFlow<List<Project>> = _projects.asStateFlow()

    private val dayFmt get() = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(context.applicationContext.filesDir, "projects.json")
        var list = runCatching { parse(file.readText()) }.getOrDefault(emptyList())
        if (list.none { it.id == APP_ID }) {
            list = listOf(Project(APP_ID, "Чат в приложении", "", System.currentTimeMillis())) + list
        }
        commit(list)
    }

    @Synchronized
    fun create(name: String, helper: Boolean = false): Project {
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val key = "lumy-" + bytes.joinToString("") { "%02x".format(it) }
        val p = Project(
            id = "p" + System.currentTimeMillis().toString(36),
            name = name.trim().ifBlank { "Проект" }, key = key, created = System.currentTimeMillis(),
            // помощник по умолчанию: обучение только с одобрением и с лимитом
            requireApproval = helper, learnLimit = if (helper) 50 else 0
        )
        commit(_projects.value + p)
        return p
    }

    @Synchronized
    fun delete(id: String) {
        if (id == APP_ID) return
        commit(_projects.value.filter { it.id != id })
    }

    @Synchronized
    fun update(id: String, block: (Project) -> Project) =
        commit(_projects.value.map { if (it.id == id) block(it) else it })

    @Synchronized
    fun regenerateKey(id: String) {
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        update(id) { it.copy(key = "lumy-" + bytes.joinToString("") { b -> "%02x".format(b) }) }
    }

    @Synchronized
    fun resetStats(id: String) = update(id) {
        it.copy(requests = 0, errors = 0, inChars = 0, outChars = 0, totalMs = 0, lastUsed = 0, daily = emptyMap(), log = emptyList())
    }

    /** Списывает одну обучающую пару из дневного лимита. false — лимит исчерпан. */
    @Synchronized
    fun tryConsumeLearn(id: String): Boolean {
        val p = get(id) ?: return false
        val day = dayFmt.format(Date())
        val used = if (p.learnDay == day) p.learnToday else 0
        if (p.learnLimit > 0 && used >= p.learnLimit) return false
        update(id) { it.copy(learnDay = day, learnToday = used + 1) }
        return true
    }

    /** Сколько пар осталось сегодня; -1 — без лимита. */
    fun learnLeft(p: Project): Int {
        if (p.learnLimit <= 0) return -1
        val used = if (p.learnDay == dayFmt.format(Date())) p.learnToday else 0
        return (p.learnLimit - used).coerceAtLeast(0)
    }

    fun byKey(key: String): Project? =
        if (key.isBlank()) null else _projects.value.firstOrNull { it.key == key && !it.isApp }

    fun get(id: String): Project? = _projects.value.firstOrNull { it.id == id }

    @Synchronized
    fun record(id: String, ok: Boolean, ms: Long, inChars: Int, outChars: Int, note: String) {
        val now = System.currentTimeMillis()
        val day = dayFmt.format(Date(now))
        update(id) { p ->
            val daily = (p.daily + (day to ((p.daily[day] ?: 0) + 1)))
                .entries.sortedByDescending { it.key }.take(30).associate { it.key to it.value }
            p.copy(
                requests = p.requests + 1,
                errors = p.errors + if (ok) 0 else 1,
                inChars = p.inChars + inChars,
                outChars = p.outChars + outChars,
                totalMs = p.totalMs + if (ok) ms else 0,
                lastUsed = now,
                daily = daily,
                log = (listOf(LogEntry(now, ok, ms, inChars, outChars, note)) + p.log).take(LOG_LIMIT)
            )
        }
    }

    /** Последние [days] дней, от старых к новым. */
    fun lastDays(p: Project, days: Int): List<Pair<String, Int>> {
        val cal = java.util.Calendar.getInstance()
        val out = ArrayList<Pair<String, Int>>()
        for (i in days - 1 downTo 0) {
            cal.timeInMillis = System.currentTimeMillis()
            cal.add(java.util.Calendar.DAY_OF_YEAR, -i)
            val d = dayFmt.format(cal.time)
            out += d.substring(5) to (p.daily[d] ?: 0)
        }
        return out
    }

    private fun commit(list: List<Project>) {
        _projects.value = list
        runCatching { file.writeText(toJson(list).toString()) }
    }

    private fun toJson(list: List<Project>) = JSONArray().also { arr ->
        for (p in list) arr.put(
            JSONObject()
                .put("id", p.id).put("name", p.name).put("key", p.key).put("created", p.created)
                .put("enabled", p.enabled).put("learn", p.allowLearn).put("agent", p.allowAgent)
                .put("chat", p.allowChat).put("appr", p.requireApproval).put("lim", p.learnLimit)
                .put("lday", p.learnDay).put("ltoday", p.learnToday)
                .put("req", p.requests).put("err", p.errors).put("in", p.inChars).put("out", p.outChars)
                .put("ms", p.totalMs).put("last", p.lastUsed)
                .put("daily", JSONObject().also { d -> p.daily.forEach { (k, v) -> d.put(k, v) } })
                .put("log", JSONArray().also { l ->
                    p.log.forEach {
                        l.put(JSONObject().put("t", it.ts).put("ok", it.ok).put("ms", it.ms)
                            .put("i", it.inChars).put("o", it.outChars).put("n", it.note))
                    }
                })
        )
    }

    private fun parse(json: String): List<Project> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            val d = o.optJSONObject("daily")
            val l = o.optJSONArray("log")
            Project(
                id = o.getString("id"), name = o.getString("name"), key = o.optString("key"),
                created = o.optLong("created"), enabled = o.optBoolean("enabled", true),
                allowLearn = o.optBoolean("learn", true), allowAgent = o.optBoolean("agent", true),
                allowChat = o.optBoolean("chat", true), requireApproval = o.optBoolean("appr", false),
                learnLimit = o.optInt("lim", 0), learnDay = o.optString("lday"), learnToday = o.optInt("ltoday"),
                requests = o.optLong("req"), errors = o.optLong("err"),
                inChars = o.optLong("in"), outChars = o.optLong("out"),
                totalMs = o.optLong("ms"), lastUsed = o.optLong("last"),
                daily = if (d == null) emptyMap() else d.keys().asSequence().associateWith { k -> d.getInt(k) },
                log = if (l == null) emptyList() else (0 until l.length()).map { i ->
                    val x = l.getJSONObject(i)
                    LogEntry(x.getLong("t"), x.getBoolean("ok"), x.getLong("ms"), x.optInt("i"), x.optInt("o"), x.optString("n"))
                }
            )
        }
    }
}
