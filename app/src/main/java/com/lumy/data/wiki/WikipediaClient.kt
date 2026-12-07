package com.lumy.data.wiki

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream

/**
 * Тонкий клиент MediaWiki Action API.
 * Умеет:
 *   1. Тянуть список статей из категории (list=categorymembers)
 *   2. Тянуть полный текст статьи (prop=extracts&explaintext)
 *
 * Правила этикета:
 *   - User-Agent с контактом (обязательно, иначе блок)
 *   - Запросы последовательно, не параллельно
 *   - Пауза 300 мс между вызовами
 *   - Exponential backoff на 429/503
 */
class WikipediaClient(
    private val lang: WikiLang = WikiLang.Russian
) {

    enum class WikiLang(val code: String, val displayName: String) {
        Russian("ru", "Русский"),
        Belarusian("be", "Беларуская"),
        BelarusianTarask("be-tarask", "Беларуская (тарашкевіца)")
    }

    data class ArticleRef(val pageId: Long, val title: String)
    data class ArticleContent(val pageId: Long, val title: String, val text: String)

    private val baseUrl: String
        get() = "https://${lang.code}.wikipedia.org/w/api.php"

    private val userAgent = "Lumy/0.1-alpha (Android educational project)"

    // ─── 1. Список статей в категории ─────────────────────────────

    /**
     * Возвращает до [limit] статей из категории.
     * Категория передаётся БЕЗ префикса "Category:" — он добавится сам.
     */
    suspend fun categoryMembers(
        category: String,
        limit: Int = 50,
        maxDepth: Int = 0
    ): List<ArticleRef> = withContext(Dispatchers.IO) {
        val result = ArrayList<ArticleRef>()
        val seen = HashSet<Long>()
        val queue = ArrayDeque<Pair<String, Int>>()
        queue.add(category to 0)

        while (queue.isNotEmpty() && result.size < limit) {
            val (cat, depth) = queue.removeFirst()
            val refs = fetchCategoryPage(cat, limit - result.size)
            for (ref in refs) {
                if (seen.add(ref.pageId)) {
                    result.add(ref)
                    if (result.size >= limit) break
                }
            }
            // Если это корневая категория и maxDepth > 0 — обходим подкатегории
            if (depth < maxDepth && result.size < limit) {
                val subs = fetchSubcategories(cat, 20)
                for (sub in subs) queue.add(sub to depth + 1)
            }
            delay(300)
        }
        result
    }

    private suspend fun fetchCategoryPage(
        category: String,
        limit: Int
    ): List<ArticleRef> = withContext(Dispatchers.IO) {
        if (limit <= 0) return@withContext emptyList()
        val params = mapOf(
            "action" to "query",
            "format" to "json",
            "list" to "categorymembers",
            "cmtitle" to "Category:$category",
            "cmtype" to "page",
            "cmlimit" to limit.coerceAtMost(500).toString()
        )
        val json = request(params) ?: return@withContext emptyList()
        val members = json.optJSONObject("query")
            ?.optJSONArray("categorymembers")
            ?: return@withContext emptyList()
        parseMembers(members)
    }

    private suspend fun fetchSubcategories(category: String, limit: Int): List<String> {
        val params = mapOf(
            "action" to "query",
            "format" to "json",
            "list" to "categorymembers",
            "cmtitle" to "Category:$category",
            "cmtype" to "subcat",
            "cmlimit" to limit.coerceAtMost(500).toString()
        )
        val json = request(params) ?: return emptyList()
        val arr = json.optJSONObject("query")
            ?.optJSONArray("categorymembers")
            ?: return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val title = arr.optJSONObject(i)?.optString("title") ?: continue
            out.add(title.removePrefix("Category:").removePrefix("Категория:"))
        }
        return out
    }

    private fun parseMembers(arr: JSONArray): List<ArticleRef> {
        val out = ArrayList<ArticleRef>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optLong("pageid", 0L)
            val title = o.optString("title", "")
            if (id > 0 && title.isNotEmpty()) out.add(ArticleRef(id, title))
        }
        return out
    }

    // ─── 2. Полный текст статьи ──────────────────────────────────

    /**
     * Забирает чистый текст статьи (explaintext=true).
     * Возвращает null, если статья пустая или это redirect.
     */
    suspend fun articleContent(ref: ArticleRef): ArticleContent? =
        withContext(Dispatchers.IO) {
            val params = mapOf(
                "action" to "query",
                "format" to "json",
                "prop" to "extracts",
                "explaintext" to "1",
                "redirects" to "1",
                "titles" to ref.title
            )
            val json = request(params) ?: return@withContext null
            val pages = json.optJSONObject("query")?.optJSONObject("pages")
                ?: return@withContext null
            val keys = pages.keys()
            if (!keys.hasNext()) return@withContext null
            val page = pages.optJSONObject(keys.next()) ?: return@withContext null
            if (page.has("missing")) return@withContext null
            val text = page.optString("extract", "")
            if (text.isBlank()) return@withContext null
            ArticleContent(
                pageId = page.optLong("pageid", ref.pageId),
                title = page.optString("title", ref.title),
                text = text
            )
        }

    // ─── HTTP ────────────────────────────────────────────────────

    private suspend fun request(params: Map<String, String>): JSONObject? {
        val query = params.entries.joinToString("&") { (k, v) ->
            "$k=${URLEncoder.encode(v, "UTF-8")}"
        }
        val url = URL("$baseUrl?$query")

        var attempt = 0
        while (attempt < 4) {
            attempt++
            try {
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", userAgent)
                    setRequestProperty("Accept-Encoding", "gzip")
                    connectTimeout = 15_000
                    readTimeout = 30_000
                }
                val code = conn.responseCode
                if (code == 429 || code == 503) {
                    conn.disconnect()
                    delay(1000L * attempt * attempt)
                    continue
                }
                if (code != 200) {
                    Log.w(TAG, "HTTP $code для $url")
                    conn.disconnect()
                    return null
                }
                val stream = if (conn.getHeaderField("Content-Encoding") == "gzip") {
                    GZIPInputStream(conn.inputStream)
                } else {
                    conn.inputStream
                }
                val body = stream.bufferedReader().use(BufferedReader::readText)
                conn.disconnect()
                return runCatching { JSONObject(body) }.getOrNull()
            } catch (t: Throwable) {
                Log.w(TAG, "запрос упал (attempt=$attempt): ${t.message}")
                delay(1000L * attempt)
            }
        }
        return null
    }

    companion object {
        private const val TAG = "LumyWiki"
    }
}