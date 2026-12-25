package app.wikaiwalk.core.places

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.Point
import app.wikaiwalk.core.sights.GeoapifyClient
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.math.roundToInt

/** A place in the world that the user has tapped, and how far around it the finger and the name reach. */
data class TappedPoint(val latitude: Double, val longitude: Double, val radiusMeters: Int)

/** What the app says about a tap on the map where it has no pin. */
sealed interface TappedState {
    val point: TappedPoint

    data class Asking(override val point: TappedPoint) : TappedState

    /** The nearest first, and never empty. */
    data class Found(override val point: TappedPoint, val places: List<Place>) : TappedState
    data class Nothing(override val point: TappedPoint) : TappedState

    /** Names of shops and restaurants are not on the map yet, so a tap can't mean one of them. */
    data class TooFar(override val point: TappedPoint) : TappedState
    data class Failed(override val point: TappedPoint, val problem: AiProblem, val detail: String?) : TappedState
}

/**
 * The map writes a name below its symbol. So the point that is asked for lies a little above the finger,
 * and [nameReach], in pixels, covers a name of two lines.
 */
fun MapView.tappedPoint(tap: Point, nameReach: Double, screen: MapScreen): TappedPoint {
    val at = moved(screen.width / 2 - tap.x, screen.height / 2 - (tap.y - nameReach / 4), screen)
    val radius = nameReach / pixels(1.0, at.latitude, screen)
    return TappedPoint(at.latitude, at.longitude, radius.coerceIn(SHORTEST_RADIUS, LONGEST_RADIUS).roundToInt())
}

/** Finds out what the map shows at a point. Only a tap asks. */
class TappedPlaces(
    private val client: GeoapifyClient,
    private val background: CoroutineContext = EmptyCoroutineContext,
    private val key: () -> ApiKey?,
) {
    /** A place that is already one of the [known] ones is that one, with its article. Distances are from the user. */
    suspend fun at(point: TappedPoint, userLatitude: Double, userLongitude: Double, known: List<Place>): TappedState = withContext(background) {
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

    companion object {
        /** From here on, the map shows the first names of buildings and restaurants. */
        const val LEAST_ZOOM = 15.5
        private const val MOST = 8
    }
}

/** The symbol of a large building stands in its middle, which is not where the map data has it. */
private const val SHORTEST_RADIUS = 25.0
private const val LONGEST_RADIUS = 150.0
