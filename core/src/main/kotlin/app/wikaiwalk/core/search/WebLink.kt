package app.wikaiwalk.core.search

import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.settings.isSecureAddress
import java.net.URI
import java.net.URISyntaxException
import java.net.URLEncoder
import java.util.Locale

/** What the browser opens for a place: its own website, or a search for it. */
data class WebLink(val url: String, val isWebsite: Boolean)

/** [name] is what Wikidata says, or null as long as it hasn't answered. The search works without it. */
fun webLink(place: Place, name: PlaceName?, settings: Settings): WebLink {
    val website = listOfNotNull(name?.website, place.sight?.website).map { it.trim() }.firstOrNull(::isWebPage)
    if (website != null) return WebLink(website, isWebsite = true)
    val title = place.article.title
    // "Basel Minster Basel" would look strange.
    val town = (name?.town ?: place.sight?.town)?.takeIf { !title.contains(it, ignoreCase = true) }
    val hours = OPENING_HOURS[settings.language.substringBefore('-')].takeIf { !place.article.isBroad }
    val words = listOfNotNull(title, town, hours).joinToString(" ")
    return WebLink(settings.searchAddress.replace(SEARCH_WORDS, encoded(words)), isWebsite = false)
}

/**
 * Google Maps with this place, in its app or in the browser. [Such a link](https://developers.google.com/maps/documentation/urls/get-started)
 * needs no key and costs nothing. Google wants a name with an address. Without one, the point is safer
 * than a name that many places have.
 */
fun googleMapsLink(place: Place, name: PlaceName?): String {
    val article = place.article
    val where = listOfNotNull(place.sight?.address, name?.town ?: place.sight?.town)
    return if (where.isEmpty()) googleMapsLink(article.latitude, article.longitude) else googleMaps((listOf(article.title) + where).joinToString(", "))
}

fun googleMapsLink(latitude: Double, longitude: Double): String = googleMaps(String.format(Locale.ROOT, "%.5f,%.5f", latitude, longitude))

private fun googleMaps(words: String) = "https://www.google.com/maps/search/?api=1&query=${encoded(words)}"

/** Stands in the address of a search engine for what is searched. */
const val SEARCH_WORDS = "{search}"

/**
 * The address as it can be saved, or null when it is wrong. Many search engines end with `q=`, so the
 * placeholder is added there.
 */
fun searchAddressOf(typed: String): String? {
    val text = typed.trim()
    val address = if (SEARCH_WORDS !in text && text.endsWith('=')) text + SEARCH_WORDS else text
    // The words must not end up in the name of the server.
    val isBehindServer = '/' in address.substringBefore(SEARCH_WORDS).substringAfter("://")
    return address.takeIf { SEARCH_WORDS in it && isBehindServer && isSecureAddress(it.replace(SEARCH_WORDS, "x")) }
}

/** A plus sign means a space only behind the question mark, but `%20` does everywhere. */
private fun encoded(words: String) = URLEncoder.encode(words, "UTF-8").replace("+", "%20")

/** Old websites may still have no encryption. The browser decides about them. */
private fun isWebPage(url: String): Boolean = try {
    URI(url).let { it.scheme?.lowercase() in setOf("https", "http") && !it.host.isNullOrEmpty() }
} catch (_: URISyntaxException) {
    false
}

/** In other languages, the name and the town must do. */
private val OPENING_HOURS = mapOf(
    "en" to "opening hours",
    "de" to "Öffnungszeiten",
    "fr" to "horaires d'ouverture",
    "it" to "orari di apertura",
    "es" to "horario de apertura",
    "pt" to "horário de funcionamento",
    "nl" to "openingstijden",
)
