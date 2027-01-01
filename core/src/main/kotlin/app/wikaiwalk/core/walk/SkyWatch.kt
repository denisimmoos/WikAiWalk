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

    /** What to expect on a tour that goes on [forMillis] more, all in one hint. Null as long as nobody knows it yet. */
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
        val spot = Spot.of(position.latitude, position.longitude) ?: return emptyList()
        keepFresh(spot, now)
        // What it knows from before could be over already.
        if (asking?.isActive == true) return null
        if (!isWithin(stepsAt, now, FRESH_MILLIS)) return emptyList()
        val ahead = steps.filter { it.atMillis > now && it.beginsAt < now + forMillis }
        // What is near enough already is said as always, and then not again.
        val falling = wetnessOf(skyNow(now))
        // While it rains, only a thunderstorm is news.
        val later = ahead.firstOrNull { it.beginsAt > now && it.wet != null && (falling == null || it.wet == Wet.Thunderstorm && falling != Wet.Thunderstorm) }
        // Hours with rain that are nearly over say nothing about the way.
        val coming = ahead.filter { it.beginsAt > now || it.wet == null || it.atMillis - now >= LEAST_LEFT_MILLIS }
        val wet = wet(now) ?: later?.let {
            val kind = when (it.wet!!) {
                Wet.Rain -> Kind.RainLater
                Wet.Snow -> Kind.SnowLater
                Wet.Thunderstorm -> Kind.ThunderstormLater
            }
            SkyHint(kind, minutes(it.beginsAt - now))
        } ?: falling?.let {
            val kind = when (it) {
                Wet.Rain -> if (forMillis >= LEAST_TO_END_MILLIS && coming.isNotEmpty() && coming.all { step -> step.chance < SURELY_DRY }) Kind.RainEnds else Kind.RainStays
                Wet.Snow -> Kind.SnowFalls
                Wet.Thunderstorm -> Kind.ThunderstormNear
            }
            SkyHint(kind, 0, START)
        }
        val current = report?.takeIf { isWithin(reportAt, now, FRESH_MILLIS) }
        val light = light(spot, now, (coming.firstOrNull()?.weather ?: current?.weather)?.isNight == true)
        // Nobody needs sun cream in the dark, or for the last light of a day that was hot.
        val warmth = (listOf(current?.weather?.takeIf { light == Kind.Sunny } to current?.feelsLike) + ahead.map { it.weather to it.feelsLike })
            .mapNotNull { (weather, feelsLike) -> weather?.takeUnless { it.isNight }?.let { maxOf(it.celsius, feelsLike ?: it.celsius) } }
        val isHot = warmth.any { it.roundToInt() >= HOT_CELSIUS }
        val skies = coming.mapNotNull { it.weather.sky }
        val isWindy = (skies + listOfNotNull(current?.weather?.sky)).any { it in WINDY } ||
            (coming.map { it.windMetersPerSecond } + current?.windMetersPerSecond).any { it != null && it >= WINDY_METERS }
        val isIcy = current?.weather?.sky == Sky.FreezingRain || coming.any { it.wet != null && it.weather.sky == Sky.FreezingRain }
        val sky = wet ?: dry(skies, current, light, isWindy)?.let { SkyHint(it, 0, START) }
        val felt = listOfNotNull(current?.let { it.feelsLike ?: it.weather.celsius }) + coming.map { it.feelsLike ?: it.weather.celsius }
        val isCold = felt.isNotEmpty() && felt.all { it.roundToInt() <= COLD_CELSIUS }
        if (sky == null) return if (isHot) listOf(SkyHint(Kind.Hot, 0, START)) else emptyList()
        val windy = if (isWindy) inTheWind(sky.kind) else sky.kind
        val kind = when {
            isIcy && windy !in STORMS -> Kind.Ice
            isHot -> inTheHeat(sky.kind)
            windy != sky.kind -> windy
            isCold -> inTheCold(sky.kind)
            else -> sky.kind
        }
        return listOf(sky.copy(kind = kind))
    }

    /** What is dangerous stays as it is. */
    private fun inTheHeat(kind: Kind) = when (kind) {
        Kind.Rain, Kind.RainLater, Kind.RainStays, Kind.RainEnds -> Kind.HotRain
        Kind.Thunderstorm, Kind.ThunderstormLater -> Kind.HotStorm
        Kind.Sunny, Kind.StarryNight, Kind.ClearSky, Kind.Cloudy, Kind.Foggy -> Kind.Hot
        else -> kind
    }

    /** These think of warm clothes too. A dry wind has its own words already. */
    private fun inTheWind(kind: Kind) = when (kind) {
        Kind.Rain, Kind.RainLater, Kind.RainStays, Kind.RainEnds -> Kind.WindyRain
        Kind.Snow, Kind.SnowLater, Kind.SnowFalls -> Kind.WindySnow
        else -> kind
    }

    /** With snow, the guide thinks of warm clothes anyway. */
    private fun inTheCold(kind: Kind) = when (kind) {
        Kind.Rain, Kind.RainLater -> Kind.ColdRain
        Kind.RainStays -> Kind.ColdRainStays
        Kind.RainEnds -> Kind.ColdRainEnds
        Kind.Sunny -> Kind.ColdSunny
        Kind.StarryNight -> Kind.ColdStarry
        Kind.ClearSky, Kind.Cloudy -> Kind.ColdDry
        Kind.Foggy -> Kind.ColdFog
        Kind.Windy -> Kind.ColdWind
        else -> kind
    }

    /** What matters most of the hours that come. Without them, what it is now. */
    private fun dry(coming: List<Sky>, current: WeatherReport?, light: Kind, isWindy: Boolean): Kind? {
        val skies = coming.ifEmpty { listOfNotNull(current?.weather?.sky) }
        return when {
            skies.isEmpty() -> null
            isWindy -> Kind.Windy
            skies.any { it in BAD_AIR } -> Kind.BadAir
            skies.any { it in FOGGY } -> Kind.Foggy
            skies.all { it in CLEAR } -> light
            else -> Kind.Cloudy
        }
    }

    /** How a clear sky looks, now and for a while. */
    private fun light(spot: Spot, now: Long, isNight: Boolean): Kind {
        val rise = nextSun(SunTurn.Rise, spot, now)
        val set = nextSun(SunTurn.Set, spot, now)
        val next = listOfNotNull(rise, set).minOrNull()
        return when {
            // Far in the north and south.
            next == null -> if (isNight) Kind.StarryNight else Kind.Sunny
            next - now < TWILIGHT_MILLIS -> Kind.ClearSky
            next == set -> Kind.Sunny
            else -> Kind.StarryNight
        }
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
        val kind = if (turn == SunTurn.Rise) Kind.Sunrise else if (skyNow(now) in CLEAR && (outlook ?: Outlook.Dry) == Outlook.Dry) Kind.SunsetClear else Kind.Sunset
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

        /** Measured or felt, as long as the tour goes on. */
        const val COLD_CELSIUS = 5

        /** A strong wind, 6 on the Beaufort scale. */
        private const val WINDY_METERS = 10.8

        /** Before the sun rises or sets, the guide speaks neither of sunshine nor of stars. */
        private const val TWILIGHT_MILLIS = 60 * MINUTE

        /** Said once at the start, also when the forecast changes a moment later. */
        private const val START = "start"

        /** The forecast knows only 3 hours at once. So the guide promises the end of a rain only on a tour that is long enough, and with a small chance of more. */
        private const val LEAST_TO_END_MILLIS = 60 * MINUTE
        private const val SURELY_DRY = 0.3
        private val STORMS = setOf(Kind.Thunderstorm, Kind.ThunderstormLater, Kind.ThunderstormNear)
        private val WINDY = setOf(Sky.Squalls, Sky.Tornado)
        private val BAD_AIR = setOf(Sky.Smoke, Sky.Dust, Sky.Ash)
        private val FOGGY = setOf(Sky.Mist, Sky.Fog, Sky.Haze)
        private val CLEAR = setOf(Sky.Clear, Sky.FewClouds, Sky.SomeClouds)
    }
}
