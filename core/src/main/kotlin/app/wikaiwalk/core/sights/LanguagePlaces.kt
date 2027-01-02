package app.wikaiwalk.core.sights

import app.wikaiwalk.core.location.distanceMeters
import java.io.IOException

/**
 * Which language people speak where, in countries with several. The file has towns with their language, close together
 * along the borders between the languages, and the nearest town decides. Right at such a border it can be wrong, so the
 * user can choose another one. It works without internet.
 */
object LanguagePlaces {
    private const val FILE = "/language-places.txt"

    private class Town(val language: String, val latitude: Double, val longitude: Double)

    private val towns: Map<String, List<Town>> by lazy {
        try {
            LanguagePlaces::class.java.getResourceAsStream(FILE)?.bufferedReader()?.use { it.readLines() }.orEmpty()
        } catch (_: IOException) {
            emptyList() // Then the first language of the country is shown.
        }.filterNot { it.startsWith("#") || it.isBlank() }.map { it.split(" ") }.groupBy({ it[0] }) { Town(it[1], it[2].toDouble(), it[3].toDouble()) }
    }

    /** Null when the country has only one language. */
    fun at(country: String, latitude: Double, longitude: Double): String? =
        towns[country]?.minByOrNull { distanceMeters(latitude, longitude, it.latitude, it.longitude) }?.language
}
