package app.wikaiwalk.core.weather

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.photo.metersTo

/** The weather of now at the places of a tour. Places close together share one question, also with the map. */
class PlaceWeather(
    private val clock: WallClock,
    /** What the map shows. */
    private val onMap: () -> WeatherView?,
    /** Null when the user wants no weather, or when there is no answer. */
    private val ask: suspend (Spot) -> Weather?,
) {
    private class Known(val spot: Spot, val atMillis: Long, val weather: Weather)

    @Volatile
    private var known = emptyList<Known>()

    suspend fun at(spot: Spot): Weather? {
        val map = onMap()?.let { view -> view.spot?.let { Known(it, view.atMillis, view.report.weather) } }
        known = known.filter(::isFresh)
        (known + listOfNotNull(map)).filter { isFresh(it) && it.spot.metersTo(spot) <= SAME_METERS }.maxByOrNull { it.atMillis }?.let { return it.weather }
        val asked = clock.epochMillis()
        return ask(spot)?.also { known = known + Known(spot, asked, it) }
    }

    private fun isFresh(one: Known) = clock.epochMillis() - one.atMillis in 0..FRESH_MILLIS

    companion object {
        /** OpenWeather has nothing newer more often. */
        const val FRESH_MILLIS = 10 * 60_000L
        const val SAME_METERS = 2_000.0
    }
}
