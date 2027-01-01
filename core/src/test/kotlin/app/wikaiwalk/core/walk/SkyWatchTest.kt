@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.walk

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.location.Position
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
    private val spot = Position(43.31724, -1.98214, 5.0, 0)

    /** The sun sets there at 16:41. */
    private var start = "2026-12-31T10:00:00Z"
    private var now = 804
    private var celsius = 9.0
    private var feels = 9.0

    /** Of now. */
    private var measured = 9.0
    private var wind = 1.0
    private var laterWind = 1.0
    private var icon = "10d"
    private var times = SkyTimes()

    /** By the hour at the end of each step: the chance and the number of the weather. */
    private var forecast = mapOf(12 to (0.1 to 804), 15 to (0.8 to 500), 18 to (0.1 to 804), 21 to (0.1 to 804))

    private fun TestScope.watch(): SkyWatch {
        val clock = WallClock { Instant.parse(start).toEpochMilli() + currentTime }
        http.otherwise = { url ->
            if ("forecast" in url) {
                val steps = forecast.map { (hour, it) -> """{"dt":${Instant.parse("2026-12-31T00:00:00Z").epochSecond + hour * 3600},"weather":[{"id":${it.second},"icon":"$icon"}],"main":{"temp":$celsius,"feels_like":$feels},"wind":{"speed":$laterWind},"pop":${it.first}}""" }
                HttpAnswer(200, """{"list":$steps}""")
            } else HttpAnswer(200, """{"weather":[{"id":$now,"icon":"$icon"}],"main":{"temp":$measured},"wind":{"speed":$wind}}""")
        }
        return SkyWatch(OpenWeatherClient(http, WeatherMeter(MemoryTextStore(), clock), FakeAllowance(WeatherMeter.LIMIT)), clock, backgroundScope, { times }, { key != null }) { key }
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

    private fun startAt(time: String, minutes: Int = 60): List<Kind> {
        start = "2026-12-31T${time}:00Z"
        lateinit var found: List<Kind>
        runTest {
            val watch = watch()
            assertEquals(null, watch.hintsForStart(spot, minutes * 60_000L))
            runCurrent()
            found = watch.hintsForStart(spot, minutes * 60_000L)!!.map { it.kind }
        }
        return found
    }

    private fun List<SkyHint>.said() = map { it.kind to it.minutes }

    @Test
    fun `rain is said as long before as the user wants, and without a time when it can come now`() {
        assertEquals(emptyList(), hintsAt("11:44"))
        assertEquals(listOf(Kind.Rain to 15), hintsAt("11:45").said())
        times = SkyTimes(rain = 30)
        assertEquals(listOf(Kind.Rain to 30), hintsAt("11:30").said())
        times = SkyTimes(rain = 5)
        assertEquals(emptyList(), hintsAt("11:54"))
        assertEquals(listOf(Kind.Rain to 0), hintsAt("11:59").said())
        assertEquals(listOf(Kind.Rain to 0), hintsAt("13:20").said())
        // The rest of these hours is too short to know anything about it.
        assertEquals(emptyList(), hintsAt("14:10"))
        // Unless it goes on.
        forecast = forecast + (18 to (0.6 to 500))
        assertEquals(listOf(Kind.Rain to 0), hintsAt("14:10").said())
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
    fun `nobody needs a warning while it rains, but of a thunderstorm after it`() {
        now = 501
        assertEquals(emptyList(), hintsAt("13:00"))
        assertEquals(emptyList(), hintsAt("11:50"))
        forecast = forecast + (18 to (0.6 to 211))
        assertEquals(listOf(Kind.Thunderstorm to 10), hintsAt("14:50").said())
    }

    @Test
    fun `the same rain is one hint, and changed weather is a new one`() = runTest {
        start = "2026-12-31T11:46:00Z"
        val watch = watch()
        fun TestScope.idAfter(minutes: Int): String? {
            advanceTimeBy(minutes * 60_000L)
            return hints(watch).firstOrNull()?.id
        }
        val first = idAfter(0)
        assertTrue(first != null)
        // Before and after the hours of the rain begin.
        assertEquals(first, idAfter(5))
        assertEquals(first, idAfter(20))
        // It rains, and then it is dry again.
        now = 501
        assertEquals(null, idAfter(15))
        now = 804
        val second = idAfter(15)
        assertTrue(second != null && second != first)
        assertEquals(second, idAfter(15))
        // The forecast becomes dry, and then wet again.
        forecast = forecast + (15 to (0.1 to 804))
        assertEquals(null, idAfter(15))
        forecast = forecast + (15 to (0.7 to 500)) + (18 to (0.7 to 500))
        assertFalse(idAfter(15) in setOf(null, first, second))
    }

    @Test
    fun `the sun is said as long before as the user wants, with the light when the sky is clear`() {
        forecast = emptyMap()
        assertEquals(emptyList(), hintsAt("16:18"))
        val soon = hintsAt("16:25").single()
        assertEquals(Kind.Sunset, soon.kind)
        assertTrue(soon.minutes in 15..19, "$soon")
        now = 801
        assertEquals(Kind.SunsetClear, hintsAt("16:25").single().kind)
        assertEquals(soon.id, hintsAt("16:25").single().id)
        assertEquals(emptyList(), hintsAt("16:50"))
        times = SkyTimes(sun = 60)
        assertEquals(Kind.SunsetClear, hintsAt("15:45").single().kind)
        times = SkyTimes(sun = 5)
        assertEquals(emptyList(), hintsAt("16:33"))
        // It rises at 7:40.
        assertEquals(emptyList(), hintsAt("07:30"))
        times = SkyTimes()
        assertEquals(Kind.Sunrise, hintsAt("07:25").single().kind)
    }

    @Test
    fun `at the start, only what falls into the time of the tour counts`() {
        assertEquals(listOf(Kind.Cloudy), startAt("10:00", minutes = 60))
        assertEquals(listOf(Kind.RainLater), startAt("10:00", minutes = 150))
        // Then it is the same hint as on the way.
        assertEquals(listOf(Kind.Rain), startAt("11:50"))
        assertEquals(listOf(Kind.Rain), startAt("13:00"))
    }

    @Test
    fun `at the start, hours that are nearly over say nothing, and the ones that come do`() {
        assertEquals(listOf(Kind.Cloudy), startAt("14:10"))
        forecast = forecast + (18 to (0.0 to 800))
        assertEquals(listOf(Kind.Sunny), startAt("14:10", minutes = 120))
        // The tour is over before they begin, so only the weather of now is left.
        assertEquals(listOf(Kind.Cloudy), startAt("14:10", minutes = 30))
    }

    @Test
    fun `while it falls, the start says whether it goes on, and what is worse`() {
        now = 501
        assertEquals(listOf(Kind.RainStays), startAt("13:00"))
        assertEquals(listOf(Kind.RainEnds), startAt("10:00"))
        assertEquals(listOf(Kind.RainEnds), startAt("14:10"))
        forecast = forecast + (18 to (0.6 to 211))
        assertEquals(listOf(Kind.ThunderstormLater), startAt("13:00", minutes = 150))
        now = 211
        assertEquals(listOf(Kind.ThunderstormNear), startAt("13:00", minutes = 150))
        now = 601
        feels = -2.0
        assertEquals(listOf(Kind.SnowFalls), startAt("10:00"))
    }

    @Test
    fun `a dry tour has a word about the sky that fits the light`() {
        fun startWith(code: Int, time: String = "12:30", before: Int = code): List<Kind> {
            now = before
            forecast = mapOf(9 to (0.0 to code), 12 to (0.0 to code), 15 to (0.0 to code), 18 to (0.0 to code), 21 to (0.0 to code))
            return startAt(time)
        }
        assertEquals(listOf(Kind.Sunny), startWith(800))
        assertEquals(listOf(Kind.Sunny), startWith(802))
        // The sun sets at 16:41 and rises at 7:40.
        assertEquals(listOf(Kind.ClearSky), startWith(800, "16:00"))
        assertEquals(listOf(Kind.StarryNight), startWith(800, "18:30"))
        assertEquals(listOf(Kind.ClearSky), startWith(800, "07:00"))
        assertEquals(listOf(Kind.Cloudy), startWith(803))
        // Not likely enough to speak of rain.
        assertEquals(listOf(Kind.Cloudy), startWith(500, before = 804))
        assertEquals(listOf(Kind.Foggy), startWith(741))
        assertEquals(listOf(Kind.BadAir), startWith(711))
        assertEquals(listOf(Kind.Windy), startWith(771))
        wind = 12.0
        assertEquals(listOf(Kind.Windy), startWith(800))
        wind = 1.0
        laterWind = 12.0
        assertEquals(listOf(Kind.Windy), startWith(800), "it only gets windy on the way")
    }

    @Test
    fun `a strong wind with rain or snow is one hint, and ice comes before both`() {
        laterWind = 12.0
        fun startWith(code: Int): List<Kind> {
            now = code
            forecast = mapOf(12 to (0.8 to code), 15 to (0.8 to code))
            return startAt("10:00")
        }
        assertEquals(listOf(Kind.WindyRain), startWith(500))
        assertEquals(listOf(Kind.WindySnow), startWith(601))
        assertEquals(listOf(Kind.Ice), startWith(511))
        assertEquals(listOf(Kind.ThunderstormNear), startWith(211))
        laterWind = 1.0
        assertEquals(listOf(Kind.RainStays), startWith(500))
        assertEquals(listOf(Kind.SnowFalls), startWith(601))
    }

    @Test
    fun `the cold is in the same hint as the sky, if it lasts`() {
        forecast = mapOf(12 to (0.0 to 804), 15 to (0.0 to 804))
        feels = 5.4
        measured = 5.0
        assertEquals(listOf(Kind.ColdDry), startAt("10:00"))
        feels = 6.0
        assertEquals(listOf(Kind.Cloudy), startAt("10:00"))
    }

    @Test
    fun `rain in a cold night is one hint, and a short tour promises no end of it`() {
        icon = "10n"
        feels = 1.0
        measured = 4.0
        now = 500
        forecast = mapOf(3 to (0.2 to 800), 6 to (0.1 to 800))
        assertEquals(listOf(Kind.ColdRainStays), startAt("00:29", minutes = 30))
        assertEquals(listOf(Kind.ColdRainEnds), startAt("00:29", minutes = 90))
        // Dry would be a guess.
        forecast = mapOf(3 to (0.4 to 804), 6 to (0.1 to 800))
        assertEquals(listOf(Kind.ColdRainStays), startAt("00:29", minutes = 90))
        now = 800
        assertEquals(listOf(Kind.ColdDry), startAt("00:29"))
        forecast = mapOf(3 to (0.0 to 800), 6 to (0.1 to 800))
        assertEquals(listOf(Kind.ColdStarry), startAt("00:29"))
        forecast = mapOf(3 to (0.8 to 500), 6 to (0.1 to 800))
        assertEquals(listOf(Kind.ColdRain), startAt("00:29"))
        forecast = mapOf(3 to (0.8 to 601), 6 to (0.1 to 800))
        assertEquals(listOf(Kind.Snow), startAt("00:29"))
    }

    @Test
    fun `heat with rain or a thunderstorm is one hint too`() {
        celsius = 29.0
        feels = 29.0
        measured = 25.0
        assertEquals(listOf(Kind.HotRain), startAt("10:00", minutes = 150))
        forecast = forecast + (15 to (0.8 to 211))
        assertEquals(listOf(Kind.HotStorm), startAt("10:00", minutes = 150))
        now = 211
        assertEquals(listOf(Kind.ThunderstormNear), startAt("13:00"))
    }

    @Test
    fun `nobody praises the evening light when rain is expected`() {
        now = 800
        forecast = mapOf(18 to (0.8 to 500))
        assertEquals(listOf(Kind.Rain, Kind.Sunset), hintsAt("16:25").map { it.kind })
    }

    @Test
    fun `the start waits for the newest weather and forgets what was before`() = runTest {
        start = "2026-12-31T10:00:00Z"
        now = 501
        val watch = watch()
        watch.hintsForStart(spot, 60 * 60_000L)
        runCurrent()
        assertEquals(listOf(Kind.RainEnds), watch.hintsForStart(spot, 60 * 60_000L)!!.map { it.kind })
        now = 804
        advanceTimeBy(40 * 60_000L)
        assertEquals(null, watch.hintsForStart(spot, 60 * 60_000L))
        runCurrent()
        assertEquals(listOf(Kind.Cloudy), watch.hintsForStart(spot, 60 * 60_000L)!!.map { it.kind })
    }

    @Test
    fun `it is hot from 27 degrees on, measured or felt, but not in the dark`() {
        forecast = mapOf(12 to (0.0 to 800))
        celsius = 26.4
        assertEquals(listOf(Kind.Sunny), startAt("10:00"))
        celsius = 26.5
        assertEquals(listOf(Kind.Hot), startAt("10:00"))
        celsius = 25.0
        feels = 28.0
        assertEquals(listOf(Kind.Hot), startAt("10:00"))
        icon = "10n"
        assertEquals(listOf(Kind.Sunny), startAt("10:00"))
        // The heat of a day that is nearly over needs no sun cream.
        icon = "10d"
        feels = 20.0
        celsius = 20.0
        measured = 30.0
        forecast = mapOf(18 to (0.0 to 800))
        assertEquals(listOf(Kind.Hot), startAt("15:30"))
        assertEquals(listOf(Kind.ClearSky), startAt("16:00"))
    }

    @Test
    fun `without an answer, the start waits for nothing`() = runTest {
        val watch = watch()
        http.otherwise = { HttpAnswer(500, "") }
        assertEquals(null, watch.hintsForStart(spot, 60_000))
        runCurrent()
        assertEquals(emptyList(), watch.hintsForStart(spot, 60_000))
        key = null
        assertEquals(emptyList(), watch().hintsForStart(spot, 60_000))
    }

    @Test
    fun `without a key, only the sunset is known, and nobody is asked`() {
        key = null
        assertEquals(emptyList(), hintsAt("13:00"))
        assertEquals(Kind.Sunset, hintsAt("16:25").single().kind)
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
