package app.wikaiwalk.core.tour

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.location.LocationSource
import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.core.location.locationStatus
import app.wikaiwalk.core.wiki.NearbyArticles
import app.wikaiwalk.core.wiki.NearbyState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

data class Surrounding(val location: LocationStatus, val nearby: NearbyState)

/**
 * Position and articles, shared by the screen and the tour. GPS runs as long as one of them
 * needs it, plus 5 seconds so that turning the phone restarts nothing. Answers are read and
 * saved in [background].
 */
class Surroundings(
    source: LocationSource,
    clock: Clock,
    nearbyArticles: NearbyArticles,
    scope: CoroutineScope,
    background: CoroutineContext = EmptyCoroutineContext,
) {
    private val location = locationStatus(source, clock)
        .shareIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), replay = 1)

    private val nearby = nearbyArticles
        .around(location.filterIsInstance<LocationStatus.Found>().map { it.position })
        .flowOn(background)
        .onStart { emit(NearbyState()) }

    val now: Flow<Surrounding> = combine(location, nearby, ::Surrounding)
        .shareIn(scope, SharingStarted.WhileSubscribed(5000, replayExpirationMillis = 0), replay = 1)
}
