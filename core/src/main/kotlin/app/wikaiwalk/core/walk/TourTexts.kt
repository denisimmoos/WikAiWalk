package app.wikaiwalk.core.walk

import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.photo.metersTo
import app.wikaiwalk.core.wiki.Article

/** One line on a postcard, with its link when anybody knows where the place is. */
data class NamedPlace(val name: String, val link: String?)

/**
 * The text below the picture of a tour. Other apps cut a long one, so the last places are left out, and never half
 * of a link. [ending] is always there, and [more] says how many are missing.
 */
fun linksText(title: String, places: List<NamedPlace>, ending: String, more: (Int) -> String, longest: Int = LONGEST_TEXT): String {
    val blocks = places.mapIndexed { index, place -> "${index + 1}. ${place.name}" + place.link?.let { "\n$it" }.orEmpty() }
    fun text(count: Int) = (listOf(title) + blocks.take(count) + listOfNotNull(more(blocks.size - count).takeIf { count < blocks.size }) + ending).joinToString("\n\n")
    return text((blocks.size downTo 0).firstOrNull { text(it).length <= longest } ?: 0)
}

/** Where other apps begin to cut, with a little to spare. */
private const val LONGEST_TEXT = 1_000

/** Up to [most] for the postcard: first one of each place, and then the others, in the order of the walk. */
fun photosForCard(photos: List<Photo>, most: Int = 3): List<Photo> {
    val first = photos.distinctBy { photo -> photo.place?.article?.key ?: photo.thing?.name ?: photo.id }
    return (first + (photos - first.toSet())).take(most).sortedBy(photos::indexOf)
}

/** The nearest town around there, for the first name of a tour. */
fun townNear(articles: List<Article>, spot: Spot): String? = articles
    // A battle can have its point in the middle of the town.
    .filter { it.isTown || it.isBroad && it.placeType !in NO_TOWN && !NAMES_OF_BATTLES.containsMatchIn(it.title) }
    .mapNotNull { town -> Spot.of(town.latitude, town.longitude)?.let { town to it.metersTo(spot) } }
    .filter { it.second <= TOWN_METERS }
    .minWithOrNull(compareBy({ !it.first.isTown }, { it.second }))?.first?.title

private const val TOWN_METERS = 15_000.0
private val NO_TOWN = setOf("event", "country", "state", "adm1st", "adm2nd")

/** For those that aren't marked as an event. */
private val NAMES_OF_BATTLES = Regex("""schlacht|gefecht|belagerung|krieg|\b(battle|siege|war|bataille|siège|guerre|battaglia|assedio|guerra|batalla|asedio)\b""", RegexOption.IGNORE_CASE)
