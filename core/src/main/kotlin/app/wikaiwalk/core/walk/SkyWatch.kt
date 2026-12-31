package app.wikaiwalk.core.walk

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.walk.GuideLine.Kind
import app.wikaiwalk.core.weather.OpenWeatherClient
import app.wikaiwalk.core.weather.Sky
import app.wikaiwalk.core.weather.WeatherReport
import app.wikaiwalk.core.weather.WeatherStep
import app.wikaiwalk.core.weather.WeatherView
import app.wikaiwalk.core.weather.Wet
import app.wikaiwalk.core.weather.nextSunset
import app.wikaiwalk.core.weather.wetnessOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** What the guide could say about the sky now. It comes within the next [minutes], or for the sun in so many. */
data class SkyHint(val kind: Kind, val minutes: Int)

/**
 * Looks at the sky for an automatic tour. The sunset is calculated on the phone. Rain needs the user's key for
 * OpenWeather, and without a fresh forecast there is simply no hint. Use it on one thread only.
 */
class SkyWatch(
    private val client: OpenWeatherClient,
    private val clock: WallClock,
    private val scope: CoroutineScope,
    /** Null when the user has none, or doesn't want the weather. */
    private val key: suspend () -> ApiKey?,
) {
    private var asking: Job? = null
    private var triedAt: Long? = null
    private var hasFailed = false

    private var report: WeatherReport? = null
    private var steps: List<WeatherStep> = emptyList()
    private var reportAt: Long? = null
    private var stepsAt: Long? = null

    /** The most urgent first. Called with each position of a running tour, and only then OpenWeather is asked. */
    fun hintsAt(spot: Spot): List<SkyHint> {
        val now = clock.epochMillis()
        if (asking?.isActive != true && !isWithin(triedAt, now, if (hasFailed) AGAIN_AFTER_FAILURE_MILLIS else AGAIN_MILLIS)) {
            triedAt = now
            asking = scope.launch { ask(spot) }
        }
        return listOfNotNull(wet(now), sunset(spot, now))
    }

    private suspend fun ask(spot: Spot) {
        val key = key()
        if (key == null) {
            // Switched off on the way: what is known counts no more.
            report = null
            steps = emptyList()
            return
        }
        coroutineScope {
            val newSteps = async { orNull { client.forecast(spot.latitude, spot.longitude, key) } }
            val newReport = async { orNull { client.report(spot.latitude, spot.longitude, key) } }
            newSteps.await()?.let {
                steps = it
                stepsAt = clock.epochMillis()
            }
            newReport.await()?.let {
                report = it
                reportAt = clock.epochMillis()
            }
            hasFailed = newSteps.await() == null || newReport.await() == null
        }
    }

    private suspend fun <T> orNull(ask: suspend () -> T): T? = try {
        ask()
    } catch (_: AiException) {
        null
    }

    private fun skyNow(now: Long): Sky? = report?.weather?.sky?.takeIf { isWithin(reportAt, now, FRESH_MILLIS) }

    /**
     * The free forecast only knows the chance for 3 whole hours. So the hint says until when it is likely, never at
     * which minute. When these hours are nearly over, the next ones count.
     */
    private fun wet(now: Long): SkyHint? {
        if (!isWithin(stepsAt, now, FRESH_MILLIS) || wetnessOf(skyNow(now)) != null) return null
        val step = steps.firstOrNull { it.atMillis - now >= LEAST_AHEAD_MILLIS } ?: return null
        if (step.atMillis - now > MOST_AHEAD_MILLIS || step.chance < WeatherView.LIKELY) return null
        val kind = when (wetnessOf(step.weather.sky)) {
            Wet.Snow -> Kind.Snow
            Wet.Thunderstorm -> Kind.Thunderstorm
            Wet.Rain, null -> Kind.Rain
        }
        return SkyHint(kind, minutes(step.atMillis - now))
    }

    private fun sunset(spot: Spot, now: Long): SkyHint? {
        val minutes = minutes((nextSunset(spot, now) ?: return null) - now)
        if (minutes !in SUNSET_MINUTES) return null
        return SkyHint(if (skyNow(now) in CLEAR) Kind.SunsetClear else Kind.Sunset, minutes)
    }

    private fun minutes(millis: Long) = ((millis + 59_999) / 60_000).toInt()

    /** Not when the clock was set back in between. */
    private fun isWithin(then: Long?, now: Long, span: Long) = then != null && now - then in 0 until span

    companion object {
        private const val MINUTE = 60_000L
        const val AGAIN_MILLIS = 15 * MINUTE
        const val AGAIN_AFTER_FAILURE_MILLIS = 5 * MINUTE
        private const val FRESH_MILLIS = 60 * MINUTE
        private const val LEAST_AHEAD_MILLIS = 60 * MINUTE

        /** One step of 3 hours after that. */
        private const val MOST_AHEAD_MILLIS = 240 * MINUTE

        /** Before the sunset. Early enough to find a nice view, and not in the last moment. */
        val SUNSET_MINUTES = 10..40
        private val CLEAR = setOf(Sky.Clear, Sky.FewClouds, Sky.SomeClouds)
    }
}
