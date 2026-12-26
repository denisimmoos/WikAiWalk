package app.wikaiwalk.core.walk

/** How the phone says that a sight is near. */
enum class Vibration { Off, Short, Twice, Long }

/** The motor of the phone. */
interface Vibrator {
    /** Some tablets have none. */
    val isThere: Boolean

    fun vibrate(vibration: Vibration)
}
