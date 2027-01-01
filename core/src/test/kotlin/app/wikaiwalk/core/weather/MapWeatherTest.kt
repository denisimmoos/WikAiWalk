@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.weather

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.location.Direction
import app.wikaiwalk.core.location.directionOf
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapWeatherTest {
    private var key: ApiKey? = ApiKey.of("not-a-real-key-1234")
    private val http = FakeHttpClient()
    private val allowance = FakeAllowance(WeatherMeter.LIMIT)
    private var spot: Spot? = Spot(43.31724, -1.98214)

    private fun TestScope.weather(): MapWeather {
        val clock = WallClock { START + currentTime }
        return MapWeather(OpenWeatherClient(http, WeatherMeter(MemoryTextStore(), clock), allowance), clock) { key }
    }

    private fun answer(url: String): HttpAnswer? = when {
        "air_pollution" in url -> HttpAnswer(200, AIR)
        "forecast" in url -> HttpAnswer(200, forecast())
        else -> HttpAnswer(200, NOW)
    }

    private fun MapWeather.view() = assertNotNull(state.value.view)
    private fun TestScope.wait(minutes: Int) {
        advanceTimeBy(minutes * 60_000L)
        runCurrent()
    }

    @Test
    fun `the open map asks every 30 minutes, and OpenWeather gets the position only to within a kilometre`() = runTest {
        http.otherwise = ::answer
        val weather = weather()
        val open = launch { weather.keepFresh(30) { spot } }
        runCurrent()
        assertEquals(501, weather.view().report.weather.code)
        assertTrue("/data/2.5/weather?lat=43.32&lon=-1.98&units=metric" in http.requests.single(), http.requests.single())
        wait(29)
        assertEquals(1, http.requests.size)
        wait(2)
        assertEquals(2, http.requests.size)
        open.cancel()
        wait(300)
        assertEquals(2, http.requests.size)
    }

    @Test
    fun `opening the map again and again asks no more often`() = runTest {
        http.otherwise = ::answer
        val weather = weather()
        repeat(5) {
            val open = launch { weather.keepFresh(30) { spot } }
            wait(5)
            open.cancel()
        }
        assertEquals(1, http.requests.size)
    }

    @Test
    fun `a map that is closed before the answer asks again the next time`() = runTest {
        http.otherwise = ::answer
        val slow = CompletableDeferred<Unit>()
        http.waitFor = { slow.await() }
        val weather = weather()
        val open = launch { weather.keepFresh(30) { spot } }
        runCurrent()
        open.cancel()
        runCurrent()
        slow.complete(Unit)
        val again = launch { weather.keepFresh(30) { spot } }
        runCurrent()
        weather.view()
        again.cancel()
    }

    @Test
    fun `without a key or a position nobody is asked, and a removed key takes the weather away`() = runTest {
        http.otherwise = ::answer
        val weather = weather()
        spot = null
        weather.keepFresh(30) { spot }
        spot = Spot(43.3, -1.9)
        key = null
        weather.keepFresh(30) { spot }
        weather.refresh(spot!!)
        assertEquals(emptyList(), http.requests)
        key = ApiKey.of("not-a-real-key-1234")
        weather.refresh(spot!!)
        weather.view()
        key = null
        wait(31)
        weather.keepFresh(30) { spot }
        assertNull(weather.state.value.view)
    }

    @Test
    fun `without internet the last weather stays for a while and then goes`() = runTest {
        http.otherwise = ::answer
        val weather = weather()
        val open = launch { weather.keepFresh(30) { spot } }
        runCurrent()
        http.otherwise = { null }
        wait(100)
        assertEquals(501, weather.view().report.weather.code)
        assertEquals(AiProblem.NoConnection, weather.state.value.problem?.problem)
        wait(26)
        assertNull(weather.state.value.view)
        http.otherwise = ::answer
        wait(6)
        weather.view()
        assertNull(weather.state.value.problem)
        open.cancel()
    }

    @Test
    fun `a refused key is not asked every few minutes`() = runTest {
        http.otherwise = { HttpAnswer(401, """{"cod":401, "message":"Invalid API key"}""") }
        val weather = weather()
        val open = launch { weather.keepFresh(30) { spot } }
        wait(29)
        assertEquals(1, http.requests.size)
        assertEquals(AiProblem.Refused, weather.state.value.problem?.problem)
        open.cancel()
    }

    @Test
    fun `a new key instead of a refused one is tried at once`() = runTest {
        http.otherwise = { HttpAnswer(401, """{"cod":401, "message":"Invalid API key"}""") }
        val weather = weather()
        val before = launch { weather.keepFresh(30) { spot } }
        wait(1)
        before.cancel()
        // The user goes to the settings and comes back.
        key = ApiKey.of("not-a-real-key-5678")
        http.otherwise = ::answer
        val after = launch { weather.keepFresh(30) { spot } }
        runCurrent()
        weather.view()
        assertNull(weather.state.value.problem)
        wait(29)
        assertEquals(2, http.requests.size)
        after.cancel()
    }

    @Test
    fun `a tap asks at once for everything, and several taps in a row are one`() = runTest {
        http.otherwise = ::answer
        val weather = weather()
        val open = launch { weather.keepFresh(30) { spot } }
        wait(10)
        weather.refresh(spot!!)
        weather.refresh(spot!!)
        assertEquals(4, http.requests.size)
        assertTrue(http.requests.all { "lat=43.32&lon=-1.98&" in it })
        val view = weather.view()
        assertEquals(START + 10 * 60_000, view.atMillis)
        assertFalse(weather.state.value.isAsking)
        assertEquals(Air.Poor, view.air)
        with(view.report) {
            assertEquals(298.74, feelsLike)
            assertEquals(0.62, windMetersPerSecond)
            assertEquals(Direction.North, windFrom)
            assertEquals(64, humidity)
            assertEquals(1661834187000, sunriseMillis)
            assertEquals(1661882248000, sunsetMillis)
            assertEquals(ZoneOffset.ofHours(2), zone)
            assertEquals("Zocca", town)
        }
        // The tap was the last question, so the map waits from then on.
        wait(29)
        assertEquals(4, http.requests.size)
        open.cancel()
    }

    @Test
    fun `without internet, a tap keeps the last weather and says why, and the next tap tries again`() = runTest {
        http.otherwise = ::answer
        val weather = weather()
        weather.refresh(spot!!)
        wait(5)
        http.otherwise = { null }
        weather.refresh(spot!!)
        assertEquals(START, weather.view().atMillis)
        assertEquals(40, weather.view().steps.size)
        assertEquals(AiProblem.NoConnection, weather.state.value.problem?.problem)
        http.otherwise = ::answer
        weather.refresh(spot!!)
        assertEquals(START + 5 * 60_000, weather.view().atMillis)
        assertNull(weather.state.value.problem)
    }

    @Test
    fun `a forecast of this morning is gone in the evening`() = runTest {
        http.otherwise = ::answer
        val weather = weather()
        val open = launch { weather.keepFresh(30) { spot } }
        weather.refresh(spot!!)
        wait(150)
        assertEquals(40, weather.view().steps.size)
        wait(60)
        assertEquals(emptyList(), weather.view().steps)
        open.cancel()
    }

    @Test
    fun `a tap and the open map don't ask twice at the same moment`() = runTest {
        http.otherwise = ::answer
        http.waitFor = { delay(1000) }
        val weather = weather()
        val tap = launch { weather.refresh(spot!!) }
        val open = launch { weather.keepFresh(30) { spot } }
        wait(1)
        assertEquals(3, http.requests.size)
        tap.cancel()
        open.cancel()
    }

    @Test
    fun `without the forecast or the air, the rest is there`() = runTest {
        val weather = weather()
        http.otherwise = { url -> if ("/weather?" in url) answer(url) else HttpAnswer(503, "") }
        weather.refresh(spot!!)
        assertEquals(emptyList(), weather.view().steps)
        assertNull(weather.view().air)
        assertNull(weather.state.value.problem)
        // The next tap asks only for what is missing.
        http.otherwise = { url -> if ("forecast" in url) HttpAnswer(200, """{"list":[{"dt":1,"weather":[]}]}""") else answer(url) }
        weather.refresh(spot!!)
        assertEquals(Air.Poor, weather.view().air)
        assertEquals(5, http.requests.size)
    }

    @Test
    fun `the next hours, whole days and when rain is likely`() {
        val steps = (0 until 40).map { step ->
            val isWet = step == 2 || step == 10
            WeatherStep(START + step * 3 * HOUR + HOUR, Weather(if (isWet) 600 else 800, step.toDouble(), isNight = step % 8 > 4), if (isWet) 0.7 else 0.1)
        }
        val view = WeatherView(WeatherReport(Weather(800, 1.0)), START, steps)
        assertEquals(steps.take(5), view.nextHours(START))
        assertEquals(steps.subList(2, 7), view.nextHours(START + 5 * HOUR))
        assertEquals(Wet.Snow to steps[2].atMillis, view.nextWet(START))
        assertNull(view.nextWet(START + 8 * HOUR))
        assertNull(view.copy(report = WeatherReport(Weather(500, 1.0))).nextWet(START))

        // It begins at 8 in the morning in UTC.
        val days = view.nextDays(START, ZoneOffset.UTC)
        assertEquals((0L..4L).map { LocalDate.of(2026, 12, 31).plusDays(it) }, days.map { it.date })
        assertEquals(WeatherDay(LocalDate.of(2027, 1, 1), Weather(600, 10.0), coldest = 5.0, warmest = 12.0, chance = 0.7), days[1])
        assertEquals(WeatherDay(LocalDate.of(2026, 12, 31), Weather(600, 2.0), coldest = 0.0, warmest = 4.0, chance = 0.7, isToday = true), days.first())
        // Late in the evening nothing is left of today.
        assertEquals(LocalDate.of(2027, 1, 1), view.nextDays(START + 15 * HOUR, ZoneOffset.UTC).first().date)
        assertEquals(800 to 0.1, days[2].run { weather.code to chance })
        assertTrue(days.drop(1).none { it.weather.isNight })
        assertEquals(emptyList(), WeatherView(WeatherReport(Weather(800, 1.0)), START).nextDays(START, ZoneOffset.UTC))
    }

    @Test
    fun `the weather changes only when the map has moved far enough`() {
        // A degree of latitude is 111 km.
        val user = Spot(43.0, 0.0)
        val near = Spot(43.2, 0.0)
        val far = Spot(43.3, 0.0)
        assertNull(weatherSpot(null, near, user, 30))
        assertEquals(near, weatherSpot(null, near, user, 20))
        assertEquals(far, weatherSpot(null, far, user, 30))
        assertEquals(far, weatherSpot(far, Spot(43.5, 0.0), user, 30))
        assertEquals(Spot(43.6, 0.0), weatherSpot(far, Spot(43.6, 0.0), user, 30))
        // A town close by that was searched for stays, until the map is back.
        assertEquals(near, weatherSpot(near, Spot(43.15, 0.0), user, 30))
        assertNull(weatherSpot(near, Spot(43.01, 0.0), user, 30))
        assertNull(weatherSpot(Spot(50.0, 0.0), near, user, 30))
        // Nobody knows where the user is.
        assertEquals(far, weatherSpot(null, far, null, 30))
    }

    @Test
    fun `each place has its own weather, and that of the user stays`() = runTest {
        http.otherwise = ::answer
        val all = MapWeathers { weather() }
        val cairo = Spot(30.044, 31.236)
        all.at(null).refresh(spot!!)
        assertNull(all.at(cairo).state.value.view)
        all.at(cairo).refresh(cairo)
        assertEquals(cairo, all.at(cairo).view().spot)
        assertNull(all.at(Spot(48.2, 16.37)).state.value.view)
        assertEquals(spot, all.at(null).view().spot)
    }

    @Test
    fun `where the wind comes from`() {
        assertEquals(
            listOf(Direction.North, Direction.NorthEast, Direction.South, Direction.West, Direction.NorthWest, Direction.North),
            listOf(0.0, 23.0, 190.0, 270.0, 337.0, 360.0).map(::directionOf),
        )
    }

    @Test
    fun `the weather for photos and on the map have their own switches`() {
        val usual = GlobalSettings()
        assertTrue(usual.savesWeather && usual.showsWeather)
        val onlyMap = usual.withWeather(photos = false)
        assertTrue(!onlyMap.savesWeather && onlyMap.showsWeather)
        val none = onlyMap.withWeather(map = false)
        assertTrue(!none.savesWeather && !none.showsWeather)
        assertEquals(setOf(AiService.OpenWeather), none.switchedOff)
        assertTrue(none.withWeather(photos = true).run { savesWeather && !showsWeather })
        // From the page about usage and from the guided start.
        assertTrue(usual.copy(weatherWithPhotos = false, weatherOnMap = false).withService(AiService.OpenWeather, isOn = true).run { savesWeather && showsWeather })
    }

    private fun forecast() = (0 until 40).joinToString(",", """{"cod":"200","cnt":40,"list":[""", """],"city":{"timezone":7200}}""") {
        """{"dt":${START / 1000 + it * 10_800},"main":{"temp":14.5,"feels_like":14},"weather":[{"id":500,"main":"Rain","icon":"10d"}],"pop":0.32,"rain":{"3h":0.26},"sys":{"pod":"d"}}"""
    }

    private companion object {
        const val START = 1_798_704_000_000 // 31 December 2026, 8:00 UTC
        const val HOUR = 3_600_000L

        /** The examples in the documentation of OpenWeather. */
        const val NOW = """{"coord":{"lon":10.99,"lat":44.34},"weather":[{"id":501,"main":"Rain","description":"moderate rain","icon":"10d"}],"base":"stations",
            "main":{"temp":298.48,"feels_like":298.74,"temp_min":297.56,"temp_max":300.05,"pressure":1015,"humidity":64,"sea_level":1015,"grnd_level":933},
            "visibility":10000,"wind":{"speed":0.62,"deg":349,"gust":1.18},"rain":{"1h":3.16},"clouds":{"all":100},"dt":1661870592,
            "sys":{"type":2,"id":2075663,"country":"IT","sunrise":1661834187,"sunset":1661882248},"timezone":7200,"id":3163858,"name":"Zocca","cod":200}"""
        const val AIR = """{"coord":[50.0,50.0],"list":[{"dt":1606147200,"main":{"aqi":4.0},"components":{"co":203.609,"no":0.0,"no2":0.396,"o3":75.102,"so2":0.648,"pm2_5":23.253,"pm10":92.214,"nh3":0.117}}]}"""
    }
}
