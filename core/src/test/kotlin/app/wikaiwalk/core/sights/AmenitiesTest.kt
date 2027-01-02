@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.sights

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.search.MapsLink
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.wiki.CountrySource
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import java.time.LocalDateTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AmenitiesTest {
    private val http = FakeHttpClient()
    private val store = MemoryTextStore()
    private var borders = CountrySource { _, _ -> listOf("ES") }
    private val allowance = FakeAllowance(CreditMeter.LIMIT)
    private var key: ApiKey? = ApiKey.of("not-a-real-key-1234")

    private fun TestScope.time() = WallClock { 1_800_000_000_000 + currentTime }
    private fun TestScope.nearby() = GeoapifyClient(http, CreditMeter(store, time()), allowance, time()).let { NearbyAmenities(it, OwnCountry(it, store, borders), store, time()) { key } }
    /** Without the question for the country. */
    private fun asked() = http.requests.filter { "/v2/places" in it }
    private suspend fun NearbyAmenities.here(north: Double = 0.0) = around(LATITUDE + north / 111_195, LONGITUDE, THREE)

    @Test
    fun `finds the nearest of each kind for one credit each, and asks for no names`() = runTest {
        http.otherwise = FakeHttpClient::amenities
        val state = nearby().here()
        assertEquals(THREE.toSet(), state.found.keys)
        assertEquals(3, http.requests.size)
        assertEquals(3, CreditMeter(store, time()).also { it.refresh() }.used.value)
        assertTrue(http.requests.all { "circle%3A-1.9821%2C43.3172%2C1000" in it && "named" !in it && "limit=20" in it }, "${http.requests}")
        assertNull(state.problem)
    }

    @Test
    fun `says what a toilet costs and who can use it, and leaves out private ones`() = runTest {
        http.otherwise = FakeHttpClient::amenities
        val toilets = nearby().here().listed(AmenityKind.Toilet, LATITUDE, LONGITUDE, NOON)
        assertEquals(listOf(true, false, null), toilets.map { it.isFree })
        assertEquals(listOf(WheelchairAccess.Yes, WheelchairAccess.No, null), toilets.map { it.wheelchair })
        assertEquals(listOf(null, "Mo-Su 09:00-21:00", null), toilets.map { it.openingHours })
        assertEquals(listOf(false, false, true), toilets.map { it.isForCustomers })
    }

    @Test
    fun `the nearest is the nearest from where the user is now`() = runTest {
        http.otherwise = FakeHttpClient::amenities
        val state = nearby().here()
        val second = state.listed(AmenityKind.Toilet, LATITUDE, LONGITUDE, NOON)[1]
        assertEquals(second, state.listed(AmenityKind.Toilet, second.latitude, second.longitude, NOON).first())
    }

    @Test
    fun `in the same area nothing is asked again for 30 days, until one that is nearer could be missing`() = runTest {
        http.otherwise = FakeHttpClient::amenities
        nearby().here()
        advanceTimeBy(29 * 24 * 3_600_000L)
        // The next toilet is 220 m away, and everything within 600 m of here is known.
        val further = nearby().here(north = 400.0)
        assertEquals(3, http.requests.size)
        assertEquals(180.0, distanceMeters(LATITUDE, LONGITUDE, further.listed(AmenityKind.Toilet, LATITUDE + 400 / 111_195.0, LONGITUDE, NOON).first().latitude, LONGITUDE), 1.0)
        nearby().here(north = 700.0)
        assertEquals(6, http.requests.size)
        // The first answer is too old now, and the second one still covers this spot.
        advanceTimeBy(2 * 24 * 3_600_000L)
        nearby().here()
        assertEquals(6, http.requests.size)
        advanceTimeBy(29 * 24 * 3_600_000L)
        nearby().here()
        assertEquals(9, http.requests.size)
    }

    @Test
    fun `behind a full answer there can be more, so it counts for a smaller area`() = runTest {
        // 20 benches, 10 to 200 m south.
        val benches = (1..20).joinToString(",") { """{"properties":{"lat":${LATITUDE - it * 10 / 111_195.0},"lon":$LONGITUDE}}""" }
        http.otherwise = { HttpAnswer(200, """{"features":[$benches]}""") }
        suspend fun at(south: Double) = nearby().around(LATITUDE - south / 111_195, LONGITUDE, kinds = listOf(AmenityKind.Bench))
        at(0.0)
        at(150.0)
        assertEquals(1, http.requests.size)
        at(-120.0)
        assertEquals(2, http.requests.size)
    }

    @Test
    fun `without internet, older answers from around here help`() = runTest {
        http.otherwise = FakeHttpClient::amenities
        nearby().here()
        advanceTimeBy(30 * 24 * 3_600_000L)
        http.otherwise = { null }
        val state = nearby().here(north = 500.0)
        assertEquals(3 to null, state.found.size to state.problem)
        assertEquals(AiProblem.NoConnection, nearby().here(north = 5_000.0).problem)
    }

    @Test
    fun `when one kind fails, the others show, and the next tap asks only for that one`() = runTest {
        http.otherwise = { if ("drinking_water" in it) HttpAnswer(503, "<html>") else FakeHttpClient.amenities(it) }
        val state = nearby().here()
        assertEquals(setOf(AmenityKind.Toilet, AmenityKind.Bench), state.found.keys)
        assertEquals(AiProblem.ServiceDown, state.problem)
        assertTrue(THREE.none(state::isMissing), "nobody knows if there is water")
        http.otherwise = FakeHttpClient::amenities
        assertEquals(3, nearby().here().found.size)
        assertEquals(4, http.requests.size)
    }

    @Test
    fun `what is missing can be looked for further away, and only that`() = runTest {
        val nothing = HttpAnswer(200, """{"type":"FeatureCollection","features":[]}""")
        http.otherwise = { if ("amenity.toilet" in it && "%2C1000" in it) nothing else FakeHttpClient.amenities(it) }
        val near = nearby().here()
        assertEquals(listOf(AmenityKind.Toilet), THREE.filter(near::isMissing))
        assertTrue(near.isWidenable(AmenityKind.Toilet))
        assertTrue(!near.isWidenable(AmenityKind.Bench))
        val far = nearby().around(LATITUDE, LONGITUDE, THREE.filter(near::isWidenable), NearbyAmenities.FAR_METERS, near)
        assertEquals(4, http.requests.size)
        assertEquals(THREE.toSet(), far.found.keys)
        assertTrue(THREE.none(far::isMissing))

        http.otherwise = { nothing }
        val empty = nearby().around(LATITUDE + 1, LONGITUDE, THREE, NearbyAmenities.FAR_METERS)
        assertTrue(THREE.all(empty::isMissing) && THREE.none(empty::isWidenable))
        // "Nothing" is remembered too, also for a smaller circle.
        nearby().around(LATITUDE + 1, LONGITUDE, THREE)
        assertEquals(7, http.requests.size)
    }

    @Test
    fun `accessible toilets are asked for on their own, and one of which it isn't known is left out`() = runTest {
        http.otherwise = FakeHttpClient::amenities
        val near = nearby().here()
        assertTrue(http.requests.none { "conditions" in it })
        val state = nearby().around(LATITUDE, LONGITUDE, kinds = listOf(AmenityKind.AccessibleToilet), known = near)
        assertEquals(4, http.requests.size)
        assertTrue("categories=amenity.toilet&" in http.requests.last() && "conditions=wheelchair.yes" in http.requests.last())
        val found = state.listed(AmenityKind.AccessibleToilet, LATITUDE, LONGITUDE, NOON)
        assertEquals(listOf(WheelchairAccess.Yes, WheelchairAccess.Yes), found.map { it.wheelchair })
        assertEquals(near.found, state.found - AmenityKind.AccessibleToilet, "the others stay")
    }

    @Test
    fun `changing tables are asked for on their own, with the toilet they are in`() = runTest {
        http.otherwise = FakeHttpClient::amenities
        val near = nearby().here()
        assertEquals(listOf(true, null, null), near.listed(AmenityKind.Toilet, LATITUDE, LONGITUDE, NOON).map { it.hasChangingTable })
        val state = nearby().around(LATITUDE, LONGITUDE, kinds = listOf(AmenityKind.ChangingTable), known = near)
        assertEquals(4, http.requests.size)
        assertTrue("categories=amenity.toilet.changing_table&" in http.requests.last() && "conditions" !in http.requests.last())
        // The two that say "no" and "limited" are left out. One without a word is there, because it was asked for.
        assertEquals(listOf(TablePlace.ForAll, null, TablePlace.WomensToilet), state.listed(AmenityKind.ChangingTable, LATITUDE, LONGITUDE, NOON).map { it.tablePlace })
        assertTrue(AmenityKind.ChangingTable !in AmenityKind.TOGETHER, "it costs a credit only after a tap")
        // A father can go to the accessible toilet, so this one is named.
        http.otherwise = { HttpAnswer(200, """{"features":[{"properties":{"lat":$LATITUDE,"lon":$LONGITUDE,"datasource":{"raw":{"changing_table":"yes","changing_table:location":"female_toilet;wheelchair_toilet"}}}}]}""") }
        assertEquals(TablePlace.AccessibleToilet, nearby().around(LATITUDE + 1, LONGITUDE, listOf(AmenityKind.ChangingTable)).found.getValue(AmenityKind.ChangingTable).amenities.single().tablePlace)
    }

    @Test
    fun `cash machines, pharmacies, police and hospitals are asked for one by one, and what is closed comes last`() = runTest {
        http.otherwise = FakeHttpClient::amenities
        var state = nearby().here()
        assertTrue(http.requests.all { "categories=amenity." in it }, "nobody has asked for the others")
        for (kind in listOf(AmenityKind.CashMachine, AmenityKind.Pharmacy, AmenityKind.Police, AmenityKind.Hospital)) {
            state = nearby().around(LATITUDE, LONGITUDE, kinds = listOf(kind), known = state)
        }
        assertEquals(listOf("service.financial.atm", "healthcare.pharmacy", "service.police", "healthcare.hospital"), asked().drop(3).map { it.substringAfter("categories=").substringBefore('&') })
        // And one for the country, once.
        assertEquals(8, CreditMeter(store, time()).also { it.refresh() }.used.value)
        fun names(kind: AmenityKind, hour: Int) = state.listed(kind, LATITUDE, LONGITUDE, NOON.withHour(hour)).map { it.name }
        assertEquals(listOf("Corner Pharmacy", "Sample Pharmacy", "Blue Pharmacy", "Garden Pharmacy"), names(AmenityKind.Pharmacy, 12))
        assertEquals(listOf("Sample Pharmacy", "Blue Pharmacy", "Garden Pharmacy", "Corner Pharmacy"), names(AmenityKind.Pharmacy, 18))
        assertEquals(listOf("Sample Bank", null), names(AmenityKind.CashMachine, 12))
        assertEquals(listOf(null, "City Police"), names(AmenityKind.Police, 12))
        // The hours are those for visitors, and nobody may be sent away by them.
        assertEquals(listOf("Sample Hospital", "Clinic by the Sea"), names(AmenityKind.Hospital, 12))
        assertEquals(listOf(true, null), state.listed(AmenityKind.Hospital, LATITUDE, LONGITUDE, NOON).map { it.hasEmergencyRoom })
        assertEquals(listOf("1000", "1000", "10000", "10000"), asked().drop(3).map { it.substringAfter("circle%3A-1.9821%2C43.3172%2C").substringBefore('&').substringBefore("%7C") })
        // Saved with their names, also for the next start of the app.
        assertEquals("City Police", nearby().around(LATITUDE, LONGITUDE, kinds = listOf(AmenityKind.Police)).listed(AmenityKind.Police, LATITUDE, LONGITUDE, NOON).last().name)
        assertEquals(8, http.requests.size)
    }

    /** Irun in Spain and Hendaye in France, with a river between them. */
    private fun atTheBorder(url: String): HttpAnswer {
        fun one(name: String, latitude: Double, country: String) = """{"properties":{"name":"$name","lat":$latitude,"lon":-1.78,"country_code":"$country"}}"""
        if ("geocode/reverse" in url) return HttpAnswer(200, """{"features":[${one("", 43.3, if (url.substringAfter("lat=").substringBefore('&').toDouble() > RIVER) "fr" else "es")}]}""")
        val all = listOf(one("Hendaye", 43.357, "fr"), one("Irun", 43.340, "es"))
        return HttpAnswer(200, """{"features":[${(if ("countrycode%3Aes" in url) all.drop(1) else if ("countrycode%3Afr" in url) all.take(1) else all).joinToString(",")}]}""")
    }

    @Test
    fun `police and hospitals are those of the own country, also right after crossing the border`() = runTest {
        // The borders in the app are too rough here.
        borders = CountrySource { _, _ -> listOf("FR", "ES") }
        http.otherwise = ::atTheBorder
        suspend fun names(latitude: Double, kind: AmenityKind = AmenityKind.Hospital) =
            nearby().around(latitude, -1.78, kinds = listOf(kind)).run { listed(kind, latitude, -1.78, NOON).map { it.name } to found[kind]?.country }
        assertEquals(listOf("Irun") to "ES", names(RIVER - 0.0005))
        assertTrue("%7Ccountrycode%3Aes" in http.requests.last(), http.requests.last())
        // 110 m further, in the other country. What is saved from before doesn't count.
        assertEquals(listOf("Hendaye") to "FR", names(RIVER + 0.0005))
        assertEquals(listOf("Irun") to "ES", names(RIVER - 0.0005))
        assertEquals(4, http.requests.size, "both answers are still there")
        // For a pharmacy, the border doesn't matter, and nobody asks for the country.
        assertEquals(listOf("Hendaye", "Irun") to null, names(RIVER + 0.0005, AmenityKind.Pharmacy))
        assertEquals(5, http.requests.size)
    }

    @Test
    fun `away from the borders, the country is asked for only once`() = runTest {
        http.otherwise = ::atTheBorder
        for (latitude in listOf(42.0, 41.0, 40.0)) nearby().around(latitude, -3.0, kinds = listOf(AmenityKind.Police))
        assertEquals(1, http.requests.count { "geocode/reverse" in it })
        assertEquals(4, http.requests.size)
    }

    @Test
    fun `when nobody knows the own country, all are shown with theirs, until it is known`() = runTest {
        http.otherwise = { if ("geocode/reverse" in it) HttpAnswer(503, "") else atTheBorder(it) }
        suspend fun hospitals() = nearby().around(RIVER, -1.78, kinds = listOf(AmenityKind.Hospital))
        val all = hospitals()
        assertEquals(listOf("FR", "ES"), all.listed(AmenityKind.Hospital, 43.36, -1.78, NOON).map { it.country })
        assertNull(all.found.getValue(AmenityKind.Hospital).country)
        assertNull(all.problem)
        http.otherwise = ::atTheBorder
        assertEquals("ES", hospitals().found.getValue(AmenityKind.Hospital).country)
        // Without internet, what is saved of this country.
        http.otherwise = { null }
        assertEquals("ES", hospitals().found.getValue(AmenityKind.Hospital).country)
    }

    @Test
    fun `a missing key and used up credits have a reason, and nothing is asked`() = runTest {
        key = null
        assertEquals(AiProblem.NoKey, nearby().here().problem)
        key = ApiKey.of("not-a-real-key-1234")
        CreditMeter(store, time()).take(CreditMeter.LIMIT, CreditMeter.LIMIT)
        assertEquals(AiProblem.LimitReached, nearby().here().problem)
        assertTrue(http.requests.isEmpty())
    }

    @Test
    fun `a broken file only costs new requests`() = runTest {
        store.texts[NearbyAmenities.FILE] = "[{"
        http.otherwise = FakeHttpClient::amenities
        assertEquals(3, nearby().here().found.size)
    }

    @Test
    fun `Google Maps leads there on foot, also with a comma as the decimal sign of the phone`() {
        val before = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.GERMANY)
            val link = MapsLink.walkTo(43.3172, -1.98214)
            assertEquals("google.navigation:q=43.31720,-1.98214&mode=w", link.app)
            assertEquals("https://www.google.com/maps/dir/?api=1&destination=43.31720%2C-1.98214&travelmode=walking", link.web)
        } finally {
            java.util.Locale.setDefault(before)
        }
    }

    private companion object {
        val THREE = listOf(AmenityKind.Toilet, AmenityKind.Water, AmenityKind.Bench)
        const val LATITUDE = 43.3172
        const val LONGITUDE = -1.9821

        /** The latitude of the river at the border. */
        const val RIVER = 43.348
        val NOON: LocalDateTime = LocalDateTime.of(2027, 1, 4, 12, 0)
    }
}
