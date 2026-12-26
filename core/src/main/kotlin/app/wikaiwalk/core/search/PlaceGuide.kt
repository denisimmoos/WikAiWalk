package app.wikaiwalk.core.search

import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.GuideSources
import app.wikaiwalk.core.ai.StoryPiece
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.time.Instant
import java.time.ZoneId

/**
 * Tells about a place without an article, from an internet search and from what the AI knows. Only the
 * tap on its button asks. Without a search, the AI still answers.
 */
class PlaceGuide(
    private val facts: WebFacts,
    private val stories: AiStories,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    @Volatile
    private var last: Pair<String, List<String>>? = null

    /** [neighbours] are the names of places next to it, for one whose town nobody knows. */
    fun about(place: Place, neighbours: List<String>): Flow<StoryPiece> = flow {
        // Without the AI, a search would be wasted.
        val found = facts.pages(place, neighbours, beforeSearch = stories::requireKey)
        val day = Instant.ofEpochMilli(found.foundAtMillis).atZone(zone()).toLocalDate()
        last = place.article.key to found.pages.map { "${it.text.take(LONGEST_LINE)} (${hostOf(it.url)}, read on $day)" }
        val sources = GuideSources(found.pages.map { it.url }, found.foundAtMillis, found.failure?.problem, found.failure?.detail, found.service ?: AiService.Tavily)
        emitAll(stories.guide(place.article, found.near, found.pages.map { "${it.url}\n${it.title}\n${it.text}" }, sources))
    }

    /** What the guide has read about this place, for the answers to questions. */
    fun lines(article: Article): List<String> = last?.takeIf { it.first == article.key }?.second.orEmpty()

    private companion object {
        const val LONGEST_LINE = 1_500
    }
}
