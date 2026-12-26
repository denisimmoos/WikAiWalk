package app.wikaiwalk.core.location

import app.wikaiwalk.core.Clock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive

/** What the app knows about the position right now. */
sealed interface LocationStatus {
    data object SwitchedOff : LocationStatus
    data object Searching : LocationStatus

    /** No position for [NO_POSITION_AFTER_MILLIS]. [last] is the old one, if there was any. */
    data class Lost(val last: Position?) : LocationStatus
    /** [ageSeconds] goes in steps of [AGE_STEP_SECONDS], so that nothing is worked out anew every second. */
    data class Found(val position: Position, val ageSeconds: Long) : LocationStatus
}

const val NO_POSITION_AFTER_MILLIS = 60_000L
const val AGE_STEP_SECONDS = 10L

internal data class LocationState(
    val waitingSinceMillis: Long,
    val switchedOn: Boolean = true,
    val last: Position? = null,
) {
    fun after(event: LocationEvent, nowMillis: Long): LocationState = when (event) {
        // A position proves that the location is on, even if that message got lost.
        is LocationEvent.Fix -> copy(switchedOn = true, last = event.position)
        LocationEvent.SwitchedOff -> copy(switchedOn = false)
        LocationEvent.SwitchedOn -> if (switchedOn) this else copy(switchedOn = true, waitingSinceMillis = nowMillis)
    }

    fun status(nowMillis: Long): LocationStatus {
        if (!switchedOn) return LocationStatus.SwitchedOff
        val age = last?.let { (nowMillis - it.timeMillis).coerceAtLeast(0) }
        return when {
            last != null && age != null && age < NO_POSITION_AFTER_MILLIS -> LocationStatus.Found(last, age / 1000 / AGE_STEP_SECONDS * AGE_STEP_SECONDS)
            nowMillis - waitingSinceMillis < NO_POSITION_AFTER_MILLIS -> LocationStatus.Searching
            else -> LocationStatus.Lost(last)
        }
    }
}

/** Follows [source] and looks at the clock every second, so silence is noticed too. */
fun locationStatus(source: LocationSource, clock: Clock): Flow<LocationStatus> = flow {
    var state = LocationState(waitingSinceMillis = clock.nowMillis())
    merge(source.events(), everySecond()).collect { event ->
        if (event != null) state = state.after(event, clock.nowMillis())
        emit(state.status(clock.nowMillis()))
    }
}.distinctUntilChanged()

private fun everySecond(): Flow<LocationEvent?> = flow {
    while (currentCoroutineContext().isActive) {
        emit(null)
        delay(1000)
    }
}
