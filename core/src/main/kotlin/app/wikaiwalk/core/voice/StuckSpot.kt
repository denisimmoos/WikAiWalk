package app.wikaiwalk.core.voice

/**
 * The player gives up when it hasn't moved for a while, for example on a phone that is very busy. The sound is still there,
 * so it begins again at the same spot. Not for ever, because the listener would wait without a word.
 */
class StuckSpot {
    private var spot: Pair<Int, Long>? = null
    private var times = 0

    /** Whether the player should go on once more, stuck at this [part] of the story and so many [millis] into it. */
    fun mayGoOn(part: Int, millis: Long): Boolean {
        val now = part to millis
        times = if (now == spot) times + 1 else 1
        spot = now
        return times <= MOST_TIMES
    }

    private companion object {
        const val MOST_TIMES = 2
    }
}
