package app.wikaiwalk.core

/** Time that only ever goes forward. It has no relation to the time of day. */
fun interface Clock {
    fun nowMillis(): Long
}
