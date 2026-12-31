package app.wikaiwalk.core.weather

import app.wikaiwalk.core.photo.Spot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

class PlaceWeatherTest {
    private var now = 1_000_000_000L
    private var onMap: WeatherView? = null
    private val asked = mutableListOf<Spot>()
    private var answer: Weather? = Weather(800, 20.0)
    private val weather = PlaceWeather({ now }, { onMap }) {
        asked += it
        answer
    }

    /** 0.01 degrees are 1.1 km. */
    private fun spot(latitude: Double) = Spot.of(latitude, 10.0)!!

    @Test
    fun `places close together share one question for ten minutes`() = runTest {
        assertEquals(20.0, weather.at(spot(0.0))?.celsius)
        answer = Weather(500, 10.0)
        assertEquals(20.0, weather.at(spot(0.01))?.celsius)
        assertEquals(10.0, weather.at(spot(1.0))?.celsius)
        assertEquals(2, asked.size)
        now += PlaceWeather.FRESH_MILLIS + 1
        assertEquals(10.0, weather.at(spot(0.0))?.celsius)
        assertEquals(3, asked.size)
    }

    @Test
    fun `takes the weather of the map only where and when it is true`() = runTest {
        onMap = WeatherView(WeatherReport(Weather(804, 5.0)), now, spot = spot(0.0))
        assertEquals(5.0, weather.at(spot(0.001))?.celsius)
        assertEquals(0, asked.size)
        assertEquals(20.0, weather.at(spot(0.5))?.celsius)
        now += PlaceWeather.FRESH_MILLIS + 1
        assertEquals(20.0, weather.at(spot(0.001))?.celsius)
    }

    @Test
    fun `without an answer there is no weather, and the next place asks again`() = runTest {
        answer = null
        assertEquals(null, weather.at(spot(0.0)))
        assertEquals(null, weather.at(spot(0.0)))
        assertEquals(2, asked.size)
    }
}
