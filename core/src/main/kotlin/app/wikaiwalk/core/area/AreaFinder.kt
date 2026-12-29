package app.wikaiwalk.core.area

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.CountrySource
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.WikiProblem
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.core.wiki.WikipediaClient.Spotted
import app.wikaiwalk.core.wiki.joined
import app.wikaiwalk.core.wiki.languagesOf
import java.util.concurrent.ConcurrentHashMap

/** The places of an area, the nearest to its middle first. */
data class AreaPlaces(
    val spotted: List<Spotted>,
    /** There are more, further out. */
    val isCut: Boolean = false,
    /** Not every language has answered. Good enough for a guess. */
    val isPart: Boolean = false,
) {
    val languages: List<String> get() = spotted.map { it.language }.distinct()
}

/** Finds the places of a whole area with a few requests, in the same languages as on a walk. */
class AreaFinder(private val country: CountrySource, private val clock: WallClock, private val settings: () -> Settings) {
    private data class Question(val address: String, val language: String, val bounds: Bounds)
    private class Known(val atMillis: Long, val spotted: List<Spotted>)

    /** So another try asks only what has failed, and saving asks nothing that was just counted. */
    private val known = ConcurrentHashMap<Question, Known>()

    private suspend fun spotted(client: WikipediaClient, settings: Settings, language: String, bounds: Bounds): List<Spotted> {
        val now = clock.epochMillis()
        known.values.removeIf { now - it.atMillis !in 0 until KNOWN_MILLIS }
        val question = Question(settings.wikiAddress, language, bounds)
        known[question]?.let { return it.spotted }
        return client.spotted(settings, language, bounds.latitude, bounds.longitude, bounds.reachMeters.toInt() + 1)
            .filter { bounds.contains(it.latitude, it.longitude) }.also { known[question] = Known(now, it) }
    }

    /** Throws only when it has found nothing, or when one language fails for now while [areAllNeeded]. */
    @Throws(WikiException::class)
    suspend fun find(client: WikipediaClient, bounds: Bounds, areAllNeeded: Boolean = true): AreaPlaces {
        val settings = settings()
        val answers = LinkedHashMap<String, List<Spotted>>()
        var failure: WikiException? = null
        suspend fun ask(language: String) {
            if (language in answers) return
            // Without a connection, asking on only takes time.
            answers[language] = if (failure?.problem == WikiProblem.NoConnection) emptyList() else try {
                spotted(client, settings, language, bounds)
            } catch (e: WikiException) {
                // The others are still asked, because each answer helps the next try.
                if (failure == null || e.problem != WikiProblem.BadAnswer) failure = e
                emptyList()
            }
        }
        val own = settings.language
        val chosen = settings.wikis
        val others = chosen ?: country.at(bounds.latitude, bounds.longitude).ifEmpty { listOfNotNull(settings.country) }.flatMap(::languagesOf).distinct()
        ask(own)
        others.forEach { ask(it) }
        // The language with the most articles knows the area best.
        val wanted = chosen ?: listOfNotNull(others.maxByOrNull { answers.getValue(it).size })
        if (chosen == null && answers.values.all { it.isEmpty() }) ask(FALLBACK_LANGUAGE)
        val all = (listOf(own) + wanted + listOfNotNull(FALLBACK_LANGUAGE.takeIf { chosen == null && it !in others })).distinct()
            .flatMap { answers[it].orEmpty() }.distinctBy { it.wikidataId ?: "${it.language}:${it.id}" }
            .sortedBy { distanceMeters(it.latitude, it.longitude, bounds.latitude, bounds.longitude) }
        // A language that gives no useful answer would keep the area from ever being saved.
        failure?.let { if (all.isEmpty() || areAllNeeded && (it.problem != WikiProblem.BadAnswer)) throw it }
        return AreaPlaces(all.take(MOST), isCut = all.size > MOST, isPart = failure != null)
    }

    /** All that the lists and cards show of them. */
    @Throws(WikiException::class)
    suspend fun articles(client: WikipediaClient, places: AreaPlaces): List<Article> {
        val found = places.spotted.groupBy { it.language }.map { (language, spotted) ->
            spotted.map { it.id }.chunked(WikipediaClient.MOST_AT_ONCE).flatMap { client.withIds(settings(), language, it) }
        }.fold(emptyList(), ::joined).associateBy { it.key }
        return places.spotted.mapNotNull { found["${it.language}:${it.id}"] }
    }

    companion object {
        /** Nobody walks to more of them before the area is deleted, and Wikipedia is asked about four times for each. */
        const val MOST = 300
        private const val KNOWN_MILLIS = 10 * 60_000L
        private const val FALLBACK_LANGUAGE = "en"
    }
}
