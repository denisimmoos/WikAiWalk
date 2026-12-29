package app.wikaiwalk.core.sights

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.KeyTester
import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.storage.Meter
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.tolerantJson
import app.wikaiwalk.core.usage.Allowance
import app.wikaiwalk.core.usage.takeOrFail
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.net.URLEncoder
import java.time.ZoneOffset
import java.util.Locale

/** The credits of a day. Geoapify doesn't say when its day begins, so this one is by world time. */
class CreditMeter(store: TextStore, clock: WallClock) :
    Meter(store, clock, FILE, ZoneOffset.UTC, whenBroken = 0, isDaily = true) {
    companion object {
        const val FILE = "geoapify-credits.json"

        /** What is free. More would cost nothing at once, but Geoapify could block the key. */
        const val LIMIT = 3000L
    }
}

/** Asks Geoapify for the sights of OpenStreetMap, with the user's own key. */
class GeoapifyClient(
    private val http: HttpClient,
    private val meter: CreditMeter,
    private val allowance: Allowance,
    private val clock: WallClock,
) : KeyTester {
    /** The nearest ones. Every number of [MOST] places costs one credit for each 20. */
    @Throws(AiException::class)
    suspend fun nearby(latitude: Double, longitude: Double, key: ApiKey): List<Sight> = ask(latitude, longitude, MOST, key)

    /** What stands right around this point, of more kinds than [nearby]. It costs two credits. */
    @Throws(AiException::class)
    suspend fun closeTo(latitude: Double, longitude: Double, key: ApiKey): List<Sight> =
        ask(latitude, longitude, MOST_CLOSE, key, CLOSE_CATEGORIES, CLOSE_METERS)

    /**
     * Everything with a name at a point that the user has tapped on the map, the nearest first: also
     * restaurants, shops and hotels. It costs one credit.
     */
    @Throws(AiException::class)
    suspend fun at(latitude: Double, longitude: Double, radiusMeters: Int, key: ApiKey): List<Sight> =
        ask(latitude, longitude, PLACES_PER_CREDIT, key, ALL_CATEGORIES, radiusMeters, isExact = true)

    /** Each is null when it isn't known. */
    data class Address(val street: String?, val town: String?)

    /** The town at this point, or null. It costs one credit. */
    @Throws(AiException::class)
    suspend fun townAt(latitude: Double, longitude: Double, key: ApiKey): String? = addressAt(latitude, longitude, key)?.town

    /** The address next to this point, or null. It costs one credit. */
    @Throws(AiException::class)
    suspend fun addressAt(latitude: Double, longitude: Double, key: ApiKey): Address? =
        properties(REVERSE_ADDRESS, mapOf("lat" to "$latitude", "lon" to "$longitude"), credits = 1, key).firstOrNull()?.let { Address(it.street?.trim()?.ifEmpty { null }, it.city) }

    /**
     * The names of everything within [radiusMeters], of every kind, the nearest first. The other questions leave out
     * what has no category at Geoapify, for example a dance hall. It costs one credit.
     */
    @Throws(AiException::class)
    suspend fun namesAt(latitude: Double, longitude: Double, radiusMeters: Int, key: ApiKey): List<String> =
        properties(REVERSE_ADDRESS, mapOf("lat" to "$latitude", "lon" to "$longitude", "type" to "amenity", "limit" to "$MOST_NAMES"), credits = 1, key)
            .map { it to distanceMeters(latitude, longitude, it.lat, it.lon) }.filter { it.second <= radiusMeters }.sortedBy { it.second }
            .mapNotNull { (thing, _) -> thing.name?.trim()?.ifEmpty { null } }.distinct()

    /** At the Eiffel Tower, never at the position of the user. */
    override suspend fun test(key: ApiKey): AiException? = try {
        ask(48.8584, 2.2945, 1, key)
        null
    } catch (e: AiException) {
        e
    }

    /**
     * Everything about the place with the [placeId], or about the smallest thing at this point, which
     * can also be a shop in the house or a part of the town. It costs one credit.
     */
    @Throws(AiException::class)
    suspend fun details(placeId: String?, latitude: Double, longitude: Double, key: ApiKey): List<Sight> = ask(
        DETAILS_ADDRESS,
        if (placeId != null) mapOf("id" to placeId) else mapOf("lat" to "$latitude", "lon" to "$longitude"),
        credits = 1,
        key,
    )

    private suspend fun ask(
        latitude: Double,
        longitude: Double,
        most: Int,
        key: ApiKey,
        categories: String = CATEGORIES,
        radiusMeters: Int = RADIUS_METERS,
        isExact: Boolean = false,
    ): List<Sight> {
        // Four decimals are about 10 m. More is nobody's business, unless a finger points at something.
        val here = String.format(Locale.ROOT, if (isExact) "%.5f,%.5f" else "%.4f,%.4f", longitude, latitude)
        val parameters = mapOf(
            "categories" to categories,
            "conditions" to "named",
            "filter" to "circle:$here,$radiusMeters",
            "bias" to "proximity:$here",
            "limit" to "$most",
        )
        return ask(ADDRESS, parameters, (most + PLACES_PER_CREDIT - 1L) / PLACES_PER_CREDIT, key)
    }

    private suspend fun ask(address: String, parameters: Map<String, String>, credits: Long, key: ApiKey): List<Sight> =
        properties(address, parameters, credits, key).mapNotNull { it.toSight(clock.epochMillis()) }

    private suspend fun properties(address: String, parameters: Map<String, String>, credits: Long, key: ApiKey): List<Properties> {
        if (!allowance.isOn) throw AiException(AiProblem.SwitchedOff)
        meter.takeOrFail(credits, allowance)
        val url = "$address?" + (parameters + ("apiKey" to key.secret)).entries.joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, "UTF-8")}" }
        val answer = try {
            withTimeoutOrNull(LONGEST_WAIT_MILLIS) { http.get(url) } ?: throw AiException(AiProblem.TooSlow)
        } catch (_: IOException) {
            throw AiException(AiProblem.NoConnection) // Without the cause, which could contain the address with the key.
        }
        if (answer.status != 200) {
            // Nothing was found, so nothing is charged. A lost answer stays in the count.
            meter.correct(credits, 0)
            throw problem(answer, key)
        }
        return try {
            tolerantJson.decodeFromString<Answer>(answer.body).features.map { it.properties }
        } catch (_: IllegalArgumentException) {
            throw AiException(AiProblem.Unclear)
        }
    }

    private fun problem(answer: HttpAnswer, key: ApiKey): AiException {
        val message = try {
            tolerantJson.decodeFromString<Failure>(answer.body).message
        } catch (_: IllegalArgumentException) {
            null
        }
        return AiException(AiProblem.of(answer.status), key.hideIn(message))
    }

    @Serializable
    private data class Failure(val message: String? = null)

    @Serializable
    private data class Answer(val features: List<Feature>)

    @Serializable
    private data class Feature(val properties: Properties)

    @Serializable
    private data class Properties(
        val name: String? = null,
        @SerialName("place_id") val placeId: String? = null,
        val lat: Double,
        val lon: Double,
        val categories: List<String> = emptyList(),
        @SerialName("opening_hours") val openingHours: String? = null,
        val website: String? = null,
        val street: String? = null,
        val housenumber: String? = null,
        val city: String? = null,
        val datasource: Source? = null,
        @SerialName("wiki_and_media") val wiki: Wiki? = null,
    ) {
        fun toSight(now: Long): Sight? {
            val raw = datasource?.raw.orEmpty()
            fun tag(name: String) = (raw[name] as? JsonPrimitive)?.content?.trim()?.ifEmpty { null }
            // Small brass plates with the name of a person. In many towns there are hundreds of them.
            if (tag("memorial") == "stolperstein") return null
            val name = name?.trim()?.ifEmpty { null } ?: return null
            val number = tag("osm_id")?.toLongOrNull()
            val (type, digit) = TYPES[tag("osm_type")?.take(1)?.lowercase()] ?: (null to 9)
            // The documentation doesn't promise the number of OpenStreetMap for every place.
            val id = if (number != null && type != null) number * 10 + digit else (placeId ?: name).hashCode().toUInt().toLong() * 10 + 9
            val kind = categories.filter { it.startsWith("tourism.sights.") || it.startsWith("tourism.attraction.") || it.startsWith("entertainment.") }
                .maxByOrNull { it.count { letter -> letter == '.' } }
                ?.substringAfterLast('.')?.replace('_', ' ')
                ?: usualKind()
            val address = (street ?: tag("addr:street"))?.let { listOfNotNull(it, housenumber ?: tag("addr:housenumber")).joinToString(" ") }
            return Sight(
                id = id,
                name = name,
                latitude = lat,
                longitude = lon,
                kind = kind,
                openingHours = openingHours ?: tag("opening_hours"),
                website = website ?: tag("website"),
                wikidataId = tag("wikidata") ?: wiki?.wikidata,
                wikipedia = tag("wikipedia") ?: wiki?.wikipedia,
                facts = listOfNotNull(
                    if (kind == null) "$name." else "$name. This is what it is: $kind.",
                    address?.let { "The address is $it." },
                    tag("start_date")?.let { "It dates from $it." },
                    (tag("artist_name") ?: tag("architect"))?.let { "It was made by $it." },
                    tag("description")?.let { "Somebody wrote about it: $it" },
                    tag("inscription")?.let { "The inscription says: $it" },
                ),
                url = if (number != null && type != null) {
                    "https://www.openstreetmap.org/$type/$number"
                } else {
                    "https://www.openstreetmap.org/?mlat=$lat&mlon=$lon#map=19/$lat/$lon"
                },
                seenAtMillis = now,
                placeId = placeId,
                address = address,
                town = city ?: tag("addr:city"),
            )
        }

        /** For example `italian restaurant` for `catering.restaurant.italian`, and `supermarket` for `commercial.supermarket`. */
        private fun usualKind(): String? {
            val parts = categories.map { it.split('.') }.filter { it.size > 1 && it.first() in EVERYDAY }.maxByOrNull { it.size } ?: return null
            val words = if (parts.first() == "catering") parts.drop(1).reversed() else parts.takeLast(1)
            return words.joinToString(" ").replace('_', ' ')
        }
    }

    @Serializable
    private data class Source(val raw: Map<String, JsonElement> = emptyMap())

    @Serializable
    private data class Wiki(val wikidata: String? = null, val wikipedia: String? = null)

    companion object {
        const val ADDRESS = "https://api.geoapify.com/v2/places"
        const val DETAILS_ADDRESS = "https://api.geoapify.com/v2/place-details"
        const val REVERSE_ADDRESS = "https://api.geoapify.com/v1/geocode/reverse"
        const val RADIUS_METERS = 1000
        const val MOST = 100
        private const val MOST_CLOSE = 40
        private const val CLOSE_METERS = 250
        private const val MOST_NAMES = 20
        private const val PLACES_PER_CREDIT = 20
        private const val CATEGORIES = "tourism.attraction,tourism.sights,heritage,entertainment.museum," +
            "entertainment.culture,entertainment.zoo,entertainment.aquarium,entertainment.planetarium"
        private const val CLOSE_CATEGORIES = "tourism,heritage,religion,entertainment,leisure,education,office"
        private val EVERYDAY = setOf(
            "accommodation", "activity", "airport", "commercial", "catering", "education", "childcare", "entertainment", "healthcare",
            "leisure", "office", "pet", "production", "rental", "service", "tourism", "religion", "camping", "beach",
        )

        /** Those that the documentation names, without roads, rails and mere buildings. */
        private val ALL_CATEGORIES = (EVERYDAY + "heritage").joinToString(",")
        private const val LONGEST_WAIT_MILLIS = 20_000L

        /** OpenStreetMap counts points, lines and groups separately. */
        private val TYPES = mapOf("n" to ("node" to 1), "w" to ("way" to 2), "r" to ("relation" to 3))
    }
}
