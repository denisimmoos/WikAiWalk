package app.wikaiwalk.core.sights

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.seenFrom
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDateTime
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/** What somebody needs on a walk. The [category] and the [condition] are those of [Geoapify](https://apidocs.geoapify.com/docs/places/). */
enum class AmenityKind(val category: String, val condition: String? = null, /** Where the search begins. The answer costs the same for any distance. */ val leastMeters: Int = NearbyAmenities.NEAR_METERS) {
    Toilet("amenity.toilet"),

    /** Asked for on its own, as there can be 20 other ones that are closer. */
    AccessibleToilet("amenity.toilet", "wheelchair.yes"),
    Water("amenity.drinking_water"),
    Bench("amenity.bench"),
    CashMachine("service.financial.atm"),
    Pharmacy("healthcare.pharmacy"),

    /** These two are often further away. */
    Police("service.police", leastMeters = 10_000),
    Hospital("healthcare.hospital", leastMeters = 10_000);

    /** Across a border they hardly help (Denis). */
    val isOnlyInOwnCountry get() = this == Police || this == Hospital

    /** People want to know if these are open. The hours of a hospital are often those for visitors, so they would mislead. */
    val isOpenAtTimes get() = this in listOf(CashMachine, Pharmacy, Police)

    companion object {
        /** One tap on the button asks for these. An accessible toilet is a toilet, so it is among them. The others cost a credit each, and only when somebody wants them. */
        val FIRST = listOf(Toilet, Water, Bench)

        /** Those that belong to the choice, null for "all". */
        fun of(kind: AmenityKind?): List<AmenityKind> = if (kind == null) FIRST else listOf(kind)
    }
}

enum class WheelchairAccess { Yes, Limited, No }

/** A toilet, drinking water, a pharmacy and so on. Each of the others is null when OpenStreetMap doesn't say it. */
@Serializable
data class Amenity(
    val kind: AmenityKind,
    val latitude: Double,
    val longitude: Double,
    val isFree: Boolean? = null,
    val wheelchair: WheelchairAccess? = null,
    /** For example the toilet of a café. */
    val isForCustomers: Boolean = false,
    /** In the format of OpenStreetMap, see [readableHours]. */
    val openingHours: String? = null,
    /** Of a cash machine, that of its bank. */
    val name: String? = null,
    /** Two capital letters, for example `CH`. */
    val country: String? = null,
    /** Only of a hospital. */
    val hasEmergencyRoom: Boolean? = null,
) {
    /** Null when it isn't known, and for what is hardly ever closed. */
    fun openNow(now: LocalDateTime): OpenNow? = openingHours?.takeIf { kind.isOpenAtTimes }?.let { openNow(it, now) }

    /** With distance and direction from here. */
    fun seenFrom(latitude: Double, longitude: Double): Place =
        Place(Article(0, "en", kind.name, this.latitude, this.longitude, url = "", revision = 0), 0.0).seenFrom(latitude, longitude)
}

/** What was found of one kind, the nearest first, within [radiusMeters]. Up to [knownMeters] there are no others. */
@Serializable
data class AmenitiesFound(val amenities: List<Amenity>, val radiusMeters: Int, val knownMeters: Int, /** All are in this one. Null when it doesn't matter or isn't known. */ val country: String? = null)

/** A kind without an answer is not in [found]. Then the [problem] says why. */
data class AmenitiesState(
    val found: Map<AmenityKind, AmenitiesFound> = emptyMap(),
    val isAsking: Boolean = false,
    val problem: AiProblem? = null,
    val detail: String? = null,
) {
    /** The nearest of each kind, or all of one [kind]. What is surely closed [now] comes last. */
    fun listed(kind: AmenityKind?, latitude: Double, longitude: Double, now: LocalDateTime): List<Amenity> =
        (if (kind == null) AmenityKind.FIRST.mapNotNull { nearest(it, latitude, longitude).firstOrNull() } else nearest(kind, latitude, longitude))
            .sortedBy { distanceMeters(latitude, longitude, it.latitude, it.longitude) }
            .sortedBy { it.openNow(now) is OpenNow.Closed }

    /** For the map. Of all kinds together only some, because there can be hundreds of benches. */
    fun onMap(kind: AmenityKind?, latitude: Double, longitude: Double): List<Amenity> =
        if (kind == null) AmenityKind.FIRST.flatMap { nearest(it, latitude, longitude).take(MOST_OF_EACH) } else nearest(kind, latitude, longitude)

    private fun nearest(kind: AmenityKind, latitude: Double, longitude: Double) =
        found[kind]?.amenities.orEmpty().sortedBy { distanceMeters(latitude, longitude, it.latitude, it.longitude) }

    /** Of these, there is none as far as the app has looked. */
    fun missing(kind: AmenityKind?): List<AmenityKind> = AmenityKind.of(kind).filter { found[it]?.amenities?.isEmpty() == true }

    /** Those that are missing and can still be looked for further away. */
    fun widenable(kind: AmenityKind?): List<AmenityKind> = missing(kind).filter { found.getValue(it).radiusMeters < NearbyAmenities.FAR_METERS }

    private companion object {
        const val MOST_OF_EACH = 5
    }
}

