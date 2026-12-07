package com.lumy.data.wiki

import android.content.Context
import android.util.Log
import com.lumy.data.Checkpoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File

data class ParseProgress(
    val phase: String,
    val topicIndex: Int,
    val topicTotal: Int,
    val currentTopic: String,
    val articleIndex: Int,
    val articleTotal: Int,
    val currentArticle: String,
    val articlesSaved: Int,
    val charsSaved: Long,
    val articlesSkipped: Int,
    val messages: List<String>
)

class WikiParser(private val context: Context) {

    fun parse(
        topics: List<WikiTopic>,
        totalArticles: Int,
        minChars: Int = 3000
    ): Flow<ParseProgress> = flow {
        try {
            val plan = TopicPlanner.plan(topics, totalArticles)
            if (plan.isEmpty()) {
                emit(errorState("нет тем для парсинга"))
                return@flow
            }

            val log = ArrayDeque<String>()
            fun addLog(s: String) {
                log.addLast(s)
                if (log.size > 5) log.removeFirst()
            }

            addLog("план: ${plan.joinToString { "${it.topic.category}×${it.articlesWanted}" }}")
            emit(
                ParseProgress(
                    phase = "plan", topicIndex = 0, topicTotal = plan.size,
                    currentTopic = "", articleIndex = 0, articleTotal = totalArticles,
                    currentArticle = "", articlesSaved = 0, charsSaved = 0L,
                    articlesSkipped = 0, messages = log.toList()
                )
            )

            var saved = 0
            var skipped = 0
            var totalChars = 0L

            for ((tIdx, item) in plan.withIndex()) {
                val topic = item.topic
                val loc = Checkpoints.locate(context, Checkpoints.TYPE_CORPUS)
                val topicDir = File(loc.dir, topic.folderName)
                if (!topicDir.exists()) topicDir.mkdirs()

                val client = WikipediaClient(topic.lang)
                val refs = withContext(Dispatchers.IO) {
                    runCatching { client.categoryMembers(topic.category, item.articlesWanted) }
                        .onFailure { t -> Log.e(TAG, "categoryMembers fail: ${topic.category}", t) }
                        .getOrDefault(emptyList())
                }
                addLog("тема ${topic.category}: ${refs.size} статей")
                emit(
                    ParseProgress(
                        phase = "fetch", topicIndex = tIdx, topicTotal = plan.size,
                        currentTopic = topic.category, articleIndex = 0,
                        articleTotal = refs.size, currentArticle = "",
                        articlesSaved = saved, charsSaved = totalChars,
                        articlesSkipped = skipped, messages = log.toList()
                    )
                )

                for ((aIdx, ref) in refs.withIndex()) {
                    emit(
                        ParseProgress(
                            phase = "clean", topicIndex = tIdx, topicTotal = plan.size,
                            currentTopic = topic.category, articleIndex = aIdx + 1,
                            articleTotal = refs.size, currentArticle = ref.title,
                            articlesSaved = saved, charsSaved = totalChars,
                            articlesSkipped = skipped, messages = log.toList()
                        )
                    )

                    val content = withContext(Dispatchers.IO) {
                        runCatching { client.articleContent(ref) }
                            .onFailure { t -> Log.e(TAG, "articleContent fail: ${ref.title}", t) }
                            .getOrNull()
                    }
                    if (content == null) {
                        skipped++
                        addLog("✗ ${ref.title}: нет ответа")
                        continue
                    }

                    val cleaned = WikiTextCleaner.clean(content.text)
                    if (!WikiTextCleaner.isUsable(cleaned, minChars)) {
                        skipped++
                        addLog("✗ ${ref.title}: ${cleaned.length} симв.")
                        continue
                    }

                    val safeName = WikiTopic.sanitizeFolder(content.title)
                    val outFile = File(topicDir, "$safeName.txt")
                    withContext(Dispatchers.IO) {
                        runCatching { outFile.writeText(cleaned) }
                            .onFailure { t -> Log.e(TAG, "write fail: ${outFile.name}", t) }
                    }
                    saved++
                    totalChars += cleaned.length
                    addLog("✓ ${content.title}: ${cleaned.length}")
                    Log.i(TAG, "saved ${outFile.absolutePath} (${cleaned.length})")
                }
            }

            emit(
                ParseProgress(
                    phase = "done", topicIndex = plan.size - 1, topicTotal = plan.size,
                    currentTopic = "", articleIndex = 0, articleTotal = 0,
                    currentArticle = "", articlesSaved = saved, charsSaved = totalChars,
                    articlesSkipped = skipped, messages = log.toList()
                )
            )
        } catch (t: Throwable) {
            Log.e(TAG, "parse crashed", t)
            emit(
                ParseProgress(
                    phase = "error", topicIndex = 0, topicTotal = 0,
                    currentTopic = "", articleIndex = 0, articleTotal = 0,
                    currentArticle = "",
                    articlesSaved = 0, charsSaved = 0L, articlesSkipped = 0,
                    messages = listOf("${t.javaClass.simpleName}: ${t.message ?: "?"}")
                )
            )
        }
    }.flowOn(Dispatchers.IO)

    private fun errorState(msg: String) = ParseProgress(
        phase = "error", topicIndex = 0, topicTotal = 0,
        currentTopic = "", articleIndex = 0, articleTotal = 0,
        currentArticle = "", articlesSaved = 0, charsSaved = 0L,
        articlesSkipped = 0, messages = listOf(msg)
    )

    companion object {
        private const val TAG = "LumyWiki"
    }
}