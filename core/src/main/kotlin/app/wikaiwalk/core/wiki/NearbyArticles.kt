package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.TextStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

data class NearbyState(
    /** Null until the first answer. */
    val articles: List<Article>? = null,
    val searching: Boolean = false,
    /** Why the last search failed. The articles are saved ones then. */
    val problem: WikiProblem? = null,
)

/**
 * Adds the articles of another language. A place that both know stays in the language of [first].
 */
internal fun joined(first: List<Article>, second: List<Article>): List<Article> {
    val others = second.filter { it.wikidataId != null }.associateBy { it.wikidataId }
    val both = first.mapNotNull { it.wikidataId }.toSet()
    return first.map { article ->
        val other = others[article.wikidataId] ?: return@map article
        article.copy(isBroad = article.isBroad || other.isBroad)
    } + second.filter { it.wikidataId == null || it.wikidataId !in both }
}

/**
 * Finds the articles around the user, in the user's language and in that of the country. Uses saved answers first, and asks Wikipedia
 * only after [SEARCH_AGAIN_METERS] of walking or [SEARCH_AGAIN_MILLIS].
 */
class NearbyArticles(
    private val client: WikipediaClient,
    private val store: TextStore,
    private val clock: Clock,
    private val wallClock: WallClock,
    private val country: CountrySource,
    private val settings: () -> Settings,
) {
    private var searches: List<Search>? = null
    private var failures = 0
    private var notBeforeMillis = Long.MIN_VALUE
    private var lastProblem: WikiProblem? = null
    private var lastAddress: String? = null

    /** While a search runs, older positions are dropped, so the next search uses the newest one. */
    fun around(positions: Flow<Position>): Flow<NearbyState> = flow {
        positions.conflate().collect { position ->
            val settings = settings()
            if (settings.wikiAddress != lastAddress) {
                // The pauses were for the server before.
                lastAddress = settings.wikiAddress
                failures = 0
                notBeforeMillis = Long.MIN_VALUE
                lastProblem = null
            }
            val saved = saved(settings, position)
            if (saved != null && isFresh(saved, position)) {
                emit(NearbyState(saved.articles))
            } else {
                val state = NearbyState(saved?.articles, problem = lastProblem)
                if (clock.nowMillis() < notBeforeMillis) {
                    emit(state)
                } else {
                    emit(state.copy(searching = true))
                    emit(search(settings, position))
                }
            }
        }
    }.distinctUntilChanged()

    private suspend fun search(settings: Settings, position: Position): NearbyState {
        val answers = LinkedHashMap<String, NearbyAnswer>()
        var failure: WikiException? = null

        /** After a failure nothing more is asked. What is there already is still used. */
        suspend fun ask(language: String) {
            if (failure != null || language in answers) return
            try {
                answers[language] = client.nearby(settings, language, position.latitude, position.longitude)
            } catch (e: WikiException) {
                failure = e
            }
        }

        val own = settings.language
        val known = knownLocalLanguage(settings, position)
        val candidates = if (known != null) listOf(known) else languagesOf(country.country())
        ask(own)
        candidates.forEach { ask(it) }
        // The language with the most articles knows the place best.
        val local = candidates.filter { it in answers }.maxByOrNull { answers.getValue(it).articles.size }
        if (answers.values.all { it.articles.isEmpty() }) ask(FALLBACK_LANGUAGE)

        failure?.let {
            lastProblem = it.problem
            waitLonger(it.waitMillis)
        }
        val articles = listOfNotNull(own, local, FALLBACK_LANGUAGE).distinct()
            .mapNotNull { answers[it]?.articles }
            .fold(emptyList(), ::joined)
        val saved = saved(settings, position)
        if (failure != null && (articles.isEmpty() || saved != null && saved.articles.size > articles.size)) {
            return NearbyState(saved?.articles, problem = lastProblem)
        }
        val isComplete = failure == null && answers.values.all { it.complete }
        remember(
            Search(
                settings.wikiAddress,
                own,
                position.latitude,
                position.longitude,
                wallClock.epochMillis(),
                isComplete,
                articles,
                localLanguage = if (failure == null) local else known,
            ),
        )
        if (isComplete) {
            failures = 0
            lastProblem = null
        } else if (failure == null) {
            waitLonger(0)
        }
        return NearbyState(articles, problem = lastProblem)
    }

    /** Which language knows a region best is compared only once, because every comparison costs requests. */
    private fun knownLocalLanguage(settings: Settings, position: Position): String? = load()
        .filter { it.address == settings.wikiAddress && it.localLanguage != null && it.distanceTo(position) < SAME_REGION_METERS }
        .minByOrNull { it.distanceTo(position) }
        ?.localLanguage

    private fun waitLonger(askedMillis: Long) {
        val pause = (FIRST_PAUSE_MILLIS shl failures.coerceAtMost(5)).coerceAtMost(LONGEST_PAUSE_MILLIS)
        failures++
        notBeforeMillis = clock.nowMillis() + maxOf(askedMillis, pause)
    }

    private fun isFresh(search: Search, position: Position): Boolean =
        search.complete &&
            wallClock.epochMillis() - search.savedAtMillis in 0 until SEARCH_AGAIN_MILLIS &&
            search.distanceTo(position) < SEARCH_AGAIN_METERS

    /** The closest saved search that still covers the position, however old it is. */
    private fun saved(settings: Settings, position: Position): Search? = load()
        .filter { it.address == settings.wikiAddress && it.language == settings.language }
        .filter { it.distanceTo(position) < WikipediaClient.SEARCH_RADIUS_METERS }
        .minWithOrNull(compareBy({ !isFresh(it, position) }, { it.distanceTo(position) }))

    private fun load(): List<Search> = searches ?: run {
        val read = try {
            store.read(FILE)?.let { json.decodeFromString<List<Search>>(it) }
        } catch (_: SerializationException) {
            null // A broken file only costs new requests.
        }
        read.orEmpty().also { searches = it }
    }

    private fun remember(search: Search) {
        // A search replaces those it makes useless, so the file doesn't fill up while standing still.
        val others = load().filterNot {
            it.address == search.address && it.language == search.language &&
                distanceMeters(it.latitude, it.longitude, search.latitude, search.longitude) < SEARCH_AGAIN_METERS / 2
        }
        val all = (listOf(search) + others).take(MAX_SAVED)
        searches = all
        store.write(FILE, json.encodeToString(all))
    }

    @Serializable
    private data class Search(
        val address: String,
        val language: String,
        val latitude: Double,
        val longitude: Double,
        val savedAtMillis: Long,
        val complete: Boolean,
        val articles: List<Article>,
        /** Null when only the user's own language was asked. */
        val localLanguage: String?,
    ) {
        fun distanceTo(position: Position) =
            distanceMeters(latitude, longitude, position.latitude, position.longitude)
    }

    companion object {
        const val SEARCH_AGAIN_METERS = 300.0
        const val SEARCH_AGAIN_MILLIS = 15 * 60_000L
        private const val FALLBACK_LANGUAGE = "en"
        private const val SAME_REGION_METERS = 20_000.0
        private const val FIRST_PAUSE_MILLIS = 10_000L
        private const val LONGEST_PAUSE_MILLIS = 5 * 60_000L
        private const val MAX_SAVED = 50
        private const val FILE = "nearby.json"
        private val json = Json { ignoreUnknownKeys = true }
    }
}
