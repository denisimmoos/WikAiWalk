package app.wikaiwalk.core.sights

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.isSame
import app.wikaiwalk.core.places.isSimilar
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import app.wikaiwalk.core.wiki.Article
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
    data class Unknown(val isPlaceFound: Boolean) : HoursState
    data class Failed(val problem: AiProblem, val detail: String? = null) : HoursState
}

/**
 * Asks for the one place that the user has tapped, and never without a tap. Hours are saved for a
 * week. That there are none is saved for a day.
 */
class OpeningHours(
    private val client: GeoapifyClient,
    private val store: TextStore,
    private val clock: WallClock,
    private val background: CoroutineContext = EmptyCoroutineContext,
    /** The same place in an area that the user has saved. */
    private val inArea: (Article) -> Sight? = { null },
    private val key: () -> ApiKey?,
) {
    suspend fun of(place: Place): HoursState = withContext(background) {
        place.sight?.let { sight -> sight.openingHours?.let { return@withContext HoursState.Known(it, sight.seenAtMillis) } }
        val now = clock.epochMillis()
        val saved = load()
        saved.firstOrNull { it.place == place.article.key && it.isFresh(now) }?.let { return@withContext it.state() }
        try {
            val key = key() ?: throw AiException(AiProblem.NoKey)
            val found = find(place, key)
            val new = Saved(place.article.key, found?.openingHours, now, isPlaceFound = found != null)
            store.write(FILE, Json.encodeToString((listOf(new) + load().filterNot { it.place == new.place }).take(MAX_SAVED)))
            new.state()
        } catch (e: AiException) {
            inArea(place.article)?.let { sight -> sight.openingHours?.let { HoursState.Known(it, sight.seenAtMillis) } } ?: HoursState.Failed(e.problem, e.detail)
        }
    }

    /**
     * Wikipedia's point is often some steps away from the place on the map, and then Geoapify answers
     * with something else that is there. So the second question is what stands around it. At most five credits.
     */
    private suspend fun find(place: Place, key: ApiKey): Sight? {
        val article = place.article
        place.sight?.placeId?.let { return client.details(it, article.latitude, article.longitude, key).firstOrNull() }
        val atPoint = client.details(null, article.latitude, article.longitude, key).firstOrNull { isSame(article, it) }
        if (atPoint?.openingHours != null) return atPoint
        val around = client.closeTo(article.latitude, article.longitude, key)
        val same = around.filter { isSame(article, it) }
        same.firstOrNull { it.openingHours != null }?.let { return it }
        if (same.isNotEmpty()) {
            // The search doesn't promise hours. The details do.
            val id = same.firstNotNullOfOrNull { it.placeId }
            return id?.let { client.details(it, article.latitude, article.longitude, key).firstOrNull() } ?: same.first()
        }
        if (atPoint != null) return atPoint
        // Another name counts only when the details lead to the same article.
        for (id in around.filter { isSimilar(article, it) }.mapNotNull { it.placeId }.take(MOST_SIMILAR)) {
            client.details(id, article.latitude, article.longitude, key).firstOrNull { isSame(article, it) }?.let { return it }
        }
        return null
    }

    private fun load(): List<Saved> = store.saved<List<Saved>>(FILE).orEmpty() // A broken file only costs new requests.

    @Serializable
    private data class Saved(val place: String, val hours: String?, val askedAtMillis: Long, val isPlaceFound: Boolean) {
        fun isFresh(now: Long) = now - askedAtMillis in 0 until if (hours == null) ASK_AGAIN_FOR_NONE_MILLIS else ASK_AGAIN_MILLIS

        fun state() = if (hours == null) HoursState.Unknown(isPlaceFound) else HoursState.Known(hours, askedAtMillis)
    }

    companion object {
        const val FILE = "opening-hours-2.json" // The first one has many places without hours that have some.
        private const val ASK_AGAIN_MILLIS = 7 * 24 * 3_600_000L
        private const val ASK_AGAIN_FOR_NONE_MILLIS = 24 * 3_600_000L
        private const val MOST_SIMILAR = 2
        private const val MAX_SAVED = 200
    }
}
