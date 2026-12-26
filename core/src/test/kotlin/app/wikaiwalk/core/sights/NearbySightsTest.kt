@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.sights

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NearbySightsTest {
    private val allowance = FakeAllowance(CreditMeter.LIMIT)
    private val http = FakeHttpClient()
    private val store = MemoryTextStore()
    private var key: ApiKey? = ApiKey.of("not-a-real-key-1234")

    private fun TestScope.time() = WallClock { 1_800_000_000_000 + currentTime }
    private fun TestScope.sights() =
        NearbySights(GeoapifyClient(http, CreditMeter(store, time()), allowance, time()), store, { currentTime }, time()) { key }

    /** [meters] to the north of the start. */
    private suspend fun NearbySights.at(meters: Double) =
        around(flowOf(Position(43.3172 + meters / 111_195, -1.98214, 5.0, 0))).first()

    @Test
    fun `reads kind, hours, links and facts, and leaves out what has no name`() = runTest {
        http.add(FakeHttpClient.sights())
        val (cathedral, statue) = sights().at(0.0).sights.also { assertEquals(2, it.size) }
        assertEquals("cathedral" to "Mo-Fr 09:00-13:00; PH off", cathedral.kind to cathedral.openingHours)
        assertEquals("en:San Sebastián Cathedral" to "https://www.openstreetmap.org/way/1234", cathedral.wikipedia to cathedral.url)
        assertEquals(listOf("Statue of a whale. This is what it is: statue.", "It dates from 1998."), statue.facts)
        assertTrue("circle%3A-1.9821%2C43.3172%2C1000" in http.requests.single(), "only four decimals: ${http.requests}")
    }

    @Test
    fun `without a key nothing is asked and nothing is said`() = runTest {
        key = null
        assertEquals(SightsState(), sights().at(0.0))
    }

    @Test
    fun `answers are kept for a week, also after a restart, and count their credits`() = runTest {
        http.add(FakeHttpClient.sights())
        assertEquals(2, sights().at(0.0).sights.size)
        assertEquals(2, sights().at(299.0).sights.size)
        val meter = CreditMeter(store, time()).also { it.refresh() }
        assertEquals(5, meter.used.value)
        http.add(FakeHttpClient.sights())
        sights().at(301.0)
        assertEquals(2, http.requests.size)
        advanceTimeBy(24 * 3_600_000L)
        meter.refresh()
        assertEquals(0, meter.used.value, "a new day")
        advanceTimeBy(6 * 24 * 3_600_000L)
        http.add(null)
        assertEquals(2 to AiProblem.NoConnection, sights().at(0.0).let { it.sights.size to it.problem })
    }

    @Test
    fun `failures have a reason and growing pauses, and a new key is tried at once`() = runTest {
        val sights = sights()
        http.add(HttpAnswer(401, """{"statusCode":401,"error":"Unauthorized","message":"Invalid apiKey not-a-real-key-1234"}"""))
        val refused = sights.at(0.0)
        assertEquals(AiProblem.Refused, refused.problem)
        assertFalse("not-a-real-key" in refused.detail.orEmpty())
        assertEquals(refused, sights.at(0.0), "no request during the pause")
        for ((answer, problem) in listOf(
            HttpAnswer(429, "{}") to AiProblem.TooManyRequests,
            HttpAnswer(503, "<html>") to AiProblem.ServiceDown,
            HttpAnswer(200, "<html>") to AiProblem.Unclear,
            HttpAnswer(200, "{}") to AiProblem.Unclear,
        )) {
            advanceTimeBy(5 * 60_000L)
            http.add(answer)
            assertEquals(problem, sights.at(0.0).problem)
        }
        key = ApiKey.of("another-fake-key-5678")
        http.add(FakeHttpClient.sights())
        assertNull(sights.at(0.0).problem)
    }

    @Test
    fun `stops at the free credits of the day`() = runTest {
        CreditMeter(store, time()).take(2996, CreditMeter.LIMIT)
        assertEquals(AiProblem.LimitReached, sights().at(0.0).problem)
        assertTrue(http.requests.isEmpty())
    }

    @Test
    fun `the test of a key costs one credit and never tells the position`() = runTest {
        val meter = CreditMeter(store, time())
        val client = GeoapifyClient(http, meter, allowance, time())
        http.add(HttpAnswer(200, """{"type":"FeatureCollection","features":[]}"""))
        assertNull(client.test(key!!))
        assertTrue("2.2945" in http.requests.single())
        assertEquals(1, meter.used.value)
        http.add(HttpAnswer(401, "{}"))
        assertEquals(AiProblem.Refused, client.test(key!!)?.problem)
    }

    private fun TestScope.hours() =
        OpeningHours(GeoapifyClient(http, CreditMeter(store, time()), allowance, time()), store, time()) { key }

    private val museum = Place(Article(7, "de", "Museum Beispiel", 47.5, 8.5, "https://x/7", 1, wikidataId = "Q7"), 10.0)

    /** In the format of Geoapify's documentation, without the numbers of OpenStreetMap. */
    private fun details(name: String, more: String = "") = HttpAnswer(
        200,
        """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{"feature_type":"details","name":"$name",
        "place_id":"51ab","lat":47.5,"lon":8.5,"categories":["entertainment.museum"]$more}}]}""",
    )

    @Test
    fun `the hours of one place are asked once a week, for one credit`() = runTest {
        http.add(details("Musée", ""","opening_hours":"Mo off","wiki_and_media":{"wikidata":"Q7"}"""))
        val known = HoursState.Known("Mo off", 1_800_000_000_000)
        assertEquals(known, hours().of(museum))
        assertEquals(known, hours().of(museum))
        assertEquals(1, http.requests.size)
        assertTrue("place-details?lat=47.5&lon=8.5" in http.requests.single())
        assertEquals(1, CreditMeter(store, time()).also { it.refresh() }.used.value)
    }

    private val nothing = HttpAnswer(200, """{"type":"FeatureCollection","features":[]}""")
    private val questions get() = http.requests.map { it.substringAfter("/v2/").substringBefore("&apiKey") }

    @Test
    fun `when something else is at the point, the place is searched around it`() = runTest {
        http.add(details("Bakery", ""","opening_hours":"24/7""""))
        http.add(details("Museum Beispiel"))
        http.add(details("Museum Beispiel", ""","opening_hours":"Tu-Su 10:00-17:00""""))
        assertEquals("Tu-Su 10:00-17:00", (hours().of(museum) as HoursState.Known).hours)
        assertTrue(questions[1].startsWith("places?") && "circle%3A8.5000%2C47.5000%2C250" in questions[1], "$questions")
        assertEquals("place-details?id=51ab", questions[2])
        assertEquals(4, CreditMeter(store, time()).also { it.refresh() }.used.value)
    }

    @Test
    fun `another name counts only when it leads to the same article`() = runTest {
        for ((wikidata, state) in listOf("Q7" to HoursState.Known("24/7", 1_800_000_000_000), "Q8" to HoursState.Unknown(false))) {
            store.texts.clear()
            http.add(nothing)
            http.add(details("Beispiel"))
            http.add(details("Beispiel", ""","opening_hours":"24/7","wiki_and_media":{"wikidata":"$wikidata"}"""))
            assertEquals(state, hours().of(museum))
        }
        store.texts.clear()
        http.add(nothing)
        http.add(details("Beispiel"))
        http.add(details("Beispiel", ""","opening_hours":"24/7""""))
        assertEquals(HoursState.Unknown(false), hours().of(museum), "nothing says that it is the same")
    }

    @Test
    fun `a place without hours is asked again after a day, and the hours of a shop next door are not taken`() = runTest {
        http.add(details("Museum Beispiel"))
        http.add(nothing)
        assertEquals(HoursState.Unknown(true), hours().of(museum))
        assertEquals(HoursState.Unknown(true), hours().of(museum))
        assertEquals(2, http.requests.size)
        advanceTimeBy(24 * 3_600_000L)
        http.add(details("Bakery", ""","opening_hours":"24/7""""))
        http.add(details("Bakery", ""","opening_hours":"24/7""""))
        assertEquals(HoursState.Unknown(false), hours().of(museum))
        assertEquals(4, http.requests.size)
    }

    @Test
    fun `why there are no hours is known, and a failure is not saved`() = runTest {
        http.add(null)
        assertEquals(HoursState.Failed(AiProblem.NoConnection), hours().of(museum))
        key = null
        assertEquals(HoursState.Failed(AiProblem.NoKey), hours().of(museum))
        key = ApiKey.of("not-a-real-key-1234")
        allowance.isOn = false
        assertEquals(HoursState.Failed(AiProblem.SwitchedOff), hours().of(museum))
    }

    @Test
    fun `a sight without the number of OpenStreetMap is still shown, and asked by its place`() = runTest {
        http.add(details("Museum Beispiel"))
        val sight = sights().at(0.0).sights.single()
        assertEquals("https://www.openstreetmap.org/?mlat=47.5&mlon=8.5#map=19/47.5/8.5", sight.url)
        http.add(details("Another name", ""","opening_hours":"24/7""""))
        assertEquals("24/7", (hours().of(Place(sight.toArticle(), 1.0, sight = sight)) as HoursState.Known).hours)
        assertTrue("id=51ab" in http.requests.last())
    }

    @Test
    fun `a broken file only costs a new request`() = runTest {
        store.texts[NearbySights.FILE] = "[{"
        http.add(FakeHttpClient.sights())
        assertEquals(2, sights().at(0.0).sights.size)
    }

    @Test
    fun `opening hours can be read by people`() {
        assertEquals(listOf("Always open"), readableHours("24/7"))
        assertEquals(listOf("Mon-Fri 09:00-12:00, 14:00-17:00", "Public holidays closed"), readableHours("Mo-Fr 09:00-12:00,14:00-17:00; PH off"))
        assertEquals(listOf("Apr-Oct: Tue, Sun 10:00+ Mo und Fr mit Anmeldung"), readableHours("Apr-Oct: Tu,Su 10:00+ \"Mo und Fr mit Anmeldung\""))
        assertEquals(emptyList(), readableHours(" ; "))
    }

    @Test
    fun `a refused question gives its credits back`() = runTest {
        val meter = CreditMeter(store, time())
        http.add(HttpAnswer(401, "{}"))
        assertEquals(AiProblem.Refused, GeoapifyClient(http, meter, allowance, time()).test(key!!)?.problem)
        assertEquals(0, meter.used.value)
    }
}
