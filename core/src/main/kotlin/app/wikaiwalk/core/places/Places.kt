package app.wikaiwalk.core.places

import app.wikaiwalk.core.location.Direction
import app.wikaiwalk.core.location.bearing
import app.wikaiwalk.core.location.directionOf
import app.wikaiwalk.core.sights.Sight
import app.wikaiwalk.core.wiki.Article
import kotlin.math.abs

/** [direction] is null when the place is so close that the GPS can't tell it. */
data class Place(
    val article: Article,
    val distanceMeters: Double,
    /** Where it is from the user, in degrees clockwise from north. Null when it is right here. */
    val bearing: Double? = null,
    /** What OpenStreetMap knows about it. */
    val sight: Sight? = null,
) {
    /** Zero stands for a place of which nobody knows how far away it is, because the own position is unknown. */
    val isDistanceKnown: Boolean get() = distanceMeters > 0

    val direction: Direction? get() = bearing?.let(::directionOf)

    /**
     * Where it is for someone who walks to [way], so that north means ahead and west means on the left.
     * Null when the way is unknown, or the place so far away that a compass direction says more.
     */
    fun side(way: Double?): Direction? =
        if (way == null || bearing == null || distanceMeters > FURTHEST_SIDE_METERS) null else directionOf(bearing - way)
}

private const val FURTHEST_SIDE_METERS = 2_000

/** With distance and direction from here. */
fun Place.seenFrom(latitude: Double, longitude: Double): Place {
    val distance = article.distanceFrom(latitude, longitude)
    val bearing = bearing(latitude, longitude, article.latitude, article.longitude)
    return copy(distanceMeters = distance, bearing = bearing.takeIf { distance >= SHORTEST_DIRECTION_METERS })
}

/**
 * The places around a point, the nearest first. Towns, regions and battles come at the end, because
 * nobody can stand in front of them. Equal distances are sorted by id, so the order never jumps.
 */
fun nearestFirst(articles: List<Article>, latitude: Double, longitude: Double, sights: List<Sight> = emptyList()): List<Place> =
    withSights(withoutTownPoints(articles), sights)
        .map { (article, sight) -> Place(article, 0.0, sight = sight).seenFrom(latitude, longitude) }
        .sortedWith(compareBy<Place> { it.article.isBroad }.thenBy { it.distanceMeters }.thenBy { it.article.id })

/** A sight that has an article is added to it. The others become places of their own, each only once. */
private fun withSights(articles: List<Article>, sights: List<Sight>): List<Pair<Article, Sight?>> {
    if (sights.isEmpty()) return articles.map { it to null }
    val byArticle = sights.groupBy { sight -> articles.firstOrNull { isSame(it, sight) } }
    val alone = byArticle[null].orEmpty().fold(emptyList<Sight>()) { all, sight ->
        // OpenStreetMap often knows a building and the museum in it, or a point and its outline.
        val twin = all.firstOrNull { isSame(it.toArticle(), sight) } ?: return@fold all + sight
        if (twin.openingHours == null && sight.openingHours != null) all - twin + sight else all
    }
    // The same church can have hours at its door and none at its outline.
    return articles.map { article -> article to byArticle[article]?.let { same -> same.firstOrNull { it.openingHours != null } ?: same.first() } } +
        alone.map { it.toArticle() to it }
}

internal fun isSame(article: Article, sight: Sight): Boolean {
    if (article.wikidataId != null && sight.wikidataId != null) return article.wikidataId == sight.wikidataId
    if (sight.wikipedia == "${article.language}:${article.title}") return true
    // For every position, each article is compared with each sight, and the names cost the most.
    return abs(article.latitude - sight.latitude) < SAME_NAME_DEGREES && article.distanceFrom(sight.latitude, sight.longitude) < SAME_NAME_METERS &&
        plain(article.title) == plain(sight.name)
}

/** `Rathaus` and `Rathaus Beispielstadt` can be the same place, or not. */
internal fun isSimilar(article: Article, sight: Sight): Boolean {
    val (short, long) = listOf(plain(article.title), plain(sight.name)).sortedBy { it.length }
    return short.length >= SHORTEST_NAME && short in long
}

/** `St. Martin (Rheintal)` and `St Martin` are the same name. */
internal fun plain(name: String) = name.substringBefore(" (").lowercase().filter(Char::isLetterOrDigit)

/**
 * Articles about an event or a club often carry the exact point of their town. Next to a town, only
 * buildings and landmarks stay. At other points all stay: a church and its famous fresco can share one.
 */
private fun withoutTownPoints(articles: List<Article>): List<Article> = articles
    .groupBy { it.latitude to it.longitude }
    .flatMap { (_, sharing) ->
        if (sharing.none { it.isBroad }) sharing else sharing.filter { it.isBroad || it.placeType in SIGHT_TYPES }
    }

private const val SAME_NAME_METERS = 200

/** A little more than [SAME_NAME_METERS]. */
private const val SAME_NAME_DEGREES = 0.002
private const val SHORTEST_NAME = 4
private const val SHORTEST_DIRECTION_METERS = 20
private val SIGHT_TYPES = setOf("landmark", "building")
