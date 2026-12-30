package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.settings.Settings
import kotlinx.coroutines.withTimeoutOrNull

/** Looks in other articles of Wikipedia for what the one of a place doesn't say. */
interface ArticleSearch {
    /** It never throws, a failure is part of the answer. */
    suspend fun search(article: Article, words: String): FoundArticles
}

/** The best one first. [isFailed] when there are none because Wikipedia didn't answer. */
data class FoundArticles(val articles: List<FoundArticle>, val isFailed: Boolean = false)

data class FoundArticle(val title: String, val url: String, val text: String)

/** Reads the article that fits best, and how the next ones begin. It needs no key. */
class MoreArticles(private val client: WikipediaClient, private val settings: () -> Settings) : ArticleSearch {
    override suspend fun search(article: Article, words: String): FoundArticles {
        val settings = settings()
        var found = emptyList<WikipediaClient.ObjectArticle>()
        var text: String? = null
        var isFailed = false
        // When the time is over, what is there already has to do.
        val isInTime = withTimeoutOrNull(LONGEST_WAIT_MILLIS) {
            // The Wikipedia of the country knows most about its people and events.
            for (language in listOf(article.language, settings.language, "en").distinct()) {
                try {
                    found = client.searchObjects(settings, language, words)
                        // The AI has read this one. The same place in another language can say more.
                        .filter { it.intro.isNotBlank() && (it.article.id != article.id || language != article.language) }
                        .take(MOST_READ)
                } catch (e: WikiException) {
                    isFailed = true
                    if (e.problem == WikiProblem.NoConnection) break
                }
                if (found.isNotEmpty()) break
            }
            val best = found.firstOrNull()?.article ?: return@withTimeoutOrNull true
            text = try {
                client.text(settings, best.language, best.id)
            } catch (_: WikiException) {
                null // Its beginning is there.
            }
            true
        } ?: false
        val articles = found.mapIndexed { index, one ->
            FoundArticle(one.article.title, one.article.url, text?.takeIf { index == 0 }?.take(LONGEST_TEXT) ?: one.intro.take(LONGEST_INTRO))
        }
        return FoundArticles(articles, isFailed = articles.isEmpty() && (isFailed || !isInTime))
    }

    private companion object {
        /** The user is standing there and waits. */
        const val LONGEST_WAIT_MILLIS = 12_000L
        const val MOST_READ = 3

        /** All of a long article would cost too much. */
        const val LONGEST_TEXT = 12_000
        const val LONGEST_INTRO = 2_000
    }
}
