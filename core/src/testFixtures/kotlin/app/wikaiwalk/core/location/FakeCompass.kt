package app.wikaiwalk.core.location

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull

/** A phone without a compass, until [degrees] are set. */
class FakeCompass : CompassSource {
    val degrees = MutableStateFlow<Double?>(null)

    /** Whether somebody uses it, which costs battery on a real phone. */
    val isOn get() = degrees.subscriptionCount.value > 0

    override fun directions(position: () -> Position?): Flow<Double> = degrees.filterNotNull()
}
