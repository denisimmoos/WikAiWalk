package app.wikaiwalk.core.sights

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.RetryPause
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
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
    clock: Clock,
    private val wallClock: WallClock,
    private val isConnected: () -> Boolean = { true },
    /** What is in an area that the user has saved. */
    private val inArea: (Position) -> List<Sight>? = { null },
    private val key: suspend () -> ApiKey?,
) {
    private var searches: List<Search>? = null
    private val pause = RetryPause(clock, isConnected)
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
            pause.reset()
            lastFailure = null
        }
        val saved = load().filter { it.distanceTo(position) < GeoapifyClient.RADIUS_METERS }.minByOrNull { it.distanceTo(position) }
        val isFresh = saved != null && saved.distanceTo(position) < SEARCH_AGAIN_METERS &&
            wallClock.epochMillis() - saved.savedAtMillis in 0 until SEARCH_AGAIN_MILLIS
        if (isFresh) return SightsState(saved.sights)
        if (!isConnected()) inArea(position)?.let { return SightsState(it) }
        if (pause.isOver) {
            try {
                val sights = client.nearby(position.latitude, position.longitude, key)
                remember(Search(position.latitude, position.longitude, wallClock.epochMillis(), sights))
                pause.reset()
                lastFailure = null
                return SightsState(sights)
            } catch (e: AiException) {
                lastFailure = e
                pause.begin()
            }
        }
        if (lastFailure?.problem == AiProblem.NoConnection) inArea(position)?.let { return SightsState(it) }
        return SightsState(saved?.sights.orEmpty(), lastFailure?.problem, lastFailure?.detail)
    }

    private fun load(): List<Search> = searches ?: run {
        // A broken file only costs new requests.
        store.saved<List<Search>>(FILE).orEmpty().also { searches = it }
    }

    private fun remember(search: Search) {
        val here = Position(search.latitude, search.longitude, 0.0, 0)
        val all = (listOf(search) + load().filterNot { it.distanceTo(here) < SEARCH_AGAIN_METERS / 2 }).take(MAX_SAVED)
        searches = all
        store.write(FILE, Json.encodeToString(all))
    }

    @Serializable
    private data class Search(val latitude: Double, val longitude: Double, val savedAtMillis: Long, val sights: List<Sight>) {
        fun distanceTo(position: Position) = distanceMeters(latitude, longitude, position.latitude, position.longitude)
    }

    companion object {
        const val FILE = "sights.json"
        const val SEARCH_AGAIN_METERS = 300.0
        const val SEARCH_AGAIN_MILLIS = 7 * 24 * 3_600_000L
        private const val MAX_SAVED = 30
    }
}
