package app.wikaiwalk.core.weather

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.photo.Spot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Writes down the weather with a photo that was just taken. Without it, the photo is as good as before. */
class PhotoWeather(
    private val client: OpenWeatherClient,
    private val photos: Photos,
    private val clock: WallClock,
    private val key: () -> ApiKey?,
) {
    private val mutableProblem = MutableStateFlow<AiException?>(null)

    /** Why the last photo has no weather, for the settings. */
    val problem: StateFlow<AiException?> = mutableProblem

    /** On a walk, the internet is often gone for a moment. So it tries again, as long as the weather is still the same. */
    suspend fun note(photo: Photo, spot: Spot?) {
        if (spot == null) return
        for (pause in PAUSES_MILLIS + null) {
            val key = key() ?: return
            try {
                val weather = client.now(spot.latitude, spot.longitude, key)
                photos.giveWeather(photo.address, weather)
                mutableProblem.value = null
                return
            } catch (e: AiException) {
                mutableProblem.value = e
                if (e.problem !in PASSING || pause == null) return
            }
            delay(pause)
            // Android can stop the app for hours in between.
            if (clock.epochMillis() - photo.takenAtMillis !in 0..STILL_THE_SAME_MILLIS) return
        }
    }

    companion object {
        private val PASSING = setOf(AiProblem.NoConnection, AiProblem.TooSlow, AiProblem.ServiceDown, AiProblem.TooManyRequests)
        private val PAUSES_MILLIS = listOf(20_000L, 120_000L, 600_000L)
        private const val STILL_THE_SAME_MILLIS = 15 * 60_000L
    }
}
