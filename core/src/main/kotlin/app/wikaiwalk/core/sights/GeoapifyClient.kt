package app.wikaiwalk.core.sights

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.KeyTester
import app.wikaiwalk.core.ai.askService
import app.wikaiwalk.core.ai.refusal
import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.storage.Meter
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.tolerantJson
import app.wikaiwalk.core.usage.Allowance
import app.wikaiwalk.core.usage.takeOrFail
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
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

    /**
     * The nearest ones of this [kind], the nearest first. Many have no name, so none is asked for. It costs one credit.
     * What only its owner may use is left out. With a [country], such as `CH`, only those in it.
     */
    @Throws(AiException::class)
    suspend fun amenities(kind: AmenityKind, latitude: Double, longitude: Double, radiusMeters: Int, key: ApiKey, country: String? = null): AmenitiesFound {
        val around = around(latitude, longitude, PLACES_PER_CREDIT, kind.category, radiusMeters, isExact = false)
        // Both must be true. Otherwise 20 from across the border could be all that comes.
        val inCountry = if (country == null) around else around + ("filter" to "${around["filter"]}|countrycode:${country.lowercase()}")
        val answer = properties(ADDRESS, inCountry + listOfNotNull(kind.condition?.let { "conditions" to it }), credits = 1, key)
        val amenities = answer.mapNotNull { it.toAmenity(kind) }
            // Nobody in a wheelchair may be sent to one of which that isn't known.
            .filter { kind != AmenityKind.AccessibleToilet || it.wheelchair == WheelchairAccess.Yes }
            .filter { kind != AmenityKind.ChangingTable || it.hasChangingTable == true }
            .filter { country == null || it.country == null || it.country == country }
            .distinctBy { it.latitude to it.longitude }
            .sortedBy { distanceMeters(latitude, longitude, it.latitude, it.longitude) }
        // A full answer ends with the last one, and behind it there can be more.
        val known = if (answer.size < PLACES_PER_CREDIT) radiusMeters else answer.maxOf { distanceMeters(latitude, longitude, it.lat, it.lon) }.toInt()
        return AmenitiesFound(amenities, radiusMeters, known, country)
    }

    /** Each is null when it isn't known. */
    data class Address(val street: String?, val town: String?)

    /** The town at this point, or null. It costs one credit. */
    @Throws(AiException::class)
    suspend fun townAt(latitude: Double, longitude: Double, key: ApiKey): String? = addressAt(latitude, longitude, key)?.town

    /** The country of this point, for example `CH`, or null. It costs one credit. */
    @Throws(AiException::class)
    suspend fun countryAt(latitude: Double, longitude: Double, key: ApiKey): String? =
        properties(REVERSE_ADDRESS, mapOf("lat" to rounded(latitude), "lon" to rounded(longitude)), credits = 1, key).firstOrNull()?.country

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
    ): List<Sight> = ask(
        ADDRESS,
        around(latitude, longitude, most, categories, radiusMeters, isExact) + ("conditions" to "named"),
        (most + PLACES_PER_CREDIT - 1L) / PLACES_PER_CREDIT,
        key,
    )

    /** About 10 m. */
    private fun rounded(degrees: Double) = String.format(Locale.ROOT, "%.4f", degrees)

    private fun around(latitude: Double, longitude: Double, most: Int, categories: String, radiusMeters: Int, isExact: Boolean): Map<String, String> {
        // Four decimals are about 10 m. More is nobody's business, unless a finger points at something.
        val here = String.format(Locale.ROOT, if (isExact) "%.5f,%.5f" else "%.4f,%.4f", longitude, latitude)
        return mapOf(
            "categories" to categories,
            "filter" to "circle:$here,$radiusMeters",
            "bias" to "proximity:$here",
            "limit" to "$most",
        )
    }

    private suspend fun ask(address: String, parameters: Map<String, String>, credits: Long, key: ApiKey): List<Sight> =
        properties(address, parameters, credits, key).mapNotNull { it.toSight(clock.epochMillis()) }

    private suspend fun properties(address: String, parameters: Map<String, String>, credits: Long, key: ApiKey): List<Properties> {
        if (!allowance.isOn) throw AiException(AiProblem.SwitchedOff)
        meter.takeOrFail(credits, allowance)
        val url = "$address?" + (parameters + ("apiKey" to key.secret)).entries.joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, "UTF-8")}" }
        val answer = askService { http.get(url) }
        if (answer.status != 200) {
            // Nothing was found, so nothing is charged. A lost answer stays in the count.
            meter.correct(credits, 0)
            throw refusal<Failure>(answer, key) { message }
        }
        return try {
            tolerantJson.decodeFromString<Answer>(answer.body).features.map { it.properties }
        } catch (_: IllegalArgumentException) {
            throw AiException(AiProblem.Unclear)
        }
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
        @SerialName("country_code") val countryCode: String? = null,
        val datasource: Source? = null,
        @SerialName("wiki_and_media") val wiki: Wiki? = null,
    ) {
        /** As somebody has written it into OpenStreetMap. */
        private fun tag(name: String) = (datasource?.raw?.get(name) as? JsonPrimitive)?.content?.trim()?.ifEmpty { null }

        /** In capital letters, as everywhere in the app. */
        val country get() = countryCode?.trim()?.uppercase()?.takeIf { code -> code.length == 2 && code.all { it in 'A'..'Z' } }

        fun toAmenity(kind: AmenityKind): Amenity? {
            val access = tag("access")
            if (access in CLOSED) return null
            return Amenity(
                kind = kind,
                latitude = lat,
                longitude = lon,
                isFree = when (tag("fee")) {
                    null -> if (tag("charge") != null) false else null
                    "no" -> true
                    // Some write the price there.
                    else -> false
                },
                wheelchair = when (tag("wheelchair")) {
                    "yes", "designated" -> WheelchairAccess.Yes
                    "limited" -> WheelchairAccess.Limited
                    "no" -> WheelchairAccess.No
                    // Geoapify also puts its conditions there.
                    else -> if ("wheelchair.yes" in categories) WheelchairAccess.Yes else null
                },
                isForCustomers = access == "customers",
                openingHours = openingHours ?: tag("opening_hours"),
                name = when (kind) {
                    AmenityKind.Pharmacy, AmenityKind.Police, AmenityKind.Hospital -> name
                    AmenityKind.CashMachine -> name ?: tag("operator") ?: tag("brand")
                    else -> null
                }?.trim()?.ifEmpty { null },
                country = country,
                hasEmergencyRoom = if (kind != AmenityKind.Hospital) null else when (tag("emergency")) {
                    "yes" -> true
                    "no" -> false
                    else -> null
                },
                hasChangingTable = if (kind !in TOILETS) null else when (tag("changing_table")) {
                    // "limited" is a place that isn't made for it.
                    "no", "limited" -> false
                    null -> if (kind == AmenityKind.ChangingTable || AmenityKind.ChangingTable.category in categories) true else null
                    else -> true
                },
                tablePlace = if (kind in TOILETS) tablePlace() else null,
            )
        }

        private fun tablePlace(): TablePlace? {
            val places = tag("changing_table:location").orEmpty().split(';').map { it.trim() }
            return when {
                "unisex_toilet" in places || "female_toilet" in places && "male_toilet" in places -> TablePlace.ForAll
                "dedicated_room" in places -> TablePlace.OwnRoom
                // Before the next two, because fathers and mothers can both go there.
                "wheelchair_toilet" in places -> TablePlace.AccessibleToilet
                "female_toilet" in places -> TablePlace.WomensToilet
                "male_toilet" in places -> TablePlace.MensToilet
                else -> null
            }
        }

        fun toSight(now: Long): Sight? {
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
        /** Nobody else may use these. */
        private val TOILETS = setOf(AmenityKind.Toilet, AmenityKind.AccessibleToilet, AmenityKind.ChangingTable)
        private val CLOSED = setOf("private", "no", "permit", "residents", "employees", "members")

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

        /** OpenStreetMap counts points, lines and groups separately. */
        private val TYPES = mapOf("n" to ("node" to 1), "w" to ("way" to 2), "r" to ("relation" to 3))
    }
}
