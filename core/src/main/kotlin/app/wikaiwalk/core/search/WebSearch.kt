package app.wikaiwalk.core.search

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import kotlinx.serialization.Serializable

/** A page that a search has found. [text] is only the part that fits the question. */
@Serializable
data class WebPage(val title: String, val url: String, val text: String)

/** Searches the internet with the user's own key, and never finds Wikipedia. */
interface WebSearch {
    val service: AiService

    /** One search. Pages of [website] come first, if it is known. */
    @Throws(AiException::class)
    suspend fun search(question: String, website: String?, key: ApiKey): List<WebPage>
}

/** Denis's rule: what is current never comes from Wikipedia. The others copy it. */
internal val OLD_NEWS = listOf(
    "wikipedia.org", "wikivoyage.org", "wikidata.org", "wikimedia.org", "wikiwand.com", "dbpedia.org", "alchetron.com",
)

/** An address that can be opened and is none of the [OLD_NEWS]. */
internal fun isCurrentPage(url: String): Boolean {
    val host = hostOf(url) ?: return false
    return (url.startsWith("https://") || url.startsWith("http://")) && OLD_NEWS.none { host == it || host.endsWith(".$it") }
}
