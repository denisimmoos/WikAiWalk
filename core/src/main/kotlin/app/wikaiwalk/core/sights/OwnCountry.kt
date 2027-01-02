package app.wikaiwalk.core.sights

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import app.wikaiwalk.core.wiki.CountrySource
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The country in which the user stands, as Geoapify names it, for example `CH`. The borders in the app are up to 1 km
 * wrong, and in a town at a border that is the other country. So Geoapify is asked, for one credit. Away from all
 * borders, its answer counts for the whole country and is never asked for again.
 */
class OwnCountry(private val client: GeoapifyClient, private val store: TextStore, private val borders: CountrySource) {
    /** Null when Geoapify knows none there, for example at sea. */
    @Throws(AiException::class)
    suspend fun at(latitude: Double, longitude: Double, key: () -> ApiKey): String? {
        val here = borders.at(latitude, longitude)
        val saved = store.saved<List<Known>>(FILE).orEmpty()
        saved.firstOrNull { it.isSame(latitude, longitude, here) }?.let { return it.country }
        val country = client.countryAt(latitude, longitude, key()) ?: return null
        store.write(FILE, Json.encodeToString((listOf(Known(latitude, longitude, country)) + saved).take(MAX_SAVED)))
        return country
    }

    private fun Known.isSame(latitude: Double, longitude: Double, here: List<String>) =
        distanceMeters(this.latitude, this.longitude, latitude, longitude) < SAME_METERS || here.size == 1 && borders.at(this.latitude, this.longitude) == here

    @Serializable
    private data class Known(val latitude: Double, val longitude: Double, val country: String)

    companion object {
        const val FILE = "own-country.json"

        /** At a border, a few steps can lead into the other country. */
        private const val SAME_METERS = 30
        private const val MAX_SAVED = 50
    }
}
