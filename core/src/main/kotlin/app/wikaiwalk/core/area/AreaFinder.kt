package app.wikaiwalk.core.area

import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.CountrySource
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.core.wiki.WikipediaClient.Spotted
import app.wikaiwalk.core.wiki.joined
import app.wikaiwalk.core.wiki.languagesOf

/** The places of an area, the nearest to its middle first. */
data class AreaPlaces(val spotted: List<Spotted>, /** There are more, further out. */ val isCut: Boolean = false) {
    val languages: List<String> get() = spotted.map { it.language }.distinct()
}

/** Finds the places of a whole area with a few requests, in the same languages as on a walk. */
class AreaFinder(private val country: CountrySource, private val settings: () -> Settings) {
    @Throws(WikiException::class)
    suspend fun find(client: WikipediaClient, bounds: Bounds): AreaPlaces {
        val settings = settings()
        val answers = LinkedHashMap<String, List<Spotted>>()
        suspend fun ask(language: String) {
            if (language in answers) return
            val found = client.spotted(settings, language, bounds.latitude, bounds.longitude, bounds.reachMeters.toInt() + 1)
            answers[language] = found.filter { bounds.contains(it.latitude, it.longitude) }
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
        return AreaPlaces(all.take(MOST), isCut = all.size > MOST)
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
        private const val FALLBACK_LANGUAGE = "en"
    }
}
