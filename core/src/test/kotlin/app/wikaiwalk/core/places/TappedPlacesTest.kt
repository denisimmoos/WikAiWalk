package app.wikaiwalk.core.places

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.Point
import app.wikaiwalk.core.search.googleMapsLink
import app.wikaiwalk.core.search.webLink
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.sights.CreditMeter
import app.wikaiwalk.core.sights.GeoapifyClient
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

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
        assertEquals(150, view.copy(zoom = 12.0).tappedPoint(Point(1.0, 1.0), 150.0, screen).radiusMeters)
        assertEquals(25, view.copy(zoom = 19.0).tappedPoint(Point(1.0, 1.0), 50.0, screen).radiusMeters)
    }

    @Test
    fun `Google Maps gets name and address, or the point when there is none`() = runTest {
        http.add(FakeHttpClient.restaurant(withBar = true))
        val (fork, bar) = assertIs<TappedState.Found>(tap()).places
        val maps = "https://www.google.com/maps/search/?api=1&query="
        assertEquals("${maps}Golden%20Fork%2C%20Example%20Street%205%2C%20Example%20Town", googleMapsLink(fork, null))
        assertEquals("${maps}43.31790%2C-1.98210", googleMapsLink(bar, null))
        assertEquals("https://www.google.com/search?q=Golden%20Fork%20Example%20Town%20opening%20hours", webLink(fork, null, Settings()).url)
    }
}
