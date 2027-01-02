package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.places.Symbol
import kotlinx.serialization.Serializable

@Serializable
data class Article(
    val id: Long,
    val language: String,
    val title: String,
    val latitude: Double,
    val longitude: Double,
    val url: String,
    val revision: Long,
    val imageUrl: String? = null,
    /** What Wikipedia says the coordinates belong to, for example `landmark`, `city` or `event`. */
    val placeType: String? = null,
    /** The place in Wikidata. It is the same in every language. */
    val wikidataId: String? = null,
    /** A town, a region or a battle, and nothing one can stand in front of. */
    val isBroad: Boolean = false,
    /** All that is known of a place without an article. Null means that there is an article. */
    val facts: List<String>? = null,
    /** For its pin. */
    val symbol: Symbol = Symbol.Place,
    /** A statue, a painting or a museum piece on a photo of the user. The map and the lists of places don't show it. */
    val isObject: Boolean = false,
    /** About a whole town or country, from Wikivoyage and not from Wikipedia. */
    val isVoyage: Boolean = false,
) {
    /** The same number can mean another article in another language. */
    val key: String get() = if (isVoyage) "voyage:$language:$id" else "$language:$id"

    val isFromWikipedia: Boolean get() = facts == null && !isVoyage

    /** Neither a stop of a tour nor one of "Your places". */
    val isOffMap: Boolean get() = isObject || isVoyage

    /** Of the broad ones, a town or village and no battle, canton or diocese. Authors don't mark all of them. */
    val isTown: Boolean get() = isBroad && (placeType == "city" || placeType == "adm3rd")

    fun distanceFrom(latitude: Double, longitude: Double): Double =
        distanceMeters(latitude, longitude, this.latitude, this.longitude)
}
