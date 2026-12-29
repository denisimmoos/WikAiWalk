package app.wikaiwalk.core.photo

import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.Point
import app.wikaiwalk.core.places.Names
import app.wikaiwalk.core.wiki.Article
import kotlin.math.hypot

/** Photos that were taken close to each other. */
data class PhotoGroup(
    /** The middle of them. Null for the photos of which nobody knows where they were taken. */
    val spot: Spot?,
    val photos: List<Photo>,
    /** Of the place or the object that most of them show. Null when they show none yet. */
    val name: String?,
    /** From the user to the [spot]. Null while the position is unknown. */
    val meters: Double? = null,
    /** A sight next to it, for a group without a [name]. */
    val near: String? = null,
)

/** Its own position, or else that of its place. */
val Photo.whereabouts: Spot? get() = spot ?: takenAt ?: (place?.article ?: thing?.article)?.let { Spot.of(it.latitude, it.longitude) }

/**
 * The group closest to the [user] comes first, and then always the one closest to the group before. Without the
 * user, the newest photo is the beginning. Photos without a position come at the end. [known] are sights that
 * the app has found already, so nobody is asked for a name.
 */
fun List<Photo>.closeTogether(user: Spot?, known: List<Article> = emptyList(), names: Names = Names()): List<PhotoGroup> {
    val bySpot = filter { it.whereabouts != null }.groupBy { checkNotNull(it.whereabouts) }
    val nowhere = filter { it.whereabouts == null }
    val left = bySpot.keys.toMutableSet()
    val groups = mutableListOf<PhotoGroup>()
    // Where most photos were taken is the middle of a group, so that one doesn't cut the other in two.
    val neighbours = bySpot.keys.associateWith { spot -> bySpot.keys.filter { it.metersTo(spot) <= CLOSE_METERS } }
    for ((middle, close) in neighbours.entries.sortedByDescending { (_, close) -> close.sumOf { bySpot.getValue(it).size } }) {
        if (middle !in left) continue
        val here = close.filter { it in left }.toSet()
        left -= here
        val center = Spot(here.map { it.latitude }.average(), here.map { middle.longitude + east(middle, it) }.average())
        groups += filter { it.whereabouts in here }.let { PhotoGroup(center, it, it.commonName(names), user?.metersTo(center)) }
    }
    val ordered = mutableListOf<PhotoGroup>()
    var from = user ?: firstNotNullOfOrNull { it.whereabouts }
    while (groups.isNotEmpty()) {
        val next = groups.minBy { group -> from?.let { group.spot?.metersTo(it) } ?: 0.0 }
        groups -= next
        ordered += if (next.name != null) next else next.copy(near = next.spot?.let { spot -> known.closestTo(spot)?.let(names::of) })
        from = next.spot
    }
    return if (nowhere.isEmpty()) ordered else ordered + PhotoGroup(null, nowhere, null)
}

private fun List<Article>.closestTo(spot: Spot) = filter { !it.isBroad }.map { it to it.distanceFrom(spot.latitude, spot.longitude) }
    .filter { it.second < NEAR_METERS }.minByOrNull { it.second }?.first

/** A round marker on a small map, for one group or for several that would lie on top of each other. */
data class GroupMarker(val at: Point, val count: Int, /** The first of its groups. */ val group: Int)

/** So that every marker can be read and tapped, however far the map shows. [size] is that of a marker in pixels. */
fun List<PhotoGroup>.markers(view: MapView, screen: MapScreen, size: Double): List<GroupMarker> {
    val markers = mutableListOf<GroupMarker>()
    forEachIndexed { index, group ->
        val at = group.spot?.let { view.onScreen(it.latitude, it.longitude, screen) } ?: return@forEachIndexed
        val same = markers.indexOfFirst { hypot(it.at.x - at.x, it.at.y - at.y) < size }
        if (same < 0) markers += GroupMarker(at, group.photos.size, index) else markers[same] = markers[same].let { it.copy(count = it.count + group.photos.size) }
    }
    return markers
}

/** All groups are on it. Null when nobody knows where any of them is. */
fun List<PhotoGroup>.view(screen: MapScreen): MapView? {
    val spots = mapNotNull { it.spot }.ifEmpty { return null }
    fun middle(of: (Spot) -> Double) = (spots.minOf(of) + spots.maxOf(of)) / 2
    return spots.fold(MapView.of(middle { it.latitude }, middle { it.longitude })) { view, it -> view.showing(it.latitude, it.longitude, screen) }
}

/** A place before an object, because it says where this is. */
private fun List<Photo>.commonName(names: Names): String? {
    fun most(names: List<String>) = names.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    return most(mapNotNull { photo -> photo.place?.article?.takeIf { photo.thing == null }?.let(names::of) })
        ?: most(mapNotNull { it.thing?.name?.ifEmpty { null } })
}

fun Spot.metersTo(other: Spot): Double = distanceMeters(latitude, longitude, other.latitude, other.longitude)

/** In degrees, the short way, also across the date line. */
private fun east(from: Spot, to: Spot) = (to.longitude - from.longitude + 540) % 360 - 180

private const val CLOSE_METERS = 150.0
private const val NEAR_METERS = 500.0
