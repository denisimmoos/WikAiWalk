package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.map.MapView
import kotlinx.serialization.Serializable

/** What the user has searched for by its name. The [description] is a few words of Wikipedia, for example "City in Italy", or empty. */
@Serializable
data class FoundPlace(val article: Article, val description: String = "") {
    /** The map only goes there and lists its places. A battle has a point too, but nobody looks around in it. */
    val isArea: Boolean get() = article.isBroad && article.placeType != "event"

    /** How close the map goes. */
    val zoom: Double
        get() = if (!isArea) MapView.START_ZOOM else when (article.placeType) {
            "country" -> 5.0
            "adm1st", "state" -> 7.0
            "adm2nd" -> 9.0
            "adm3rd" -> 12.0
            else -> 14.0
        }
}
