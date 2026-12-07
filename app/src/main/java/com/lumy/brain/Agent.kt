package com.lumy.brain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.pow

/**
 * Агент: понимает команды и вызывает инструменты. Это не «мышление» модели,
 * а надёжные правила — крошечная char-level сеть не умеет планировать сама.
 *
 * Инструменты: калькулятор, время/дата, память (запомни / забудь / вспомни / учи),
 * Википедия (читает статью и записывает выдержку в память).
 */
object Agent {

    sealed class Cmd {
        data class Calc(val expr: String) : Cmd()
        object Time : Cmd()
        data class Teach(val q: String, val a: String) : Cmd()
        data class Remember(val fact: String) : Cmd()
        data class Forget(val what: String) : Cmd()
        data class Recall(val what: String) : Cmd()
        data class Wiki(val title: String) : Cmd()
    }

    /** Текст ответа, имя инструмента и что скормить нейросети для обучения (если нужно). */
    data class Result(val text: String, val tool: String, val learnText: String? = null)

    private val teachRe = Regex("^(?:учи|научись|выучи)[:,]?\\s+(.+?)\\s*(?:=>|->|→)\\s*(.+)$", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val rememberRe = Regex("^запомни(?:,|:|\\s+что)?\\s+(.+)$", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val forgetRe = Regex("^забудь(?:,|:|\\s+что)?\\s+(.+)$", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val recallRe = Regex("^(?:что ты помнишь|вспомни|найди в памяти)(?:\\s+(?:про|о|об))?\\s*(.*)$")
    private val wikiRe = Regex("^(?:википедия|вики|найди в википедии|что такое)[:,]?\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val timeRe = Regex("(который час|сколько времени|текущее время|какая сегодня дата|какое сегодня число|какой сегодня день)")
    private val mathRe = Regex("^(?:посчитай|вычисли|сколько будет)?\\s*([\\d\\s+\\-*/^().,%]+?)\\s*[=?]?$")

    /** Чистая проверка без побочных эффектов: это команда агента? */
    fun parse(text: String): Cmd? {
        val t = text.trim()
        val l = t.lowercase()
        if (l.isEmpty()) return null
        teachRe.find(t)?.let { return Cmd.Teach(it.groupValues[1].trim(), it.groupValues[2].trim()) }
        rememberRe.find(t)?.let { return Cmd.Remember(it.groupValues[1].trim()) }
        forgetRe.find(t)?.let { return Cmd.Forget(it.groupValues[1].trim()) }
        recallRe.find(l)?.let { return Cmd.Recall(it.groupValues[1].trim()) }
        if (timeRe.containsMatchIn(l)) return Cmd.Time
        wikiRe.find(t)?.let { return Cmd.Wiki(it.groupValues[1].trim().trimEnd('?', '.', '!')) }
        mathRe.find(l)?.let {
            val e = it.groupValues[1].trim()
            if (e.any { c -> c.isDigit() } && e.any { c -> c in "+-*/^%" }) return Cmd.Calc(e)
        }
        return null
    }

    fun matches(text: String): Boolean = parse(text) != null

    suspend fun tryHandle(text: String, source: String, allowWrite: Boolean): Result? {
        val cmd = parse(text) ?: return null
        return when (cmd) {
            is Cmd.Calc -> try {
                val v = Calc.eval(cmd.expr)
                Result("= " + fmt(v), "calc")
            } catch (e: Exception) {
                Result("Не смогла посчитать: ${e.message ?: "ошибка выражения"}", "calc")
            }

            Cmd.Time -> {
                val f = SimpleDateFormat("EEEE, d MMMM yyyy, HH:mm", Locale("ru"))
                Result(f.format(Date()), "time")
            }

            is Cmd.Teach -> if (!allowWrite) denied() else {
                MemoryStore.add(MemKind.PAIR, cmd.q, cmd.a, source)
                Result("Выучила: «${cmd.q}» → «${cmd.a}».", "teach", "Пользователь: ${cmd.q}\nLumy: ${cmd.a}\n")
            }

            is Cmd.Remember -> if (!allowWrite) denied() else {
                MemoryStore.add(MemKind.FACT, cmd.fact, cmd.fact, source)
                Result("Запомнила: ${cmd.fact}", "remember", "Пользователь: запомни ${cmd.fact}\nLumy: Запомнила: ${cmd.fact}\n")
            }

            is Cmd.Forget -> if (!allowWrite) denied() else {
                val n = MemoryStore.deleteMatching(cmd.what)
                Result(
                    if (n == 0) "В памяти нет ничего про «${cmd.what}»."
                    else "Стёрла записей: $n. Из весов сети это уйдёт после «Память → Пересобрать».",
                    "forget"
                )
            }

            is Cmd.Recall -> {
                val found = if (cmd.what.isBlank()) MemoryStore.entries.value.take(5) else MemoryStore.search(cmd.what, 5)
                if (found.isEmpty()) Result("Ничего не нашла.", "recall")
                else Result(found.joinToString("\n") { "• " + (if (it.a.isNotBlank() && it.a != it.q) "${it.q} → ${it.a}" else it.q) }, "recall")
            }

            is Cmd.Wiki -> {
                val extract = wikiSummary(cmd.title)
                if (extract == null) Result("В Википедии не нашла «${cmd.title}» или нет сети.", "wiki")
                else {
                    val short = extract.take(500)
                    if (allowWrite) MemoryStore.add(MemKind.NOTE, cmd.title, short, source)
                    Result(short, "wiki", if (allowWrite) short + "\n" else null)
                }
            }
        }
    }

    private fun denied() = Result("Этому проекту запрещено менять память.", "denied")

    private fun fmt(v: Double): String {
        require(v.isFinite()) { "результат не число" }
        return BigDecimal(v).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }

    private suspend fun wikiSummary(title: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val t = URLEncoder.encode(title.trim().replace(' ', '_'), "UTF-8")
            val c = URL("https://ru.wikipedia.org/api/rest_v1/page/summary/$t").openConnection() as HttpURLConnection
            c.connectTimeout = 6000
            c.readTimeout = 8000
            c.setRequestProperty("User-Agent", "Lumy/0.3 (Android)")
            if (c.responseCode != 200) return@runCatching null
            JSONObject(c.inputStream.bufferedReader().readText()).optString("extract").ifBlank { null }
        }.getOrNull()
    }
}

/** Безопасный калькулятор: + − * / % ^ и скобки. Никакого eval. */
object Calc {
    fun eval(src: String): Double {
        val p = Parser(src.replace(',', '.'))
        val v = p.expr()
        p.ws()
        require(p.atEnd()) { "лишние символы" }
        return v
    }

    private class Parser(val s: String) {
        var i = 0
        fun atEnd() = i >= s.length
        fun peek(): Char = if (i < s.length) s[i] else '\u0000'
        fun ws() { while (peek() == ' ') i++ }

        fun expr(): Double {
            var v = term()
            loop@ while (true) {
                ws()
                when (peek()) {
                    '+' -> { i++; v += term() }
                    '-' -> { i++; v -= term() }
                    else -> break@loop
                }
            }
            return v
        }

        fun term(): Double {
            var v = power()
            loop@ while (true) {
                ws()
                when (peek()) {
                    '*' -> { i++; v *= power() }
                    '/' -> { i++; val d = power(); require(d != 0.0) { "деление на ноль" }; v /= d }
                    '%' -> { i++; val d = power(); require(d != 0.0) { "деление на ноль" }; v %= d }
                    else -> break@loop
                }
            }
            return v
        }

        fun power(): Double {
            val b = unary()
            ws()
            if (peek() == '^') { i++; return b.pow(power()) }
            return b
        }

        fun unary(): Double {
            ws()
            if (peek() == '-') { i++; return -unary() }
            if (peek() == '+') { i++; return unary() }
            return atom()
        }

        fun atom(): Double {
            ws()
            if (peek() == '(') {
                i++
                val v = expr()
                ws()
                require(peek() == ')') { "нет закрывающей скобки" }
                i++
                return v
            }
            val st = i
            while (peek().isDigit() || peek() == '.') i++
            require(i > st) { "ожидалось число" }
            return s.substring(st, i).toDouble()
        }
    }
}
