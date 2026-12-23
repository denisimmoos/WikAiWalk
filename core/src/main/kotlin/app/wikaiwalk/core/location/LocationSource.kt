package app.wikaiwalk.core.location

import kotlinx.coroutines.flow.Flow

/** Where the phone was, and when by the app's [app.wikaiwalk.core.Clock]. */
data class Position(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double,
    val timeMillis: Long,
)

sealed interface LocationEvent {
    data class Fix(val position: Position) : LocationEvent
    data object SwitchedOff : LocationEvent
    data object SwitchedOn : LocationEvent
}

interface LocationSource {
    /** Runs until the collector stops. Needs the permission for the precise location. */
    fun events(): Flow<LocationEvent>
}
