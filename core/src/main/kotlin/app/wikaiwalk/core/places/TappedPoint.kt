package app.wikaiwalk.core.places

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.Point
import app.wikaiwalk.core.map.ShownName
import app.wikaiwalk.core.map.isSameName
import app.wikaiwalk.core.sights.GeoapifyClient
import app.wikaiwalk.core.sights.Sight
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.math.roundToInt

/**
 * A place in the world that the user has tapped, and how far around it the finger and the name reach.
 * [name] is what the map says there, once it is read. The place may be known under the [otherNames] too.
 */
data class TappedPoint(
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int,
    val name: String? = null,
    val otherNames: Set<String> = emptySet(),
) {
    fun isCalled(title: String) = name != null && isSameName(name, title) || otherNames.any { isSameName(it, title) }
}

/** What the app says about a tap on the map where it has no pin. */
sealed interface TappedState {
    val point: TappedPoint

    data class Asking(override val point: TappedPoint) : TappedState

    /**
     * The nearest first, and never empty. With a [problem], only the name on the map is known, because
     * nobody could be asked.
     */
    data class Found(override val point: TappedPoint, val places: List<Place>, val problem: AiException? = null) : TappedState
    data class Nothing(override val point: TappedPoint) : TappedState

    /** Names of shops and restaurants are not on the map yet, so a tap can't mean one of them. */
    data class TooFar(override val point: TappedPoint) : TappedState
    data class Failed(override val point: TappedPoint, val problem: AiProblem, val detail: String?) : TappedState
}

/**
 * The map writes a name below its symbol. So the point that is asked for lies a little above the finger,
 * and [nameReach], in pixels, covers a name of two lines.
 */
fun MapView.tappedPoint(tap: Point, nameReach: Double, screen: MapScreen, name: ShownName? = null): TappedPoint {
    val middle = name?.point ?: tap
    val up = if (name?.isSymbol == true) 0.0 else nameReach / 4
    val at = moved(screen.width / 2 - middle.x, screen.height / 2 - (middle.y - up), screen)
    val radius = nameReach / pixels(1.0, at.latitude, screen)
    return TappedPoint(at.latitude, at.longitude, radius.coerceIn(SHORTEST_RADIUS, LONGEST_RADIUS).roundToInt(), name?.text, name?.others.orEmpty())
}

/** Finds out what the map shows at a point. Only a tap asks. */
class TappedPlaces(
    private val client: GeoapifyClient,
    private val background: CoroutineContext = EmptyCoroutineContext,
    private val key: () -> ApiKey?,
) {
    /**
     * A place that is already one of the [known] ones is that one, with its article. Distances are from
     * the user. When the point has a name, the answer is always the place with this name. If Geoapify is
     * slow then, [onSlow] gets what the map alone says. The answer that follows has the same key, unless
     * the place has an article.
     */
    suspend fun at(
        point: TappedPoint,
        userLatitude: Double,
        userLongitude: Double,
        known: List<Place>,
        onSlow: suspend (Place) -> Unit = {},
    ): TappedState = withContext(background) {
        if (point.name != null) return@withContext named(point, point.name, known) { onSlow(it.seenFrom(userLatitude, userLongitude)) }.let { (place, problem) ->
            TappedState.Found(point, listOf(place.seenFrom(userLatitude, userLongitude)), problem)
        }
        try {
            val key = key() ?: throw AiException(AiProblem.NoKey)
            val sights = client.at(point.latitude, point.longitude, point.radiusMeters, key)
            val places = nearestToMiddle(emptyList(), sights, userLatitude, userLongitude, point.latitude, point.longitude)
                .map { found -> known.firstOrNull { place -> found.sight?.let { isSame(place.article, it) } == true } ?: found }
                .distinctBy { it.article.key }
                .take(MOST)
            if (places.isEmpty()) TappedState.Nothing(point) else TappedState.Found(point, places)
        } catch (e: AiException) {
            TappedState.Failed(point, e.problem, e.detail)
        }
    }

    private suspend fun named(point: TappedPoint, name: String, known: List<Place>, onSlow: suspend (Place) -> Unit): Pair<Place, AiException?> {
        // The name can stand further away than the symbol, for example in the middle of a large house.
        val radius = point.radiusMeters * 2
        known.filter { it.article.distanceFrom(point.latitude, point.longitude) < radius && point.isCalled(it.article.title) }
            .minByOrNull { it.article.distanceFrom(point.latitude, point.longitude) }
            ?.let { return it to null }
        return try {
            val key = key() ?: throw AiException(AiProblem.NoKey)
            coroutineScope {
                var shown: Place? = null
                val waiting = launch {
                    delay(PATIENCE_MILLIS)
                    point.onlyName(name, null).let {
                        shown = it
                        onSlow(it)
                    }
                }
                // Asked at the same time, because the user is waiting. It costs one of 3,000 free credits a day.
                val town = async {
                    try {
                        client.townAt(point.latitude, point.longitude, key)
                    } catch (_: AiException) {
                        null // The place is known without it.
                    }
                }
                val found = client.at(point.latitude, point.longitude, radius, key).filter { point.isCalled(it.name) }
                    .minByOrNull { it.toArticle().distanceFrom(point.latitude, point.longitude) }
                if (found != null) {
                    town.cancel()
                    waiting.cancelAndJoin()
                    // The user goes on seeing the name from the map, also when it is in another language than the answer.
                    val title = if (isSameName(name, found.name)) found.name else name
                    val article = found.toArticle().copy(title = title).let { new -> shown?.let { new.copy(id = it.article.id) } ?: new }
                    (known.firstOrNull { isSame(it.article, found) } ?: Place(article, 0.0, sight = found)) to null
                } else {
                    // Streets, stops and new shops. The name is all there is, but the town helps a search.
                    val where = withTimeoutOrNull(LONGEST_TOWN_WAIT_MILLIS) { town.await() }
                    town.cancel()
                    waiting.cancelAndJoin()
                    point.onlyName(name, where) to null
                }
            }
        } catch (e: AiException) {
            point.onlyName(name, null) to e
        }
    }

    private fun TappedPoint.onlyName(name: String, town: String?) = placeWithOnlyName(name, latitude, longitude, town)

    companion object {
        /** From here on, the map shows the first names of buildings and restaurants. */
        const val LEAST_ZOOM = 15.5
        private const val MOST = 8

        /** Then the user sees the name with its buttons, and the rest comes later. */
        const val PATIENCE_MILLIS = 1_000L

        /** After the answer about the place. */
        const val LONGEST_TOWN_WAIT_MILLIS = 3_000L
    }
}

/** Nothing but a name is known. The same name nearby is the same place, also when the point is a little next to it. */
fun placeWithOnlyName(name: String, latitude: Double, longitude: Double, town: String?): Place {
    val where = String.format(Locale.ROOT, "%.2f %.2f", latitude, longitude)
    val sight = Sight(
        id = "$name $where".hashCode().toUInt().toLong() * 10 + 8,
        name = name,
        latitude = latitude,
        longitude = longitude,
        facts = listOf("$name."),
        url = "https://www.openstreetmap.org/?mlat=$latitude&mlon=$longitude#map=19/$latitude/$longitude",
        seenAtMillis = 0,
        town = town,
    )
    return Place(sight.toArticle(), 0.0, sight = sight)
}

/** The symbol of a large building stands in its middle, which is not where the map data has it. */
private const val SHORTEST_RADIUS = 25.0
private const val LONGEST_RADIUS = 150.0
