package app.wikaiwalk.core.location

import kotlinx.coroutines.flow.Flow

/** Where the phone was, and when by the app's [app.wikaiwalk.core.Clock]. */
data class Position(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double,
    val timeMillis: Long,
    /** Of the movement, if the phone knows it. */
    val course: Course? = null,
)

/** Which way the phone moves, in degrees clockwise from north, and how fast. [direction] is null when it isn't sure. */
data class Course(val direction: Double?, val metersPerSecond: Double)

sealed interface LocationEvent {
    data class Fix(val position: Position) : LocationEvent
    data object SwitchedOff : LocationEvent
    data object SwitchedOn : LocationEvent
}

interface LocationSource {
    /** Runs until the collector stops. Needs the permission for the precise location. */
    fun events(): Flow<LocationEvent>
}
