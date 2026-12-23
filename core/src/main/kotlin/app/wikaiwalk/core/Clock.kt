package app.wikaiwalk.core

/** Time that only ever goes forward. It has no relation to the time of day. */
fun interface Clock {
    fun nowMillis(): Long
}

/** The time of day, for things that are saved and must still make sense after a restart of the phone. */
fun interface WallClock {
    fun epochMillis(): Long
}
