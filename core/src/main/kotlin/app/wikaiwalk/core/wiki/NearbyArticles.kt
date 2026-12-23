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
 * Finds the articles around the user. Uses saved answers first, and asks Wikipedia
 * only after [SEARCH_AGAIN_METERS] of walking or [SEARCH_AGAIN_MILLIS].
 */
class NearbyArticles(
    private val client: WikipediaClient,
    private val store: TextStore,
    private val clock: Clock,
    private val wallClock: WallClock,
    private val settings: () -> Settings,
) {
    private var searches: List<Search>? = null
    private var failures = 0
    private var notBeforeMillis = Long.MIN_VALUE
    private var lastProblem: WikiProblem? = null

    /** While a search runs, older positions are dropped, so the next search uses the newest one. */
    fun around(positions: Flow<Position>): Flow<NearbyState> = flow {
        positions.conflate().collect { position ->
            val settings = settings()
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

    private suspend fun search(settings: Settings, position: Position): NearbyState = try {
        var answer = client.nearby(settings, settings.language, position.latitude, position.longitude)
        if (answer.articles.isEmpty() && settings.language != FALLBACK_LANGUAGE) {
            answer = client.nearby(settings, FALLBACK_LANGUAGE, position.latitude, position.longitude)
        }
        remember(
            Search(
                settings.wikiAddress,
                settings.language,
                position.latitude,
                position.longitude,
                wallClock.epochMillis(),
                answer.complete,
                answer.articles,
            ),
        )
        if (answer.complete) {
            failures = 0
            lastProblem = null
        } else {
            waitLonger(0)
        }
        NearbyState(answer.articles, problem = lastProblem)
    } catch (e: WikiException) {
        lastProblem = e.problem
        waitLonger(e.waitMillis)
        NearbyState(saved(settings, position)?.articles, problem = e.problem)
    }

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
    ) {
        fun distanceTo(position: Position) =
            distanceMeters(latitude, longitude, position.latitude, position.longitude)
    }

    companion object {
        const val SEARCH_AGAIN_METERS = 300.0
        const val SEARCH_AGAIN_MILLIS = 15 * 60_000L
        private const val FALLBACK_LANGUAGE = "en"
        private const val FIRST_PAUSE_MILLIS = 10_000L
        private const val LONGEST_PAUSE_MILLIS = 5 * 60_000L
        private const val MAX_SAVED = 50
        private const val FILE = "nearby.json"
        private val json = Json { ignoreUnknownKeys = true }
    }
}
