@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.walk

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.walk.GuideLine.Kind
import app.wikaiwalk.core.weather.OpenWeatherClient
import app.wikaiwalk.core.weather.WeatherMeter
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class SkyWatchTest {
    private var key: ApiKey? = ApiKey.of("not-a-real-key-1234")
    private val http = FakeHttpClient()
    private val spot = Spot(43.31724, -1.98214)

    /** The sun sets there at 16:41. */
    private var start = "2026-12-31T10:00:00Z"
    private var now = 804

    /** By the hour at the end of each step: the chance and the number of the weather. */
    private var forecast = mapOf(12 to (0.1 to 804), 15 to (0.8 to 500), 18 to (0.1 to 804), 21 to (0.1 to 804))

    private fun TestScope.watch(): SkyWatch {
        val clock = WallClock { Instant.parse(start).toEpochMilli() + currentTime }
        http.otherwise = { url ->
            if ("forecast" in url) {
                val steps = forecast.map { (hour, it) -> """{"dt":${Instant.parse("2026-12-31T00:00:00Z").epochSecond + hour * 3600},"weather":[{"id":${it.second},"icon":"10d"}],"main":{"temp":9},"pop":${it.first}}""" }
                HttpAnswer(200, """{"list":$steps}""")
            } else HttpAnswer(200, """{"weather":[{"id":$now,"icon":"04d"}],"main":{"temp":9.0}}""")
        }
        return SkyWatch(OpenWeatherClient(http, WeatherMeter(MemoryTextStore(), clock), FakeAllowance(WeatherMeter.LIMIT)), clock, backgroundScope) { key }
    }

    private fun TestScope.hints(watch: SkyWatch): List<SkyHint> {
        watch.hintsAt(spot)
        runCurrent()
        return watch.hintsAt(spot)
    }

    private fun hintsAt(time: String): List<SkyHint> {
        start = "2026-12-31T${time}:00Z"
        lateinit var found: List<SkyHint>
        runTest { found = hints(watch()) }
        return found
    }

    @Test
    fun `rain is said for the hours in which it is likely`() {
        // The step until 12:00 is dry and still long enough to wait.
        assertEquals(emptyList(), hintsAt("10:00"))
        // Now the next one counts, although it only begins at 12:00.
        assertEquals(listOf(SkyHint(Kind.Rain, 239)), hintsAt("11:01"))
        assertEquals(listOf(SkyHint(Kind.Rain, 100)), hintsAt("13:20"))
        // The rest of these hours is too short to know anything about it.
        assertEquals(emptyList(), hintsAt("14:10"))
    }

    @Test
    fun `snow and a thunderstorm have their own words, and a little chance has none`() {
        forecast = mapOf(15 to (0.9 to 601))
        assertEquals(Kind.Snow, hintsAt("13:00").single().kind)
        forecast = mapOf(15 to (0.5 to 211))
        assertEquals(Kind.Thunderstorm, hintsAt("13:00").single().kind)
        forecast = mapOf(15 to (0.49 to 500))
        assertEquals(emptyList(), hintsAt("13:00"))
    }

    @Test
    fun `nobody needs a warning while it rains`() {
        now = 501
        assertEquals(emptyList(), hintsAt("13:00"))
    }

    @Test
    fun `the sunset is said 40 to 10 minutes before, with the light when the sky is clear`() {
        forecast = emptyMap()
        assertEquals(emptyList(), hintsAt("15:58"))
        val soon = hintsAt("16:11").single()
        assertEquals(Kind.Sunset, soon.kind)
        assertTrue(soon.minutes in 29..33, "$soon")
        now = 801
        assertEquals(Kind.SunsetClear, hintsAt("16:11").single().kind)
        assertEquals(emptyList(), hintsAt("16:35"))
        assertEquals(emptyList(), hintsAt("16:50"))
    }

    @Test
    fun `without a key, only the sunset is known, and nobody is asked`() {
        key = null
        assertEquals(emptyList(), hintsAt("13:00"))
        assertEquals(Kind.Sunset, hintsAt("16:11").single().kind)
        assertEquals(emptyList(), http.requests)
    }

    @Test
    fun `it asks every 15 minutes, and OpenWeather gets the position only to within a kilometre`() = runTest {
        val watch = watch()
        repeat(60) {
            watch.hintsAt(spot)
            advanceTimeBy(60_000)
        }
        runCurrent()
        assertEquals(8, http.requests.size)
        assertTrue(http.requests.all { "lat=43.32&lon=-1.98&" in it })
        assertFalse(http.requests.any { "43.317" in it })
    }

    @Test
    fun `after a failure it tries again after 5 minutes, and an old forecast is no news`() = runTest {
        start = "2026-12-31T12:30:00Z"
        val watch = watch()
        assertEquals(Kind.Rain, hints(watch).single().kind)
        http.otherwise = { HttpAnswer(500, "") }
        advanceTimeBy(15 * 60_000L)
        assertEquals(Kind.Rain, hints(watch).single().kind)
        val asked = http.requests.size
        advanceTimeBy(5 * 60_000L)
        hints(watch)
        assertEquals(asked + 2, http.requests.size)
        advanceTimeBy(41 * 60_000L)
        assertEquals(emptyList(), hints(watch))
    }

    @Test
    fun `when the weather is switched off on the way, the forecast counts no more`() = runTest {
        start = "2026-12-31T12:30:00Z"
        val watch = watch()
        assertEquals(1, hints(watch).size)
        key = null
        advanceTimeBy(15 * 60_000L)
        assertEquals(emptyList(), hints(watch))
    }
}
