package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.location.distanceMeters
import kotlinx.serialization.Serializable

@Serializable
data class Article(
    val id: Long,
    val language: String,
    val title: String,
    val latitude: Double,
    val longitude: Double,
    /** Visits in the last 30 days. Null means unknown, which is not the same as none. */
    val visits: Long?,
    val lengthBytes: Int,
    val url: String,
    val revision: Long,
    val imageUrl: String? = null,
    /** What Wikipedia says the coordinates belong to, for example `landmark`, `city` or `event`. */
    val placeType: String? = null,
) {
    /** The same number can mean another article in another language. */
    val key: String get() = "$language:$id"

    fun distanceFrom(latitude: Double, longitude: Double): Double =
        distanceMeters(latitude, longitude, this.latitude, this.longitude)
}
