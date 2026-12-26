package app.wikaiwalk.core.places

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.Point
import app.wikaiwalk.core.map.ShownName
import app.wikaiwalk.core.search.MapsLink
import app.wikaiwalk.core.search.webLink
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.sights.CreditMeter
import app.wikaiwalk.core.sights.GeoapifyClient
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class TappedPlacesTest {
    private val http = FakeHttpClient()
    private val meter = CreditMeter(MemoryTextStore(), WallClock { 1_800_000_000_000 })
    private var key: ApiKey? = ApiKey.of("not-a-real-key-1234")
    private val tapped = TappedPlaces(GeoapifyClient(http, meter, FakeAllowance(CreditMeter.LIMIT), WallClock { 1_800_000_000_000 })) { key }
    private val point = TappedPoint(43.317812, -1.982134, 30)
    private suspend fun tap(known: List<Place> = emptyList()) = tapped.at(point, 43.3172, -1.9821, known)

    @Test
    fun `a tap finds restaurants and shops with kind and address, the nearest first, for one credit`() = runTest {
        http.add(FakeHttpClient.restaurant(withBar = true))
        val (fork, bar) = assertIs<TappedState.Found>(tap()).places
        assertEquals(listOf("Golden Fork", "italian restaurant", "Example Street 5", "Example Town"), fork.sight!!.let { listOf(it.name, it.kind, it.address, it.town) })
        assertEquals("Blue Bar" to "bar", bar.article.title to bar.sight!!.kind)
        assertTrue(fork.distanceMeters in 60.0..70.0, "from the user: ${fork.distanceMeters}")
        assertTrue("The address is Example Street 5." in fork.sight.facts)
        val request = http.requests.single()
        assertTrue("circle%3A-1.98213%2C43.31781%2C30" in request && "catering" in request && "commercial" in request, request)
        assertEquals(1, meter.also { it.refresh() }.used.value)
    }

    @Test
    fun `a place that has an article is shown with it`() = runTest {
        http.add(FakeHttpClient.restaurant())
        val known = Place(Article(7, "en", "Golden Fork", 43.3178, -1.9821, "https://x/7", 1), 66.0)
        assertEquals(listOf(known), assertIs<TappedState.Found>(tap(listOf(known))).places)
    }

    @Test
    fun `a place is found by its local name too, and keeps the name that the map shows`() = runTest {
        val shown = point.copy(name = "Goldene Gabel", otherNames = setOf("Golden Fork"))
        http.add(FakeHttpClient.restaurant())
        http.add(HttpAnswer(404, ""))
        val place = assertIs<TappedState.Found>(tapped.at(shown, 43.3172, -1.9821, emptyList())).places.single()
        assertEquals("Goldene Gabel" to "italian restaurant", place.article.title to place.sight?.kind)
        val known = Place(Article(7, "en", "Golden Fork", 43.3178, -1.9821, "https://x/7", 1), 66.0)
        assertEquals(known.article, assertIs<TappedState.Found>(tapped.at(shown, 43.3172, -1.9821, listOf(known))).places.single().article)
    }

    @Test
    fun `when nothing is found or nobody can be asked, there is a reason`() = runTest {
        http.add(HttpAnswer(200, """{"type":"FeatureCollection","features":[]}"""))
        assertEquals(TappedState.Nothing(point), tap())
        http.add(null)
        assertEquals(AiProblem.NoConnection, assertIs<TappedState.Failed>(tap()).problem)
        key = null
        assertEquals(AiProblem.NoKey, assertIs<TappedState.Failed>(tap()).problem)
        assertEquals(2, http.requests.size)
    }

    @Test
    fun `the point is where the finger was, and reaches from the name to the symbol above it`() {
        val screen = MapScreen(1000.0, 800.0, 700.0)
        val view = MapView.of(47.0, 8.0, 18.0)
        val shop = view.moved(-200.0, 100.0, screen)
        val symbol = view.onScreen(shop.latitude, shop.longitude, screen)
        for (below in listOf(0.0, 40.0, 100.0)) {
            val point = view.tappedPoint(Point(symbol.x, symbol.y + below), 150.0, screen)
            val away = Article(1, "en", "Shop", shop.latitude, shop.longitude, "https://x", 1).distanceFrom(point.latitude, point.longitude)
            assertTrue(away < point.radiusMeters, "$below pixels below: $away m of ${point.radiusMeters}")
        }
        val exact = view.tappedPoint(Point(1.0, 1.0), 150.0, screen, ShownName("Shop", symbol, isSymbol = true))
        assertEquals(shop.latitude, exact.latitude, 1e-9)
        assertEquals(shop.longitude, exact.longitude, 1e-9)
        assertEquals(150, view.copy(zoom = 12.0).tappedPoint(Point(1.0, 1.0), 150.0, screen).radiusMeters)
        assertEquals(25, view.copy(zoom = 19.0).tappedPoint(Point(1.0, 1.0), 50.0, screen).radiusMeters)
    }

    @Test
    fun `Google Maps searches for the name around the point, and the browser needs an address for that`() = runTest {
        http.add(FakeHttpClient.restaurant(withBar = true))
        val (fork, bar) = assertIs<TappedState.Found>(tap()).places
        val maps = "https://www.google.com/maps/search/?api=1&query="
        val words = "Golden%20Fork%2C%20Example%20Street%205%2C%20Example%20Town"
        assertEquals(MapsLink("geo:43.31780,-1.98210?z=18&q=$words", maps + words), MapsLink.of(fork, null))
        assertEquals(MapsLink("geo:43.31790,-1.98210?z=18&q=Blue%20Bar", "${maps}43.31790%2C-1.98210"), MapsLink.of(bar, null))
        assertEquals(MapsLink("geo:0,0?q=43.31790,-1.98210", "${maps}43.31790%2C-1.98210"), MapsLink.of(43.3179, -1.9821, null))
        assertEquals("https://www.google.com/search?q=Golden%20Fork%20Example%20Town%20opening%20hours", webLink(fork, null, Settings()).url)
    }

    @Test
    fun `the name on the map decides, also with a mistake in it`() = runTest {
        http.add(FakeHttpClient.restaurant(withBar = true))
        val place = assertIs<TappedState.Found>(tapped.at(point.copy(name = "Blue Bat"), 43.3172, -1.9821, emptyList())).places.single()
        assertEquals("Blue Bar", place.article.title)
        assertTrue("%2C60&" in http.requests.single(), "twice as far: ${http.requests}")
        val known = Place(Article(7, "en", "Golden Fork (restaurant)", 43.3178, -1.9821, "https://x/7", 1), 66.0)
        assertEquals("en:7", assertIs<TappedState.Found>(tapped.at(point.copy(name = "Golden Fork"), 43.3172, -1.9821, listOf(known))).places.single().article.key)
        assertEquals(1, http.requests.size, "an article nearby needs no question")
    }

    @Test
    fun `a name that Geoapify doesn't know is still a place, with its town`() = runTest {
        http.add(FakeHttpClient.restaurant())
        http.add(HttpAnswer(200, """{"type":"FeatureCollection","features":[{"properties":{"lat":43.3,"lon":-1.9,"street":"Example Street","city":"Example Town"}}]}"""))
        val found = assertIs<TappedState.Found>(tapped.at(point.copy(name = "New Shop"), 43.3172, -1.9821, emptyList()))
        val shop = found.places.single()
        assertEquals(listOf("New Shop", "Example Town", null, null), shop.sight!!.let { listOf(it.name, it.town, it.address, it.kind) })
        assertTrue("/v1/geocode/reverse?lat=43.317812&lon=-1.982134&" in http.requests.last())
        assertEquals(null, found.problem)
        key = null
        val alone = assertIs<TappedState.Found>(tapped.at(point.copy(name = "New Shop"), 43.3172, -1.9821, emptyList()))
        assertEquals("New Shop" to AiProblem.NoKey, alone.places.single().article.title to alone.problem?.problem)
        assertEquals(shop.article.key, alone.places.single().article.key)
    }

    @Test
    fun `while Geoapify is slow, the name comes alone, and the answer belongs to the same card`() = runTest {
        http.otherwise = { FakeHttpClient.restaurant() }
        http.waitFor = { delay(10_000) }
        val point = TappedPoint(43.3178, -1.9821, 50, "Golden Fork")
        val early = mutableListOf<Pair<Long, Place>>()
        val state = tapped.at(point, 43.3178, -1.9821, emptyList()) { early += currentTime to it }
        val (time, place) = early.single()
        assertEquals(TappedPlaces.PATIENCE_MILLIS, time)
        val found = assertIs<TappedState.Found>(state).places.single()
        assertEquals("Golden Fork", place.article.title)
        assertEquals(place.article.key, found.article.key)
        assertEquals("Example Street 5", found.sight?.address)
        // A quick answer needs no first step.
        http.waitFor = {}
        tapped.at(point, 43.3178, -1.9821, emptyList()) { early += currentTime to it }
        assertEquals(1, early.size)
    }

    @Test
    fun `a slow or missing town doesn't hold up the place`() = runTest {
        val point = TappedPoint(43.3178, -1.9821, 50, "New Shop")
        http.otherwise = { FakeHttpClient.restaurant() }
        http.waitFor = { if ("reverse" in it) delay(15_000) }
        val slow = assertIs<TappedState.Found>(tapped.at(point, 43.3178, -1.9821, emptyList()))
        assertEquals(TappedPlaces.LONGEST_TOWN_WAIT_MILLIS, currentTime)
        assertNull(slow.problem)
        http.waitFor = {}
        http.otherwise = { if ("reverse" in it) null else FakeHttpClient.restaurant() }
        val missing = assertIs<TappedState.Found>(tapped.at(point, 43.3178, -1.9821, emptyList()))
        assertNull(missing.problem)
        assertNull(missing.places.single().sight?.town)
    }
}
