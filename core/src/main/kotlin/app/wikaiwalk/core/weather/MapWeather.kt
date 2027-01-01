package app.wikaiwalk.core.weather

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.photo.metersTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * For which place the map shows the weather after the user has moved it to the [middle]. Null is where the [user] is.
 * [shown] is the place until now. It changes only after [kilometers], so that a little look around asks nobody.
 */
fun weatherSpot(shown: Spot?, middle: Spot, user: Spot?, kilometers: Int): Spot? {
    val fromUser = user?.metersTo(middle)
    if (fromUser != null && fromUser <= PlaceWeather.SAME_METERS) return null
    val before = shown ?: user
    if (before != null && before.metersTo(middle) < kilometers * 1_000) return shown
    return middle.takeIf { fromUser == null || fromUser >= kilometers * 1_000 }
}

/** The weather for the map: where the user is, and at the place that the user looks at elsewhere. */
class MapWeathers(private val create: () -> MapWeather) {
    /** It stays while the user looks elsewhere, and is there at once when the map comes back. */
    val here: MapWeather = create()

    private var elsewhere: Pair<Spot, MapWeather>? = null

    /** Each place begins without weather, so that none is ever shown with that of another one. */
    fun at(spot: Spot?): MapWeather {
        if (spot == null) return here
        return (elsewhere?.takeIf { it.first == spot } ?: (spot to create()).also { elsewhere = it }).second
    }
}

/** The weather at one place, for the map. It asks rarely by itself, and at once when the user wants to know more. */
class MapWeather(private val client: OpenWeatherClient, private val clock: WallClock, private val key: () -> ApiKey?) {
    data class State(
        /** Null as long as there is none, and when the last one is too old to be true. */
        val view: WeatherView? = null,
        /** The user waits for it. */
        val isAsking: Boolean = false,
        /** Why there is nothing newer. */
        val problem: AiException? = null,
    )

    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState

    private val mutex = Mutex()
    private var triedAt: Long? = null

    /** Another one may be right where this one was refused. */
    private var triedKey: String? = null
    private var detailedAt: Long? = null
    private var forecastAt: Long? = null

    /** Goes on as long as the map is open. [spot] is the place then. */
    suspend fun keepFresh(minutes: Int, spot: () -> Spot?) {
        while (true) {
            forgetOld()
            val pause = if (state.value.problem?.problem in PASSING) minOf(minutes, MINUTES_AFTER_FAILURE) else minutes
            val left = leftUntilNext(pause)
            if (left > 0) {
                // Not longer, so that weather that is too old leaves the map in time.
                delay(left.coerceAtMost(LONGEST_NAP_MILLIS))
                continue
            }
            val here = spot() ?: return
            // A tap may have asked while this waited for it.
            mutex.withLock { if (leftUntilNext(pause) == 0L && !askNow(here)) return }
        }
    }

    /** After a tap: the weather of now, and then the forecast and the air. One that is missing doesn't keep the others away. */
    suspend fun refresh(spot: Spot) {
        mutableState.update { it.copy(isAsking = true) }
        try {
            mutex.withLock {
                // Several taps in a row are one question.
                val isNew = left(state.value.view?.atMillis, AGAIN_AFTER_TAP_MILLIS) > 0 && state.value.problem == null
                if (isNew && left(detailedAt, AGAIN_AFTER_TAP_MILLIS) > 0) return
                if (!isNew && (!askNow(spot) || state.value.problem != null)) return
                val key = key() ?: return
                coroutineScope {
                    val steps = async { orProblem { client.forecast(spot.latitude, spot.longitude, key) } }
                    val air = async { orProblem { client.air(spot.latitude, spot.longitude, key) } }
                    val newSteps = steps.await()
                    val newAir = air.await()
                    // What didn't come is asked again with the next tap.
                    if (newSteps != null) forecastAt = clock.epochMillis()
                    detailedAt = if (newSteps != null && newAir != null) clock.epochMillis() else null
                    mutableState.update { state -> state.copy(view = state.view?.run { copy(steps = newSteps ?: this.steps, air = newAir) }) }
                }
            }
        } finally {
            mutableState.update { it.copy(isAsking = false) }
        }
    }

    /** False without a key, and then there is nothing to show either. */
    private suspend fun askNow(spot: Spot): Boolean {
        val key = key() ?: return false.also { mutableState.update { State(isAsking = it.isAsking) } }
        triedAt = clock.epochMillis()
        triedKey = key.secret
        try {
            val report = client.report(spot.latitude, spot.longitude, key)
            val now = clock.epochMillis()
            // The map goes on asking only for the weather of now. The forecast of this morning is no news in the evening.
            val hasForecast = left(forecastAt, OLDEST_FORECAST_MILLIS) > 0
            mutableState.update { it.copy(view = it.view?.takeIf { hasForecast }?.copy(report = report, atMillis = now, spot = spot) ?: WeatherView(report, now, spot = spot), problem = null) }
        } catch (e: AiException) {
            mutableState.update { it.copy(problem = e) }
        } catch (e: CancellationException) {
            // The map was closed before the answer came, so this one doesn't count.
            triedAt = null
            throw e
        }
        return true
    }

    private suspend fun <T> orProblem(ask: suspend () -> T): T? = try {
        ask()
    } catch (_: AiException) {
        null
    }

    private fun forgetOld() = mutableState.update {
        if (it.view != null && left(it.view.atMillis, OLDEST_SHOWN_MILLIS) <= 0) it.copy(view = null) else it
    }

    private fun leftUntilNext(minutes: Int): Long = if (key()?.secret == triedKey) left(triedAt, minutes * MINUTE) else 0

    /** Of the [span] since [then]. Nothing when the clock was set back in between. */
    private fun left(then: Long?, span: Long): Long {
        val passed = clock.epochMillis() - (then ?: return 0)
        return if (passed in 0..span) span - passed else 0
    }

    companion object {
        const val USUAL_MINUTES = 15

        /** OpenWeather has nothing newer more often than [every 10 minutes](https://old.openweathermap.org/appid). */
        val MINUTES = 10..30

        /** How far the map must move for the weather of another place. */
        val KILOMETERS = 10..100 step 5
        const val USUAL_KILOMETERS = 30
        private const val MINUTE = 60_000L
        private const val MINUTES_AFTER_FAILURE = 5
        private const val LONGEST_NAP_MILLIS = 5 * MINUTE
        private const val AGAIN_AFTER_TAP_MILLIS = MINUTE
        private const val OLDEST_SHOWN_MILLIS = 120 * MINUTE
        private const val OLDEST_FORECAST_MILLIS = 180 * MINUTE
        private val PASSING = setOf(AiProblem.NoConnection, AiProblem.TooSlow, AiProblem.ServiceDown, AiProblem.TooManyRequests)
    }
}
