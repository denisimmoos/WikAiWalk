package app.wikaiwalk.core.tour

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.voice.StoryState
import java.time.Instant
import java.util.Locale

/** Where the log goes. Writing must never throw. */
interface LogFile {
    fun append(line: String)
}

/**
 * Writes down positions and decisions, to find out later why a tour behaved as it did.
 * The lines have the format of the test walks, so a real problem can become a test.
 */
class WalkLog(private val file: LogFile, private val clock: Clock, private val wallClock: WallClock) {
    private var startMillis = 0L
    private var lastPosition: Position? = null
    private var wasSwitchedOff = false

    fun record(event: TourEvent, before: TourState, after: TourState) {
        if (after.isRunning && !before.isRunning) begin()
        if (event is TourEvent.Around) location(event.location)
        if (event is TourEvent.Story && event.state is StoryState.Failed) {
            comment("failed ${event.state.problem}: ${event.state.article.title}")
        }
        if (before.phase != after.phase || before.isPaused != after.isPaused || before.current != after.current) {
            comment(describe(after))
        }
        if (event is TourEvent.Around && event.articles.size != before.articles.size) {
            comment("${event.articles.size} articles nearby")
        }
    }

    private fun begin() {
        startMillis = clock.nowMillis()
        lastPosition = null
        wasSwitchedOff = false
        comment("tour started ${Instant.ofEpochMilli(wallClock.epochMillis())}")
    }

    private fun location(status: LocationStatus) {
        val isSwitchedOff = status == LocationStatus.SwitchedOff
        if (isSwitchedOff != wasSwitchedOff) {
            file.append("${second(clock.nowMillis())},${if (isSwitchedOff) "off" else "on"}")
            wasSwitchedOff = isSwitchedOff
        }
        val position = (status as? LocationStatus.Found)?.position ?: return
        if (position == lastPosition) return
        lastPosition = position
        file.append(
            String.format(
                Locale.ROOT,
                "%d,%.6f,%.6f,%.0f",
                second(position.timeMillis),
                position.latitude,
                position.longitude,
                position.accuracyMeters,
            ),
        )
    }

    private fun describe(state: TourState): String {
        val here = state.trusted.position
        val spot = state.current?.let { article ->
            val distance = here?.let { ", ${article.distanceFrom(it.latitude, it.longitude).toInt()} m away" }.orEmpty()
            ": ${article.title}$distance"
        }.orEmpty()
        return "${state.phase}${if (state.isPaused) " (paused)" else ""}$spot"
    }

    private fun comment(text: String) = file.append("# ${second(clock.nowMillis())} $text")

    private fun second(millis: Long) = ((millis - startMillis) / 1000).coerceAtLeast(0)
}
