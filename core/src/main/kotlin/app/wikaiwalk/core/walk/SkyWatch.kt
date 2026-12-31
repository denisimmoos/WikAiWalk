package app.wikaiwalk.core.walk

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.walk.GuideLine.Kind
import app.wikaiwalk.core.weather.OpenWeatherClient
import app.wikaiwalk.core.weather.Sky
import app.wikaiwalk.core.weather.SunTurn
import app.wikaiwalk.core.weather.WeatherReport
import app.wikaiwalk.core.weather.WeatherStep
import app.wikaiwalk.core.weather.WeatherView
import app.wikaiwalk.core.weather.Wet
import app.wikaiwalk.core.weather.nextSun
import app.wikaiwalk.core.weather.wetnessOf
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * What the guide could say about the sky now. It comes in about so many [minutes], and with 0 it can come at any time.
 * The guide says the same [id] once on a tour.
 */
data class SkyHint(val kind: Kind, val minutes: Int, val id: String = kind.name)

/** What an [AutoTour] asks about the sky. */
interface TourSky {
    /** What matters now, the most urgent first. Asked with each position of a running tour. */
    fun hintsAt(position: Position): List<SkyHint>

    /** What to expect on a tour that goes on [forMillis] more. Null as long as nobody knows it yet. */
    fun hintsForStart(position: Position, forMillis: Long): List<SkyHint>?

    object Unknown : TourSky {
        override fun hintsAt(position: Position) = emptyList<SkyHint>()
        override fun hintsForStart(position: Position, forMillis: Long) = emptyList<SkyHint>()
    }
}

/** How many minutes before the guide speaks. */
data class SkyTimes(val sun: Int = SkyWatch.USUAL_SUN_MINUTES, val rain: Int = SkyWatch.USUAL_RAIN_MINUTES)

/**
 * Looks at the sky for an automatic tour. Sunrise and sunset are calculated on the phone. Rain needs the user's key for
 * OpenWeather, and without a fresh forecast there is simply no hint. Use it on the main thread only.
 */
