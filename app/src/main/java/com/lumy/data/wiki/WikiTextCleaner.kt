package com.lumy.data.wiki

/**
 * Очистка вики-текста после explaintext.
 * Полный порт отладочной Python-версии.
 *
 * ВАЖНО: в Kotlin/Java regex все фигурные скобки, не входящие
 * в квантификатор {n,m}, должны быть экранированы (\{ \}).
 */
object WikiTextCleaner {

    private val RE_HEADING = Regex(
        """^(={2,6})\s*(.+?)\s*\1\s*$""",
        setOf(RegexOption.MULTILINE)
    )

    private val RE_COMMENT = Regex("""<!--.*?-->""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val RE_REF = Regex("""<ref[^>]*>.*?</ref>""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val RE_REF_SELF = Regex("""<ref[^>]*/>""")
    private val RE_TABLE = Regex("""\{\|.*?\|\}""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val RE_TEMPLATE = Regex("""\{\{[^{}]*\}\}""")
    private val RE_NESTED_TEMPLATE = Regex("""\{\{[^{}]*\{[^{}]*\}[^{}]*\}\}""")

    private val RE_MATH_TAG = Regex(
        """<math[^>]*>.*?</math>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val RE_MATH_SELF = Regex("""<math[^>]*/>""")
    private val RE_DOLLAR_MATH = Regex("""\$[^$\n]{1,120}\$""")
    private val RE_DISPLAYSTYLE_SIMPLE = Regex("""\{\\displaystyle\s+[^{}]*\}""")
    private val RE_DISPLAYSTYLE_NESTED = Regex("""\{\\displaystyle\s+[^{}]*\{[^{}]*\}[^{}]*\}""")
    private val RE_DISPLAYSTYLE_UNCLOSED = Regex("""\{\\displaystyle[^\n]*""")
    private val RE_LATEX_CMD = Regex("""\\[a-zA-Z]{1,15}""")
    private val RE_LATEX_LEFTOVER = Regex("""[{}\\]""")

    private val RE_FORMULA_MARKER_GLUE = Regex("""(\[формула]\s*){2,}""")
    private val RE_FORMULA_MARKER_PAD = Regex("""\s+\[формула]\s+""")
    private val RE_FORMULA_TRAILING_PUNCT = Regex("""\[формула]\s*[)\]:;,]\s*""")

    private val RE_WIKI_NOTE = Regex(
        """\[(прояснить|уточнить|источник не указан[^]]*|значимость факта\??|""" +
            """нужна цитата|кто\??|когда\??|где\??|зачем\??|""" +
            """[нН]еавторитетный источник|аффилированный источник|""" +
            """[иИ]сточник\??|citation needed|clarify|when\??|who\??|where\??)]""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val RE_WIKI_NOTE_EMPTY = Regex("""\[\s*]""")

    private val RE_IMAGE = Regex(
        """\[\[(Файл|File|Image|Изображение|Выява):[^]]*]]""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val RE_CATEGORY = Regex(
        """\[\[(Категория|Category|Катэгорыя):[^]]*]]""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val RE_INTERWIKI = Regex("""\[\[[a-z-]{2,10}:[^]]*]]""")
    private val RE_LINK_TEXT = Regex("""\[\[[^|\]]*\|([^]]+)]]""")
    private val RE_LINK_SIMPLE = Regex("""\[\[([^]]+)]]""")
    private val RE_EXT_LINK = Regex("""\[https?://\S+\s+([^]]+)]""")
    private val RE_URL = Regex("""https?://\S+""")
    private val RE_BOLD_ITALIC = Regex("""'{2,5}""")
    private val RE_TAG = Regex("""<[^>]+>""")

    private val RE_MULTI_SPACE = Regex("""[ \t]{2,}""")
    private val RE_EMPTY_LINE_SPACE = Regex("""\n[ \t]+\n""")
    private val RE_MULTI_NL = Regex("""\n{3,}""")
    private val RE_DIGITS_ONLY = Regex("""^[\d\s.,\-–—:;()\[\]]+$""")

    private val JUNK_SECTIONS = setOf(
        "см. также", "примечания", "литература", "ссылки", "источники",
        "библиография", "сноски", "комментарии", "внешние ссылки",
        "примечание", "источник", "справка", "журналы", "важнейшие журналы",
        "коды в системах классификации знаний", "классификация",
        "обозначения", "константы", "стандарты", "библиотеки",
        "гл. таксама", "зноскі", "літаратура", "спасылкі", "крыніцы",
        "бібліяграфія", "заўвагі", "знешнія спасылкі",
        "see also", "references", "notes", "literature", "external links",
        "bibliography", "further reading", "citations", "sources"
    )

    fun clean(raw: String): String {
        var s = raw
        s = RE_COMMENT.replace(s, "")
        s = RE_REF.replace(s, "")
        s = RE_REF_SELF.replace(s, "")
        s = RE_TABLE.replace(s, "")
        repeat(3) {
            s = RE_TEMPLATE.replace(s, "")
            s = RE_NESTED_TEMPLATE.replace(s, "")
        }
        s = removeMath(s)
        s = removeWikiNotes(s)
        s = RE_IMAGE.replace(s, "")
        s = RE_CATEGORY.replace(s, "")
        s = RE_INTERWIKI.replace(s, "")
        s = RE_LINK_TEXT.replace(s, "$1")
        s = RE_LINK_SIMPLE.replace(s, "$1")
        s = RE_EXT_LINK.replace(s, "$1")
        s = RE_URL.replace(s, "")
        s = RE_BOLD_ITALIC.replace(s, "")
        s = RE_TAG.replace(s, "")
        s = removeJunkSections(s)
        s = dropListBlocks(s)
        s = RE_HEADING.replace(s, "")
        s = s.replace('\u00A0', ' ').replace('\u200B', ' ')
        s = RE_MULTI_SPACE.replace(s, " ")
        s = collapseEmpty(s)
        s = fixBrokenOpeners(s)
        s = cleanLines(s)
        s = collapseEmpty(s)
        s = collapseFormulaMarkers(s)
        s = glueParagraphs(s)
        return s.trim()
    }

    private fun removeMath(text: String): String {
        var s = text
        s = RE_MATH_TAG.replace(s, " [формула] ")
        s = RE_MATH_SELF.replace(s, " [формула] ")
        s = RE_DOLLAR_MATH.replace(s, " [формула] ")
        repeat(3) {
            s = RE_DISPLAYSTYLE_NESTED.replace(s, " [формула] ")
            s = RE_DISPLAYSTYLE_SIMPLE.replace(s, " [формула] ")
        }
        s = RE_DISPLAYSTYLE_UNCLOSED.replace(s, " [формула] ")
        s = RE_LATEX_CMD.replace(s, "")
        s = RE_LATEX_LEFTOVER.replace(s, "")
        return s
    }

    private fun removeWikiNotes(text: String): String {
        var s = RE_WIKI_NOTE.replace(text, "")
        s = RE_WIKI_NOTE_EMPTY.replace(s, "")
        return s
    }

    private fun collapseFormulaMarkers(text: String): String {
        var s = RE_FORMULA_MARKER_GLUE.replace(text, "[формула] ")
        s = RE_FORMULA_MARKER_PAD.replace(s, " [формула] ")
        s = RE_FORMULA_TRAILING_PUNCT.replace(s, "[формула] ")
        return s
    }

    private fun removeJunkSections(text: String): String {
        val lines = text.split('\n')
        val out = ArrayList<String>(lines.size)
        var skipLevel = 0

        for (raw in lines) {
            val line = raw.trim()
            val m = RE_HEADING.matchEntire(line)
            if (m != null) {
                val level = m.groupValues[1].length
                val name = m.groupValues[2].trim().lowercase()

                if (skipLevel > 0 && level <= skipLevel) skipLevel = 0
                if (name in JUNK_SECTIONS) {
                    skipLevel = level
                    continue
                }
                if (skipLevel > 0) continue
                out.add(raw)
                continue
            }
            if (skipLevel > 0) continue
            out.add(raw)
        }
        return out.joinToString("\n")
    }

    private fun dropListBlocks(text: String): String {
        val lines = text.split('\n')
        val out = ArrayList<String>(lines.size)
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val m = RE_HEADING.matchEntire(line.trim())
            if (m == null) {
                out.add(line); i++; continue
            }
            val blockStart = i
            i++
            var short = 0
            var total = 0
            var hasLong = false
            while (i < lines.size && RE_HEADING.matchEntire(lines[i].trim()) == null) {
                val c = lines[i].trim()
                if (c.isNotEmpty()) {
                    total++
                    if (c.length > 100) hasLong = true
                    if (c.length < 60 && !c.endsWithAny(".", "!", "?", ":", "…", "\"", "»"))
                        short++
                }
                i++
            }
            val isList = total >= 5 && !hasLong && short >= 5 && short >= total * 0.8
            if (isList) continue
            for (k in blockStart until i) out.add(lines[k])
        }
        return out.joinToString("\n")
    }

    private fun cleanLines(text: String, minLen: Int = 8): String {
        val out = ArrayList<String>()
        for (raw in text.split('\n')) {
            val t = raw.trim()
            if (t.isEmpty()) { out.add(""); continue }
            if (t.length >= minLen) { out.add(t); continue }
            if (RE_DIGITS_ONLY.matches(t)) continue
            if (t.endsWithAny(".", "!", "?", ":", "…", "»", "\"")) { out.add(t); continue }
        }
        return out.joinToString("\n")
    }

    private fun fixBrokenOpeners(text: String): String {
        val out = ArrayList<String>()
        for (line in text.split('\n')) {
            var t = line.trimEnd()
            val opens = t.count { it == '(' || it == '[' || it == '«' }
            val closes = t.count { it == ')' || it == ']' || it == '»' }
            if (opens > closes && t.length > 25) {
                val indices = listOf(t.indexOf('('), t.indexOf('['), t.indexOf('«')).filter { it >= 0 }
                val firstOpen = indices.minOrNull() ?: -1
                if (firstOpen > 8) {
                    t = t.substring(0, firstOpen).trimEnd(' ', ',', ';', ':', '-', '—')
                }
            }
            out.add(t)
        }
        return out.joinToString("\n")
    }

    private fun collapseEmpty(text: String): String {
        var s = RE_EMPTY_LINE_SPACE.replace(text, "\n\n")
        s = RE_MULTI_NL.replace(s, "\n\n")
        return s
    }

    private fun glueParagraphs(text: String): String {
        val blocks = text.split(Regex("""\n\s*\n""")).map { it.trim() }.filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        for (b in blocks) {
            if (out.isEmpty()) { out.add(b); continue }
            val prev = out.last()
            val prevLast = prev.lastOrNull() ?: ' '
            val first = b.firstOrNull() ?: ' '
            val prevEndsSoft = prevLast !in ".!?:;…»\""
            val nextContinues = first.isLowerCase() || first in "—-,"
            if (prevEndsSoft && nextContinues && prev.length > 30) {
                out[out.size - 1] = "$prev $b"
            } else {
                out.add(b)
            }
        }
        return out.joinToString("\n\n")
    }

    fun isUsable(text: String, minChars: Int = 3000, minLetterRatio: Float = 0.5f): Boolean {
        if (text.length < minChars) return false
        val letters = text.count { it.isLetter() }
        if (letters.toFloat() / text.length.coerceAtLeast(1) < minLetterRatio) return false
        val longest = text.split(Regex("""\s+""")).maxOfOrNull { it.length } ?: 0
        if (longest > 120) return false
        return true
    }

    private fun String.endsWithAny(vararg suffixes: String): Boolean =
        suffixes.any { endsWith(it) }
}