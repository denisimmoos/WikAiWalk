@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.weather

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.usage.AlertKind
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeatherTest {
    private val secret = "not-a-real-key-1234"
    private var key: ApiKey? = ApiKey.of(secret)
    private val http = FakeHttpClient()
    private val store = MemoryTextStore()
    private val allowance = FakeAllowance(WeatherMeter.LIMIT)
    private val photos = Photos(store)
    private val spot = Spot(43.31724, -1.98214)

    private fun TestScope.time() = WallClock { START + currentTime }
    private fun TestScope.client() = OpenWeatherClient(http, WeatherMeter(store, time()), allowance)
    private fun TestScope.noted() = PhotoWeather(client(), photos, time()) { key }
    private fun photo() = photos.add(listOf(NewPhoto("content://1", START, isOwn = true, takenAt = spot)), null).single()
    private val saved get() = Photos(store).all.value.single().weather

    @Test
    fun `the weather is saved with the photo, and OpenWeather gets the position only to within a kilometre`() = runTest {
        http.add(rain())
        noted().note(photo(), spot)
        assertEquals(Weather(500, 11.6, isNight = true), saved)
        assertEquals(Sky.LightRain, saved?.sky)
        assertTrue("lat=43.32&lon=-1.98&units=metric" in http.requests.single(), http.requests.single())
    }

    @Test
    fun `without a key or a position nobody is asked`() = runTest {
        noted().note(photo(), null)
        key = null
        noted().note(photo(), spot)
        assertEquals(emptyList(), http.requests)
        assertNull(saved)
    }

    @Test
    fun `without internet it tries again, but not when the weather may have changed`() = runTest {
        http.add(null)
        http.add(HttpAnswer(503, ""))
        http.add(rain())
        val weather = noted()
        weather.note(photo(), spot)
        assertEquals(500, saved?.code)
        assertNull(weather.problem.value)
        assertTrue(currentTime < 15 * 60_000)

        http.otherwise = { null }
        val asked = http.requests.size
        weather.note(photo().copy(takenAtMillis = START + currentTime), spot)
        assertEquals(AiProblem.NoConnection, weather.problem.value?.problem)
        assertEquals(4, http.requests.size - asked)
        weather.note(photo().copy(takenAtMillis = START - 3_600_000), spot)
        assertEquals(5, http.requests.size - asked)
    }

    @Test
    fun `a refused key is asked once and never shown`() = runTest {
        http.add(HttpAnswer(401, """{"cod":401, "message":"Invalid API key $secret."}"""))
        val weather = noted()
        weather.note(photo(), spot)
        assertEquals(AiProblem.Refused, weather.problem.value?.problem)
        assertFalse(secret in weather.problem.value?.detail.orEmpty())
        assertEquals(1, http.requests.size)
        assertNull(saved)
    }

    @Test
    fun `a photo that was removed or moved meanwhile`() = runTest {
        val photo = photo()
        photos.remove(photo.id)
        // It has the same number as the one before.
        val next = photos.add(listOf(NewPhoto("content://2", START, isOwn = true)), null).single()
        assertEquals(photo.id, next.id)
        http.add(rain())
        noted().note(photo, spot)
        assertNull(saved)
    }

    @Test
    fun `the user's budget and switch count, also for the test of a key`() = runTest {
        allowance.limit = 1
        http.add(rain())
        assertNull(client().test(key!!))
        assertFalse("43.3" in http.requests.single())
        assertEquals(AiProblem.LimitReached, client().test(key!!)?.problem)
        assertEquals(listOf(AlertKind.BudgetReached), allowance.alerts)
        allowance.isOn = false
        assertEquals(AiProblem.SwitchedOff, client().test(key!!)?.problem)
        assertEquals(1, http.requests.size)
    }

    @Test
    fun `an answer without weather is unclear`() = runTest {
        for (body in listOf("", "<html>", "{}", """{"weather":[],"main":{"temp":1}}""", """{"weather":[{"id":800}],"main":{}}""")) {
            http.add(HttpAnswer(200, body))
            assertEquals(AiProblem.Unclear, client().test(key!!)?.problem, body)
        }
    }

    /** From OpenWeather on 28 December 2026, for the Eiffel Tower. The first condition is the main one. */
    @Test
    fun `a real answer is understood`() = runTest {
        http.add(HttpAnswer(200, """{"coord":{"lon":2.29,"lat":48.86},"weather":[{"id":300,"main":"Drizzle","description":"light intensity drizzle","icon":"09d"},{"id":701,"main":"Mist","description":"mist","icon":"50d"}],"base":"stations","main":{"temp":10.47,"feels_like":10.13,"temp_min":9.68,"temp_max":11.19,"pressure":1024,"humidity":98,"sea_level":1024,"grnd_level":1014},"visibility":10000,"wind":{"speed":4.63,"deg":300},"clouds":{"all":75},"dt":1798454018,"sys":{"type":2,"id":2012208,"country":"FR","sunrise":1798443838,"sunset":1798473622},"timezone":3600,"id":2990611,"name":"Neuilly-sur-Seine","cod":200}"""))
        assertEquals(Weather(300, 10.47), client().now(48.8584, 2.2945, key!!))
    }

    @Test
    fun `every number of OpenWeather has words, and an unknown one has none`() {
        val known = listOf(200, 201, 202, 210, 211, 212, 221, 230, 231, 232, 300, 301, 302, 310, 311, 312, 313, 314, 321) +
            listOf(500, 501, 502, 503, 504, 511, 520, 521, 522, 531, 600, 601, 602, 611, 612, 613, 615, 616, 620, 621, 622) +
            listOf(701, 711, 721, 731, 741, 751, 761, 762, 771, 781, 800, 801, 802, 803, 804)
        assertEquals(emptyList(), known.filter { Sky.of(it) == null })
        assertEquals(Sky.entries.toSet(), known.map { Sky.of(it) }.toSet())
        assertNull(Sky.of(999))
    }

    /** In the format of OpenWeather's documentation. */
    private fun rain() = HttpAnswer(200, """{"coord":{"lon":-1.98,"lat":43.32},"weather":[{"id":500,"main":"Rain","description":"light rain","icon":"10n"}],"main":{"temp":11.6,"feels_like":11.1,"humidity":87},"dt":1798452000,"timezone":3600,"cod":200}""")

    private companion object {
        const val START = 1_800_000_000_000
    }
}