class SkyWatch(
    private val client: OpenWeatherClient,
    private val clock: WallClock,
    private val scope: CoroutineScope,
    private val times: () -> SkyTimes,
    /** False when the user has none, or doesn't want the weather. */
    private val hasKey: () -> Boolean,
    private val key: suspend () -> ApiKey?,
) : TourSky {
    private var asking: Job? = null
    private var triedAt: Long? = null
    private var hasFailed = false

    private var report: WeatherReport? = null
    private var steps: List<WeatherStep> = emptyList()
    private var reportAt: Long? = null
    private var stepsAt: Long? = null

    /** What is known of rain and snow until now, and how often some was newly expected. */
    private var outlook: Outlook? = null
    private var changes = 0

    private sealed interface Outlook {
        data object Dry : Outlook
        data object Falling : Outlook
        data class Expected(val wet: Wet) : Outlook
    }

    override fun hintsAt(position: Position): List<SkyHint> {
        val spot = Spot.of(position.latitude, position.longitude) ?: return emptyList()
        val now = clock.epochMillis()
        keepFresh(spot, now)
        return listOfNotNull(wet(now), sun(SunTurn.Set, spot, now), sun(SunTurn.Rise, spot, now))
    }

    override fun hintsForStart(position: Position, forMillis: Long): List<SkyHint>? {
        val now = clock.epochMillis()
        keepFresh(Spot.of(position.latitude, position.longitude) ?: return emptyList(), now)
        val hasSteps = isWithin(stepsAt, now, FRESH_MILLIS)
        if (asking?.isActive == true && !(hasSteps && isWithin(reportAt, now, FRESH_MILLIS))) return null
        if (!hasSteps) return emptyList()
        val ahead = steps.filter { it.atMillis > now && it.beginsAt < now + forMillis }
        // What is near enough already is said as always, and then not again.
        val wet = wet(now) ?: if (wetnessOf(skyNow(now)) != null) null else ahead.firstOrNull { it.beginsAt > now && it.wet != null }?.let {
            val kind = when (it.wet!!) {
                Wet.Rain -> Kind.RainLater
                Wet.Snow -> Kind.SnowLater
                Wet.Thunderstorm -> Kind.ThunderstormLater
            }
            SkyHint(kind, minutes(it.beginsAt - now))
        }
        val current = report?.takeIf { isWithin(reportAt, now, FRESH_MILLIS) }
        // Nobody needs sun cream in the dark.
        val warmth = (listOf(current?.weather to current?.feelsLike) + ahead.map { it.weather to it.feelsLike })
            .mapNotNull { (weather, feelsLike) -> weather?.takeUnless { it.isNight }?.let { maxOf(it.celsius, feelsLike ?: it.celsius) } }
        val hot = if (warmth.any { it.roundToInt() >= HOT_CELSIUS }) SkyHint(Kind.Hot, 0) else null
        return listOfNotNull(wet, hot)
    }

    private fun keepFresh(spot: Spot, now: Long) {
        if (!hasKey()) return forget()
        if (asking?.isActive != true && !isWithin(triedAt, now, if (hasFailed) AGAIN_AFTER_FAILURE_MILLIS else AGAIN_MILLIS)) {
            triedAt = now
            asking = scope.launch { ask(spot) }
        }
    }

    /** Switched off on the way: what is known counts no more. */
    private fun forget() {
        asking?.cancel()
        triedAt = null
        reportAt = null
        stepsAt = null
        outlook = null
    }

    private suspend fun ask(spot: Spot) {
        val key = key() ?: return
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
     * The free forecast only knows the chance for 3 whole hours. So the hint comes before the first of them, never
     * before the rain itself, which nobody knows. The same weather is one hint. When it has changed in between, it is a new one.
     */
    private fun wet(now: Long): SkyHint? {
        if (!isWithin(stepsAt, now, FRESH_MILLIS)) return null
        val at = steps.indexOfFirst { it.atMillis > now }
        // The first one that is known can begin later, for example with an answer that is not complete.
        val current = steps.getOrNull(at)?.takeIf { it.beginsAt <= now }
        val next = if (current == null) steps.getOrNull(at) else steps.getOrNull(at + 1)
        val falling = wetnessOf(skyNow(now))
        val coming = next?.takeIf { it.beginsAt - now <= times().rain * MINUTE }?.wet
        val known = falling ?: current?.wet
        val soon = if (coming != null && coming != known) SkyHint(kindOf(coming), minutes(next.beginsAt - now)) else null
        val nowOn = when {
            soon != null -> Outlook.Expected(coming!!)
            falling != null -> Outlook.Falling
            current?.wet != null -> Outlook.Expected(current.wet!!)
            else -> Outlook.Dry
        }
        if (nowOn is Outlook.Expected && nowOn != outlook) changes++
        outlook = nowOn
        val hint = when {
            // In the last minute it is as good as there.
            soon != null -> if (soon.minutes < 2) soon.copy(minutes = 0) else soon
            nowOn is Outlook.Expected && (steps[at].atMillis - now >= LEAST_LEFT_MILLIS || next?.wet != null) -> SkyHint(kindOf(nowOn.wet), 0)
            else -> return null
        }
        return hint.copy(id = "wet $changes")
    }

    private val WeatherStep.beginsAt get() = atMillis - STEP_MILLIS
    private val WeatherStep.wet: Wet? get() = if (chance < WeatherView.LIKELY) null else wetnessOf(weather.sky) ?: Wet.Rain

    private fun kindOf(wet: Wet) = when (wet) {
        Wet.Rain -> Kind.Rain
        Wet.Snow -> Kind.Snow
        Wet.Thunderstorm -> Kind.Thunderstorm
    }

    private fun sun(turn: SunTurn, spot: Spot, now: Long): SkyHint? {
        val minutes = minutes((nextSun(turn, spot, now) ?: return null) - now)
        if (minutes !in LEAST_SUN_MINUTES..times().sun) return null
        val kind = if (turn == SunTurn.Rise) Kind.Sunrise else if (skyNow(now) in CLEAR) Kind.SunsetClear else Kind.Sunset
        return SkyHint(kind, minutes, id = turn.name)
    }

    private fun minutes(millis: Long) = ((millis + 59_999) / 60_000).toInt()

    /** Not when the clock was set back in between. */
    private fun isWithin(then: Long?, now: Long, span: Long) = then != null && now - then in 0 until span

    companion object {
        private const val MINUTE = 60_000L
        const val AGAIN_MILLIS = 15 * MINUTE
        const val AGAIN_AFTER_FAILURE_MILLIS = 5 * MINUTE
        private const val FRESH_MILLIS = 60 * MINUTE

        /** Of the 3 hours of a step. With less left, their chance says little. */
        private const val LEAST_LEFT_MILLIS = 60 * MINUTE
        private const val STEP_MILLIS = 180 * MINUTE

        /** Later, there is nothing left to look forward to. */
        private const val LEAST_SUN_MINUTES = 2
        val SUN_MINUTES = 5..60
        const val USUAL_SUN_MINUTES = 20
        val RAIN_MINUTES = 5..30
        const val USUAL_RAIN_MINUTES = 15

        /** From here on, the guide thinks of sun cream and of drinking. */
        const val HOT_CELSIUS = 27
        private val CLEAR = setOf(Sky.Clear, Sky.FewClouds, Sky.SomeClouds)
    }
}
