package app.wikaiwalk.core.walk

import kotlinx.coroutines.flow.MutableStateFlow

/** A step counter that only the test moves. */
class FakeSteps(override var isThere: Boolean = true) : StepSource {
    val count = MutableStateFlow(0L)
    override fun counts() = count
}
