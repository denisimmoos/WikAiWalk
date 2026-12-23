package app.wikaiwalk.core.tour

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.storage.TextStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Remembers a running tour, so that it can go on after Android has ended the app. */
class TourMemory(private val store: TextStore, private val wallClock: WallClock) {
    /** Keys of the spots heard on the tour that was cut off, or null if there is none. */
    fun interrupted(): Set<String>? {
        val saved = try {
            store.read(FILE)?.takeIf { it.isNotEmpty() }?.let { Json.decodeFromString<SavedTour>(it) }
        } catch (_: SerializationException) {
            null
        } ?: return null
        return saved.heard.takeIf { wallClock.epochMillis() - saved.savedAtMillis in 0..LONGEST_BREAK_MILLIS }
    }

    fun save(heard: Set<String>) = store.write(FILE, Json.encodeToString(SavedTour(wallClock.epochMillis(), heard)))

    fun forget() = store.write(FILE, "")

    @Serializable
    private data class SavedTour(val savedAtMillis: Long, val heard: Set<String>)

    private companion object {
        const val FILE = "tour.json"

        /** After a night nobody wants to go on with yesterday's tour. */
        const val LONGEST_BREAK_MILLIS = 6 * 60 * 60_000L
    }
}
