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
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import java.io.IOException
import java.net.URLEncoder
import java.time.ZoneOffset
import java.util.Locale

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
    suspend fun now(latitude: Double, longitude: Double, key: ApiKey): Weather {
        if (!allowance.isOn) throw AiException(AiProblem.SwitchedOff)
        if (!meter.take(1, allowance.limit)) {
            allowance.onBudgetReached()
            throw AiException(AiProblem.LimitReached)
        }
        // Two decimals are about 1 km. The weather is the same there, and more is nobody's business.
        val here = String.format(Locale.ROOT, "lat=%.2f&lon=%.2f", latitude, longitude)
        val answer = try {
            withTimeoutOrNull(LONGEST_WAIT_MILLIS) { http.get("$ADDRESS?$here&units=metric&appid=${URLEncoder.encode(key.secret, "UTF-8")}") }
                ?: throw AiException(AiProblem.TooSlow)
        } catch (_: IOException) {
            throw AiException(AiProblem.NoConnection) // Without the cause, which could contain the address with the key.
        }
        // A refused question may count there too, so it stays in the count.
        if (answer.status != 200) throw problem(answer, key)
        return try {
            tolerantJson.decodeFromString<Answer>(answer.body).run {
                val sky = weather.first()
                Weather(sky.id, main.temp, isNight = sky.icon.endsWith('n'))
            }
        } catch (_: IllegalArgumentException) {
            throw AiException(AiProblem.Unclear)
        } catch (_: NoSuchElementException) {
            throw AiException(AiProblem.Unclear)
        }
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

    @Serializable
    private data class Answer(val weather: List<Condition>, val main: Numbers)

    /** The [icon] ends with "d" by day and with "n" by night. */
    @Serializable
    private data class Condition(val id: Int, val icon: String = "")

    @Serializable
    private data class Numbers(val temp: Double)

    companion object {
        const val ADDRESS = "https://api.openweathermap.org/data/2.5/weather"
        const val SITE = "https://openweathermap.org"
        private const val LONGEST_WAIT_MILLIS = 20_000L
    }
}