/**
 * The nearest toilets, drinking water, benches, pharmacies and so on, asked only after a tap. Each kind costs one credit. An answer is
 * saved for 30 days (Denis), also when the app is closed. While the user walks around in the same area, it is asked again
 * only when one that is nearer could be missing. Without internet, an older one helps too.
 */
class NearbyAmenities(
    private val client: GeoapifyClient,
    private val ownCountry: OwnCountry,
    private val store: TextStore,
    private val clock: WallClock,
    private val background: CoroutineContext = EmptyCoroutineContext,
    private val key: () -> ApiKey?,
) {
    /** Adds these [kinds] to what is [known]. What fails keeps what was known of it. */
    suspend fun around(latitude: Double, longitude: Double, radiusMeters: Int = NEAR_METERS, kinds: List<AmenityKind> = AmenityKind.FIRST, known: AmenitiesState = AmenitiesState()): AmenitiesState = withContext(background) {
        val now = clock.epochMillis()
        val saved = load()
        // When nobody knows it, all are shown, with the country of each.
        val country = if (kinds.none { it.isOnlyInOwnCountry }) null else try {
            ownCountry.at(latitude, longitude) { key() ?: throw AiException(AiProblem.NoKey) }
        } catch (_: AiException) {
            null
        }
        fun countryFor(kind: AmenityKind) = country.takeIf { kind.isOnlyInOwnCountry }
        val fresh = saved.filter { it.found.country == countryFor(it.kind) && it.isEnough(latitude, longitude, maxOf(radiusMeters, it.kind.leastMeters)) && now - it.savedAtMillis in 0 until ASK_AGAIN_MILLIS }
        val answers = coroutineScope {
            kinds.map { kind ->
                async {
                    fresh.firstOrNull { it.kind == kind }?.let { return@async Answer(kind, it.found) }
                    try {
                        val key = key() ?: throw AiException(AiProblem.NoKey)
                        Answer(kind, client.amenities(kind, latitude, longitude, maxOf(radiusMeters, kind.leastMeters), key, countryFor(kind)), isNew = true)
                    } catch (e: AiException) {
                        Answer(kind, saved.firstOrNull { it.kind == kind && (countryFor(kind) == null || it.found.country == country) && it.metersTo(latitude, longitude) < NEAR_METERS && it.found.amenities.isNotEmpty() }?.found, e)
                    }
                }
            }.awaitAll()
        }
        val new = answers.filter { it.isNew }.map { Search(it.kind, latitude, longitude, now, checkNotNull(it.found)) }
        if (new.isNotEmpty()) {
            val others = load().filterNot { old -> new.any { it.kind == old.kind && it.found.country == old.found.country && old.metersTo(latitude, longitude) < SAME_METERS && old.found.radiusMeters <= it.found.radiusMeters } }
            store.write(FILE, Json.encodeToString((new + others).take(MAX_SAVED)))
        }
        // What an old answer has filled in is no reason for a message.
        val failure = answers.firstOrNull { it.failure != null && it.found == null }?.failure
        AmenitiesState(known.found + answers.mapNotNull { answer -> answer.found?.let { answer.kind to it } }, problem = failure?.problem, detail = failure?.detail)
    }

    private class Answer(val kind: AmenityKind, val found: AmenitiesFound?, val failure: AiException? = null, val isNew: Boolean = false)

    private fun load(): List<Search> = store.saved<List<Search>>(FILE).orEmpty() // A broken file only costs new requests.

    @Serializable
    private data class Search(val kind: AmenityKind, val latitude: Double, val longitude: Double, val savedAtMillis: Long, val found: AmenitiesFound) {
        fun metersTo(latitude: Double, longitude: Double) = distanceMeters(this.latitude, this.longitude, latitude, longitude)

        /** Whether the nearest one from here is surely in it. */
        fun isEnough(latitude: Double, longitude: Double, radiusMeters: Int): Boolean {
            val moved = metersTo(latitude, longitude)
            val nearest = found.amenities.minOfOrNull { distanceMeters(latitude, longitude, it.latitude, it.longitude) }
                ?: return found.radiusMeters >= radiusMeters && moved < SAME_METERS
            return moved < SAME_METERS || nearest <= found.knownMeters - moved
        }
    }

    companion object {
        const val FILE = "amenities.json"
        const val NEAR_METERS = 1_000
        const val FAR_METERS = 3_000

        /** A few steps are no reason to ask again. */
        private const val SAME_METERS = 100
        private const val ASK_AGAIN_MILLIS = 30 * 24 * 3_600_000L

        /** One for each kind, so these are 20 areas and more. */
        private const val MAX_SAVED = 160
    }
}
