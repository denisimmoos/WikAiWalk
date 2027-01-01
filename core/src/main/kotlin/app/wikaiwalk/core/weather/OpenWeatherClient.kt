package app.wikaiwalk.core.weather

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.KeyTester
import app.wikaiwalk.core.storage.Meter
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.tolerantJson
import app.wikaiwalk.core.usage.Allowance
import app.wikaiwalk.core.usage.takeOrFail
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.IOException
import java.net.URLEncoder
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Questions about the weather in a month. */
class WeatherMeter(store: TextStore, clock: WallClock) : Meter(store, clock, FILE, ZoneOffset.UTC, whenBroken = 0) {
    companion object {
        const val FILE = "weather-questions.json"

        /** What is free. OpenWeather refuses more, and charges nothing for them. */
        const val LIMIT = 1_000_000L
    }
}

/** Asks OpenWeather for the weather of now, with the user's own free key. It doesn't know the weather of the past. */
class OpenWeatherClient(private val http: HttpClient, private val meter: WeatherMeter, private val allowance: Allowance) : KeyTester {
    @Throws(AiException::class)
    suspend fun now(latitude: Double, longitude: Double, key: ApiKey): Weather = report(latitude, longitude, key).weather

    /** The weather of now, with everything that OpenWeather says about it. */
    @Throws(AiException::class)
    suspend fun report(latitude: Double, longitude: Double, key: ApiKey): WeatherReport = ask<Answer, _>("weather", latitude, longitude, key) {
        WeatherReport(
            weather.first().with(main.temp),
            feelsLike = main.feelsLike,
            windMetersPerSecond = wind?.speed,
            windFrom = wind?.deg?.let(WindDirection::of),
            humidity = main.humidity?.roundToInt(),
            // There is none where the sun stays up or down all day.
            sunriseMillis = sys?.sunrise?.takeIf { it > 0 }?.let { it * 1000 },
            sunsetMillis = sys?.sunset?.takeIf { it > 0 }?.let { it * 1000 },
            zone = timezone?.takeIf { abs(it) <= ZoneOffset.MAX.totalSeconds }?.let(ZoneOffset::ofTotalSeconds),
            town = name?.ifBlank { null },
        )
    }

    /** For 5 days, in steps of 3 hours. The one for each hour isn't free. */
    @Throws(AiException::class)
    suspend fun forecast(latitude: Double, longitude: Double, key: ApiKey): List<WeatherStep> = ask<Forecast, _>("forecast", latitude, longitude, key) {
        list.map { WeatherStep(it.dt * 1000, it.weather.first().with(it.main.temp), (it.pop ?: 0.0).coerceIn(0.0, 1.0), it.main.feelsLike, it.wind?.speed) }.sortedBy { it.atMillis }
    }

    /** Null for a number that this version doesn't know. */
    @Throws(AiException::class)
    suspend fun air(latitude: Double, longitude: Double, key: ApiKey): Air? = ask<Pollution, _>("air_pollution", latitude, longitude, key) {
        Air.entries.getOrNull(list.first().main.aqi.roundToInt() - 1)
    }

    private suspend inline fun <reified T, R> ask(what: String, latitude: Double, longitude: Double, key: ApiKey, read: T.() -> R): R {
        val body = answerTo(what, latitude, longitude, key)
        return try {
            tolerantJson.decodeFromString<T>(body).read()
        } catch (_: IllegalArgumentException) {
            throw AiException(AiProblem.Unclear)
        } catch (_: NoSuchElementException) {
            throw AiException(AiProblem.Unclear)
        }
    }

    private suspend fun answerTo(what: String, latitude: Double, longitude: Double, key: ApiKey): String {
        if (!allowance.isOn) throw AiException(AiProblem.SwitchedOff)
        meter.takeOrFail(1, allowance)
        // Two decimals are about 1 km. The weather is the same there, and more is nobody's business.
        val here = String.format(Locale.ROOT, "lat=%.2f&lon=%.2f", latitude, longitude)
        val answer = try {
            withTimeoutOrNull(LONGEST_WAIT_MILLIS) { http.get("$ADDRESS/$what?$here&units=metric&appid=${URLEncoder.encode(key.secret, "UTF-8")}") }
                ?: throw AiException(AiProblem.TooSlow)
        } catch (_: IOException) {
            throw AiException(AiProblem.NoConnection) // Without the cause, which could contain the address with the key.
        }
        // A refused question may count there too, so it stays in the count.
        if (answer.status != 200) throw problem(answer, key)
        return answer.body
    }

    /** At the Eiffel Tower, never at the position of the user. */
    override suspend fun test(key: ApiKey): AiException? = try {
        now(48.8584, 2.2945, key)
        null
    } catch (e: AiException) {
        e
    }

    private fun problem(answer: HttpAnswer, key: ApiKey): AiException {
        val message = try {
            tolerantJson.decodeFromString<Failure>(answer.body).message
        } catch (_: IllegalArgumentException) {
            null
        }
        return AiException(AiProblem.of(answer.status), key.hideIn(message))
    }

    @Serializable
    private data class Failure(val message: String? = null)

    /** The [timezone] is in seconds from UTC. */
    @Serializable
    private data class Answer(val weather: List<Condition>, val main: Numbers, val wind: Wind? = null, val sys: Sun? = null, val timezone: Int? = null, val name: String? = null)

    /** The [icon] ends with "d" by day and with "n" by night. */
    @Serializable
    private data class Condition(val id: Int, val icon: String = "") {
        fun with(celsius: Double) = Weather(id, celsius, isNight = icon.endsWith('n'))
    }

    @Serializable
    private data class Numbers(val temp: Double, @SerialName("feels_like") val feelsLike: Double? = null, val humidity: Double? = null)

    @Serializable
    private data class Wind(val speed: Double? = null, val deg: Double? = null)

    @Serializable
    private data class Sun(val sunrise: Long? = null, val sunset: Long? = null)

    @Serializable
    private data class Forecast(val list: List<Step>)

    @Serializable
    private data class Step(val dt: Long, val weather: List<Condition>, val main: Numbers, val pop: Double? = null, val wind: Wind? = null)

    @Serializable
    private data class Pollution(val list: List<Moment>) {
        @Serializable
        data class Moment(val main: Index)

        @Serializable
        data class Index(val aqi: Double)
    }

    companion object {
        const val ADDRESS = "https://api.openweathermap.org/data/2.5"
        const val SITE = "https://openweathermap.org"
        private const val LONGEST_WAIT_MILLIS = 20_000L
    }
}
