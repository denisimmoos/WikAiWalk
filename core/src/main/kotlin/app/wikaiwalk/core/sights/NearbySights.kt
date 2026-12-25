package app.wikaiwalk.core.sights

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.storage.TextStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** [problem] says why there are no new ones. The [sights] can be saved ones then. */
data class SightsState(val sights: List<Sight> = emptyList(), val problem: AiProblem? = null, val detail: String? = null)

/**
 * The sights around the user, as an extra to the articles. Without a key there are none, and nothing
 * is said about it. Answers are saved for a week, because every question costs credits.
 */
class NearbySights(
    private val client: GeoapifyClient,
    private val store: TextStore,
    private val clock: Clock,
    private val wallClock: WallClock,
    private val key: suspend () -> ApiKey?,
) {
    private var searches: List<Search>? = null
    private var failures = 0
    private var notBeforeMillis = Long.MIN_VALUE
    private var lastSecret: String? = null
    private var lastFailure: AiException? = null

    /** While a search runs, older positions are dropped, so the next search uses the newest one. */
    fun around(positions: Flow<Position>): Flow<SightsState> = flow {
        positions.conflate().collect { emit(at(it)) }
    }.distinctUntilChanged()

    private suspend fun at(position: Position): SightsState {
        val key = key() ?: return SightsState()
        if (key.secret != lastSecret) {
            // The pauses were for the key before.
            lastSecret = key.secret
            failures = 0
            notBeforeMillis = Long.MIN_VALUE
            lastFailure = null
        }
        val saved = load().filter { it.distanceTo(position) < GeoapifyClient.RADIUS_METERS }.minByOrNull { it.distanceTo(position) }
        val isFresh = saved != null && saved.distanceTo(position) < SEARCH_AGAIN_METERS &&
            wallClock.epochMillis() - saved.savedAtMillis in 0 until SEARCH_AGAIN_MILLIS
        if (isFresh) return SightsState(saved.sights)
        if (clock.nowMillis() >= notBeforeMillis) {
            try {
                val sights = client.nearby(position.latitude, position.longitude, key)
                remember(Search(position.latitude, position.longitude, wallClock.epochMillis(), sights))
                failures = 0
                lastFailure = null
                return SightsState(sights)
            } catch (e: AiException) {
                lastFailure = e
                notBeforeMillis = clock.nowMillis() + (FIRST_PAUSE_MILLIS shl failures.coerceAtMost(5)).coerceAtMost(LONGEST_PAUSE_MILLIS)
                failures++
            }
        }
        return SightsState(saved?.sights.orEmpty(), lastFailure?.problem, lastFailure?.detail)
    }

    private fun load(): List<Search> = searches ?: run {
        val read = try {
            store.read(FILE)?.let { json.decodeFromString<List<Search>>(it) }
        } catch (_: IllegalArgumentException) {
            null // A broken file only costs new requests.
        }
        read.orEmpty().also { searches = it }
    }

    private fun remember(search: Search) {
        val here = Position(search.latitude, search.longitude, 0.0, 0)
        val all = (listOf(search) + load().filterNot { it.distanceTo(here) < SEARCH_AGAIN_METERS / 2 }).take(MAX_SAVED)
        searches = all
        store.write(FILE, json.encodeToString(all))
    }

    @Serializable
    private data class Search(val latitude: Double, val longitude: Double, val savedAtMillis: Long, val sights: List<Sight>) {
        fun distanceTo(position: Position) = distanceMeters(latitude, longitude, position.latitude, position.longitude)
    }

    companion object {
        const val FILE = "sights.json"
        const val SEARCH_AGAIN_METERS = 300.0
        const val SEARCH_AGAIN_MILLIS = 7 * 24 * 3_600_000L
        private const val FIRST_PAUSE_MILLIS = 10_000L
        private const val LONGEST_PAUSE_MILLIS = 5 * 60_000L
        private const val MAX_SAVED = 30
        private val json = Json { ignoreUnknownKeys = true }
    }
}
