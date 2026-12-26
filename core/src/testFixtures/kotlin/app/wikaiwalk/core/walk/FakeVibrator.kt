package app.wikaiwalk.core.walk

/** Remembers what the hand would have felt. */
class FakeVibrator : Vibrator {
    override var isThere = true
    val felt = mutableListOf<Vibration>()

    override var isSwitchedOff = false

    override fun vibrate(vibration: Vibration) {
        felt += vibration
    }
}
