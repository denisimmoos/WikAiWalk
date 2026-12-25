package app.wikaiwalk.core.sights

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.isSame
import app.wikaiwalk.core.storage.TextStore
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/** What the app can say about the opening hours of a place. It never leaves the user guessing. */
sealed interface HoursState {
    data object Asking : HoursState

    /** In the format of OpenStreetMap, see [readableHours]. */
    data class Known(val hours: String, val seenAtMillis: Long) : HoursState

    /** OpenStreetMap knows the place without hours, or not at all. */
    data object Unknown : HoursState
    data class Failed(val problem: AiProblem, val detail: String? = null) : HoursState
}

/**
 * Asks once more for the one place the user is looking at, because the search for all sights around
 * leaves many out: it has only some kinds of places, and not every detail. Answers are saved for a week.
 */
class OpeningHours(
    private val client: GeoapifyClient,
    private val store: TextStore,
    private val clock: WallClock,
    private val background: CoroutineContext = EmptyCoroutineContext,
    private val key: () -> ApiKey?,
) {
    suspend fun of(place: Place): HoursState = withContext(background) {
        place.sight?.let { sight -> sight.openingHours?.let { return@withContext HoursState.Known(it, sight.seenAtMillis) } }
        val now = clock.epochMillis()
        val saved = load()
        saved.firstOrNull { it.place == place.article.key && now - it.askedAtMillis in 0 until ASK_AGAIN_MILLIS }?.let { return@withContext it.state() }
        try {
            val key = key() ?: throw AiException(AiProblem.NoKey)
            val placeId = place.sight?.placeId
            val found = client.details(placeId, place.article.latitude, place.article.longitude, key)
            // At a point there can also be a shop in the same house.
            val hours = found.firstOrNull { placeId != null || isSame(place.article, it) }?.openingHours
            val new = Saved(place.article.key, hours, now)
            store.write(FILE, Json.encodeToString((listOf(new) + load().filterNot { it.place == new.place }).take(MAX_SAVED)))
            new.state()
        } catch (e: AiException) {
            HoursState.Failed(e.problem, e.detail)
        }
    }

    private fun load(): List<Saved> = try {
        store.read(FILE)?.let { Json.decodeFromString<List<Saved>>(it) }.orEmpty()
    } catch (_: IllegalArgumentException) {
        emptyList() // A broken file only costs new requests.
    }

    @Serializable
    private data class Saved(val place: String, val hours: String?, val askedAtMillis: Long) {
        fun state() = if (hours == null) HoursState.Unknown else HoursState.Known(hours, askedAtMillis)
    }

    companion object {
        const val FILE = "opening-hours.json"
        private const val ASK_AGAIN_MILLIS = 7 * 24 * 3_600_000L
        private const val MAX_SAVED = 200
    }
}
