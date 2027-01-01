package app.wikaiwalk.core.photo

import app.wikaiwalk.core.places.Names
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.search.MapsLink
import app.wikaiwalk.core.wiki.Article
import kotlin.math.roundToInt

/** Which photos become a postcard, and what stands below them. */
data class PostcardPlan(
    /** All that would do, the first picked one first. The others are for when it is gone from the phone. */
    val photos: List<Photo>,
    val title: String,
    /** What to describe. Null when the [note], if any, is all there is. */
    val article: Article?,
    /** What the AI or the sign said about an object without an article. */
    val note: String?,
    /** To the place, and never to where the user stood. Null when nobody knows where it is. */
    val mapLink: String?,
    /** In this country, which stands behind the title. Never the spot of the photo itself. */
    val country: Spot? = null,
)

/** One for each place and each named object, in the order in which the user has [picked] the photos. */
fun postcardsOf(picked: List<Photo>, names: Names = Names()): List<PostcardPlan> {
    val groups = mutableListOf<MutableList<Photo>>()
    for (photo in picked) {
        if (photo.isOpen || photo.thing?.name?.isEmpty() == true) continue
        (groups.firstOrNull { it.first().isSameSubjectAs(photo) } ?: mutableListOf<Photo>().also(groups::add)) += photo
    }
    return groups.map { planOf(it, names) }
}

/** For the line that says why there is no postcard. */
fun Photo.hasPostcard() = postcardsOf(listOf(this)).isNotEmpty()

private fun Photo.isSameSubjectAs(other: Photo): Boolean {
    if (thing == null) return other.thing == null && other.place?.let(::isOf) == true
    // Two with the same name from the user are the same thing.
    return thing.article?.key == other.thing?.article?.key && (thing.article != null || thing.name == other.thing?.name)
}

private fun planOf(photos: List<Photo>, names: Names): PostcardPlan {
    val photo = photos.first()
    val thing = photo.thing
    if (thing != null) return PostcardPlan(
        photos, thing.name,
        article = thing.article.takeIf { thing.isFromWikipedia },
        // The user has named it because the AI didn't know it, so its guess says nothing.
        note = if (thing.article == null) null else thing.line.ifBlank { thing.about }.ifBlank { null },
        // Without an article, the position of an object is that of the photo, and that is nobody's business.
        mapLink = mapLinkOf(photo) ?: thing.article?.takeIf { thing.isFromWikipedia }?.let { linkTo(it) },
        country = photo.place?.let(::spotIn),
    )
    val article = checkNotNull(photo.place).article
    return PostcardPlan(photos, names.of(article), article, note = null, mapLinkOf(photo), spotIn(checkNotNull(photo.place)))
}

private fun mapLinkOf(photo: Photo): String? = photo.place?.let(::mapLinkOf)

/** To the place in Google Maps. Null when nobody knows where it is. */
fun mapLinkOf(place: YourPlace): String? {
    val where = listOfNotNull(place.sight?.address, place.sight?.town)
    // A place without a pin can have the position of the user, so Google Maps gets only its name.
    return if (place.isTappedPoint) MapsLink.search((listOf(place.article.title) + where).distinct().joinToString(", ")) else linkTo(place.article, where)
}

/** To its article, or to what OpenStreetMap knows about it. Null when that would only show a position, which can be that of the user. */
fun readLinkOf(place: YourPlace): String? = place.article.url.takeUnless { place.isOnlyName || it.isBlank() }

/** Where the map of a postcard and its weather may be. Null when that could be where the user is, or when nobody knows it. */
fun spotOf(place: YourPlace): Spot? = if (place.isOnlyName) null else spotIn(place)

private fun spotIn(place: YourPlace) = Spot.of(place.article.latitude, place.article.longitude)

/** For the postcard of a place that was not shared from a photo. */
fun postcardOf(place: YourPlace, names: Names) = PostcardPlan(emptyList(), names.of(place.article), place.article, note = null, mapLinkOf(place), spotIn(place))

private fun linkTo(article: Article, where: List<String> = emptyList()): String? {
    // Zeros mean that there is no position.
    if (article.latitude == 0.0 && article.longitude == 0.0) return null
    return MapsLink.of(article.latitude, article.longitude, article.title, where.filterNot { it == article.title }).web
}

/** Where the photo lies inside of the frame, in points. The frame is [width] wide and [height] high. */
data class PhotoFrame(val width: Int, val height: Int, val left: Int, val top: Int, val photoWidth: Int, val photoHeight: Int) {
    companion object {
        /** It has the shape of the photo, so nothing is cut off. A panorama and a very tall picture get white around them. */
        fun of(width: Int, photoWidth: Int, photoHeight: Int): PhotoFrame {
            val shape = photoHeight.coerceAtLeast(1).toDouble() / photoWidth.coerceAtLeast(1)
            val height = (width * shape.coerceIn(FLATTEST, TALLEST)).roundToInt()
            val scale = minOf(width.toDouble() / photoWidth.coerceAtLeast(1), height.toDouble() / photoHeight.coerceAtLeast(1))
            val shownWidth = (photoWidth * scale).roundToInt().coerceIn(1, width)
            val shownHeight = (photoHeight * scale).roundToInt().coerceIn(1, height)
            return PhotoFrame(width, height, (width - shownWidth) / 2, (height - shownHeight) / 2, shownWidth, shownHeight)
        }

        private const val FLATTEST = 0.5

        /** A little more than the 16 to 9 of a phone. */
        private const val TALLEST = 1.8
    }
}
