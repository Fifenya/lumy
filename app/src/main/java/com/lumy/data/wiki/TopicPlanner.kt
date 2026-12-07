package com.lumy.data.wiki

/**
 * Планировщик парсинга. Распределяет статьи по темам с учётом весов.
 *
 * Пример: 3 темы с весами [0.5, 0.3, 0.2] и total=100 дадут
 * [50, 30, 20] статей соответственно.
 */
data class WikiTopic(
    val category: String,
    val lang: WikipediaClient.WikiLang,
    val weight: Float,
    /** Имя папки в Corpus/. По умолчанию — из category (транслит). */
    val folderName: String = sanitizeFolder(category)
) {
    val displayName: String get() = "$category (${lang.code})"

    companion object {
        private val TRANSLIT: Map<Char, String> = mapOf(
            'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d",
            'е' to "e", 'ё' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i",
            'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n",
            'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t",
            'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "c", 'ч' to "ch",
            'ш' to "sh", 'щ' to "sch", 'ъ' to "", 'ы' to "y", 'ь' to "",
            'э' to "e", 'ю' to "yu", 'я' to "ya",
            'і' to "i", 'ў' to "u", 'є' to "ie", 'ґ' to "g"
        )

        fun sanitizeFolder(name: String): String {
            val sb = StringBuilder()
            for (c in name.lowercase()) {
                when {
                    c.isLetterOrDigit() && c.code < 128 -> sb.append(c)
                    c in TRANSLIT -> sb.append(TRANSLIT[c])
                    c == ' ' || c == '-' || c == '_' -> sb.append('_')
                    // остальное — пропускаем
                }
            }
            return sb.toString().trim('_').ifEmpty { "topic" }
        }
    }
}

data class PlanItem(
    val topic: WikiTopic,
    val articlesWanted: Int
)

object TopicPlanner {

    /**
     * Нормализует веса и распределяет totalArticles по темам.
     * Гарантирует, что сумма ровно равна totalArticles.
     */
    fun plan(topics: List<WikiTopic>, totalArticles: Int): List<PlanItem> {
        if (topics.isEmpty() || totalArticles <= 0) return emptyList()
        val sum = topics.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1e-4f)

        val raw = topics.map { it to (totalArticles * (it.weight / sum)) }
        val ints = raw.map { (t, v) -> PlanItem(t, v.toInt()) }.toMutableList()

        // Раздаём остаток самым «недополучившим»
        var rest = totalArticles - ints.sumOf { it.articlesWanted }
        val fractional = raw.mapIndexed { i, (_, v) ->
            i to (v - v.toInt())
        }.sortedByDescending { it.second }

        var idx = 0
        while (rest > 0 && fractional.isNotEmpty()) {
            val target = fractional[idx % fractional.size].first
            ints[target] = ints[target].copy(articlesWanted = ints[target].articlesWanted + 1)
            rest--
            idx++
        }
        return ints.filter { it.articlesWanted > 0 }
    }
}