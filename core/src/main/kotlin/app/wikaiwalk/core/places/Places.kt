package app.wikaiwalk.core.places

import app.wikaiwalk.core.location.Direction
import app.wikaiwalk.core.location.direction
import app.wikaiwalk.core.wiki.Article

/** [direction] is null when the place is so close that the GPS can't tell it. */
data class Place(val article: Article, val distanceMeters: Double, val direction: Direction? = null)

/**
 * The places around a point, the nearest first. Towns, regions and battles come at the end, because
 * nobody can stand in front of them. Equal distances are sorted by id, so the order never jumps.
 */
fun nearestFirst(articles: List<Article>, latitude: Double, longitude: Double): List<Place> =
    withoutTownPoints(articles)
        .map {
            val distance = it.distanceFrom(latitude, longitude)
            val direction = direction(latitude, longitude, it.latitude, it.longitude)
            Place(it, distance, direction.takeIf { distance >= SHORTEST_DIRECTION_METERS })
        }
        .sortedWith(compareBy<Place> { it.article.isBroad }.thenBy { it.distanceMeters }.thenBy { it.article.id })

/**
 * Articles about an event or a club often carry the exact point of their town. Next to a town, only
 * buildings and landmarks stay. At other points all stay: a church and its famous fresco can share one.
 */
private fun withoutTownPoints(articles: List<Article>): List<Article> = articles
    .groupBy { it.latitude to it.longitude }
    .flatMap { (_, sharing) ->
        if (sharing.none { it.isBroad }) sharing else sharing.filter { it.isBroad || it.placeType in SIGHT_TYPES }
    }

private const val SHORTEST_DIRECTION_METERS = 20
private val SIGHT_TYPES = setOf("landmark", "building")
