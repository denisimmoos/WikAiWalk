package app.wikaiwalk.core.sights

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import app.wikaiwalk.core.wiki.CountrySource
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException

enum class EmergencyService { Police, Ambulance, Fire }

/** Of one [country], two capital letters. [forAll] reaches all three services. [own] has only numbers that differ from it. */
data class EmergencyNumbers(val country: String, val forAll: String?, val own: Map<EmergencyService, String>) {
    /** What nobody could confirm. The app says so, because a wrong number is worse than none. */
    val missing get() = if (forAll != null) emptyList() else EmergencyService.entries - own.keys
}

/** What the list shows. [forAll] is the number that reaches everything in all [countries]. Then [each] has only what is left. */
data class EmergencyPage(val countries: List<String>, val forAll: String?, val each: List<EmergencyNumbers>, /** When the user was there. Null for right now. */ val seenAtMillis: Long? = null, /** The user has chosen the country. */ val isChosen: Boolean = false)

/** From a file in the app, so it works without internet. How each number was checked is in `docs/EMERGENCY_NUMBERS.md`. */
object EmergencyNumberList {
    private const val FILE = "/emergency-numbers.txt"

    private val all: Map<String, EmergencyNumbers> by lazy {
        try {
            EmergencyNumberList::class.java.getResourceAsStream(FILE)?.bufferedReader()?.use { it.readLines() }.orEmpty()
        } catch (_: IOException) {
            emptyList() // Then the app says that it knows no number.
        }.filterNot { it.startsWith("#") || it.isBlank() }.map { line ->
            val parts = line.split(" ")
            val numbers = parts.drop(1).map { number -> number.takeIf { it != "-" } }
            EmergencyNumbers(parts[0], numbers[0], EmergencyService.entries.mapNotNull { service -> numbers[service.ordinal + 1]?.let { service to it } }.toMap())
        }.associateBy { it.country }
    }

    val countries: Set<String> get() = all.keys

    /** Without any number when none could be confirmed. */
    fun of(country: String) = all[country] ?: EmergencyNumbers(country, null, emptyMap())

    /** Near a border there are several [countries]. */
    fun page(countries: List<String>, seenAtMillis: Long? = null): EmergencyPage {
        val each = countries.map(::of)
        val shared = each.map { it.forAll }.distinct().singleOrNull()
        return EmergencyPage(countries, shared, if (shared == null) each else each.filter { it.own.isNotEmpty() }, seenAtMillis)
    }
}

/** Remembers the last country, for when there is no position. Only the country and the time are saved, and only on the phone. */
class EmergencyCountries(private val borders: CountrySource, private val store: TextStore, private val clock: WallClock) {
    /** The country of the point, and its neighbours when a border is close. */
    fun at(latitude: Double, longitude: Double): List<String> {
        val point = latitude to longitude
        // The screen asks again and again while the user stands still, and looking through all borders takes a moment.
        found?.takeIf { it.first == point }?.let { return it.second }
        val isBonaire = BONAIRE.any { (south, west) -> latitude - south in 0.0..0.5 && longitude - west in 0.0..0.6 }
        return (if (isBonaire) listOf("BQ") else borders.at(latitude, longitude)).also { found = point to it }
    }

    @Volatile
    private var found: Pair<Pair<Double, Double>, List<String>>? = null

    /** Called with every position. Looks only from time to time. */
    fun on(latitude: Double, longitude: Double) {
        val now = clock.epochMillis()
        if (now - checkedAtMillis in 0 until CHECK_AGAIN_MILLIS) return
        checkedAtMillis = now
        save(at(latitude, longitude), now)
    }

    fun save(countries: List<String>, atMillis: Long) {
        if (countries.isNotEmpty()) store.write(FILE, Json.encodeToString(Seen(countries, atMillis)))
    }

    fun last(): Pair<List<String>, Long>? = store.saved<Seen>(FILE)?.takeIf { it.countries.isNotEmpty() }?.let { it.countries to it.atMillis }

    @Volatile
    private var checkedAtMillis = Long.MIN_VALUE / 2

    @Serializable
    private data class Seen(val countries: List<String>, val atMillis: Long)

    companion object {
        const val FILE = "last-country.json"
        private const val CHECK_AGAIN_MILLIS = 10 * 60_000L

        /** Bonaire, and Saba with Sint Eustatius. The file with the borders counts them as the Netherlands, which has another number. South and west. */
        private val BONAIRE = listOf(11.95 to -68.5, 17.4 to -63.3)
    }
}
