package app.wikaiwalk.core.weather

import kotlinx.serialization.Serializable

/** The weather at one place and time. */
@Serializable
data class Weather(
    /** The number that [OpenWeather gives to a condition](https://openweathermap.org/api/weather-conditions). */
    val code: Int,
    val celsius: Double,
    val isNight: Boolean = false,
) {
    /** Null for a number that this version doesn't know. */
    val sky: Sky? get() = Sky.of(code)
}

enum class Degrees { Celsius, Fahrenheit }

/** What it looks like, for a few words and a symbol. */
enum class Sky {
    Clear, FewClouds, SomeClouds, Cloudy, Overcast,
    Drizzle, LightRain, Rain, HeavyRain, FreezingRain,
    LightSnow, Snow, HeavySnow, Sleet,
    Thunderstorm, Mist, Fog, Haze, Smoke, Dust, Ash, Squalls, Tornado,
    ;

    companion object {
        fun of(code: Int): Sky? = when (code) {
            in 200..299 -> Thunderstorm
            in 300..399 -> Drizzle
            500, 520 -> LightRain
            502, 503, 504, 522 -> HeavyRain
            511 -> FreezingRain
            in 500..599 -> Rain
            600, 620 -> LightSnow
            602, 622 -> HeavySnow
            in 611..616 -> Sleet
            in 600..699 -> Snow
            701 -> Mist
            711 -> Smoke
            721 -> Haze
            731, 751, 761 -> Dust
            741 -> Fog
            762 -> Ash
            771 -> Squalls
            781 -> Tornado
            800 -> Clear
            801 -> FewClouds
            802 -> SomeClouds
            803 -> Cloudy
            804 -> Overcast
            else -> null
        }
    }
}
