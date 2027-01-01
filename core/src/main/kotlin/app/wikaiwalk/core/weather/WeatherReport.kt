package app.wikaiwalk.core.weather

import app.wikaiwalk.core.photo.Spot
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.roundToInt

/** The weather of now in detail. What OpenWeather doesn't say is null. */
data class WeatherReport(
    val weather: Weather,
    val feelsLike: Double? = null,
    val windMetersPerSecond: Double? = null,
    val windFrom: WindDirection? = null,
    /** In percent. */
    val humidity: Int? = null,
    val sunriseMillis: Long? = null,
    val sunsetMillis: Long? = null,
    /** The time there, which can be another one than on the phone. */
    val zone: ZoneOffset? = null,
    /** What OpenWeather calls the place. Null far away from everything. */
    val town: String? = null,
)

/** Where the wind comes from. */
enum class WindDirection {
    North, NorthEast, East, SouthEast, South, SouthWest, West, NorthWest,
    ;

    companion object {
        fun of(degrees: Double): WindDirection = entries[(degrees / 45).roundToInt().mod(entries.size)]
    }
}

/** From the best to the worst, as OpenWeather counts them from 1 to 5. */
enum class Air { Good, Fair, Moderate, Poor, VeryPoor }

/** The weather at one time of the forecast. The [chance] of rain or snow is from 0 to 1, for the 3 hours before. */
data class WeatherStep(val atMillis: Long, val weather: Weather, val chance: Double, val feelsLike: Double? = null, val windMetersPerSecond: Double? = null)

/** One day of the forecast, with the weather that matters most. Of today, only what is still to come. */
data class WeatherDay(val date: LocalDate, val weather: Weather, val coldest: Double, val warmest: Double, val chance: Double, val isToday: Boolean = false)

enum class Wet { Rain, Snow, Thunderstorm }

/** What falls from the [sky], or null when it is dry. */
fun wetnessOf(sky: Sky?): Wet? = when (sky) {
    Sky.Thunderstorm -> Wet.Thunderstorm
    Sky.LightSnow, Sky.Snow, Sky.HeavySnow, Sky.Sleet -> Wet.Snow
    Sky.Drizzle, Sky.LightRain, Sky.Rain, Sky.HeavyRain, Sky.FreezingRain -> Wet.Rain
    else -> null
}

/** What the map and its window show. */
data class WeatherView(
    val report: WeatherReport,
    /** When OpenWeather was asked for the [report]. */
    val atMillis: Long,
    val steps: List<WeatherStep> = emptyList(),
    val air: Air? = null,
    /** Where it is. */
    val spot: Spot? = null,
) {
    fun nextHours(now: Long): List<WeatherStep> = steps.filter { it.atMillis > now }.take(HOURS_SHOWN)

    /** The rest of today and the whole days after it. The forecast ends in the middle of one, which is left out. */
    fun nextDays(now: Long, zone: ZoneId): List<WeatherDay> {
        val today = dateOf(now, zone)
        return steps.filter { it.atMillis > now }.groupBy { dateOf(it.atMillis, zone) }.filterKeys { it <= today.plusDays(WHOLE_DAYS) }.toSortedMap().map { (date, ofDay) ->
            val wettest = ofDay.maxBy { it.chance }
            val noon = date.atTime(NOON, 0).atZone(zone).toInstant().toEpochMilli()
            val shown = if (wettest.chance >= LIKELY) wettest else ofDay.minBy { abs(it.atMillis - noon) }
            WeatherDay(date, if (date == today) shown.weather else shown.weather.copy(isNight = false), ofDay.minOf { it.weather.celsius }, ofDay.maxOf { it.weather.celsius }, wettest.chance, date == today)
        }
    }

    /** The first time in the next hours for which rain or snow is likely. Null while it already falls. */
    fun nextWet(now: Long): Pair<Wet, Long>? {
        if (wetnessOf(report.weather.sky) != null) return null
        val step = nextHours(now).firstOrNull { it.chance >= LIKELY } ?: return null
        return (wetnessOf(step.weather.sky) ?: Wet.Rain) to step.atMillis
    }

    companion object {
        private const val HOURS_SHOWN = 5
        private const val WHOLE_DAYS = 4L
        private const val NOON = 13

        /** The chance from which the app speaks of it. */
        const val LIKELY = 0.5

        private fun dateOf(millis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    }
}
