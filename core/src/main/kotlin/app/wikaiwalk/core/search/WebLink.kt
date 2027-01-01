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
    return webSearch(listOfNotNull(title, town, hours).joinToString(" "), settings)
}

/** With the search engine that the user has chosen. */
fun webSearch(words: String, settings: Settings) = WebLink(settings.searchAddress.replace(SEARCH_WORDS, encoded(words)), isWebsite = false)

/**
 * How to open Google Maps. Such links need no key and cost nothing. [app] is for
 * [its Android app](https://developer.android.com/guide/components/google-maps-intents), which searches
 * for a name around a point. [web] is for the browser when there is no such app. It
 * [wants a name with an address](https://developers.google.com/maps/documentation/urls/get-started),
 * so without one it gets the point.
 */
data class MapsLink(val app: String, val web: String) {
    companion object {
        fun of(place: Place, name: PlaceName?): MapsLink {
            val where = listOfNotNull(place.sight?.address, name?.town ?: place.sight?.town).filterNot { it == place.article.title }
            return of(place.article.latitude, place.article.longitude, place.article.title, where)
        }

        /** For a place of which nobody knows the point, in the browser or in the app if it takes such links. */
        fun search(words: String): String = "https://www.google.com/maps/search/?api=1&query=${encoded(words)}"

        /**
         * Leads the user there on foot. The app begins
         * [at once](https://developers.google.com/maps/documentation/urls/android-intents#launch-turn-by-turn-navigation), the browser shows the way.
         */
        fun walkTo(latitude: Double, longitude: Double): MapsLink {
            val point = String.format(Locale.ROOT, "%.5f,%.5f", latitude, longitude)
            return MapsLink("google.navigation:q=$point&mode=w", "https://www.google.com/maps/dir/?api=1&destination=${encoded(point)}&travelmode=walking")
        }

        /** [name] is null while nobody knows what is there. */
        fun of(latitude: Double, longitude: Double, name: String?, where: List<String> = emptyList()): MapsLink {
            val point = String.format(Locale.ROOT, "%.5f,%.5f", latitude, longitude)
            val words = name?.let { encoded((listOf(it) + where).joinToString(", ")) }
            return MapsLink(
                app = if (words == null) "geo:0,0?q=$point" else "geo:$point?z=18&q=$words",
                web = "https://www.google.com/maps/search/?api=1&query=" + if (words == null || where.isEmpty()) encoded(point) else words,
            )
        }
    }
}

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
