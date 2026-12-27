package app.wikaiwalk.core

/** How long nobody is asked again after a failure. It grows, but ends at once when a lost connection is back. */
internal class RetryPause(private val clock: Clock, private val isConnected: () -> Boolean) {
    private var failures = 0
    private var notBeforeMillis = Long.MIN_VALUE
    private var wasOffline = false

    val isOver: Boolean
        get() {
            if (wasOffline && isConnected()) reset()
            return clock.nowMillis() >= notBeforeMillis
        }

    /** The server may have [askedMillis] for more time. */
    fun begin(askedMillis: Long = 0) {
        val pause = (FIRST_MILLIS shl failures.coerceAtMost(5)).coerceAtMost(LONGEST_MILLIS)
        failures++
        notBeforeMillis = clock.nowMillis() + maxOf(askedMillis, pause)
        wasOffline = !isConnected()
    }

    /** After a success, or when somebody else is asked. */
    fun reset() {
        failures = 0
        notBeforeMillis = Long.MIN_VALUE
        wasOffline = false
    }

    private companion object {
        const val FIRST_MILLIS = 10_000L
        const val LONGEST_MILLIS = 5 * 60_000L
    }
}
