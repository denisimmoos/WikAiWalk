package app.wikaiwalk.core.voice

import kotlin.math.abs
import kotlin.math.roundToInt

/** Where the spoken sentence is now. All lengths are in pixels of the screen. */
class SpokenPlace(
    /** Where the sentence begins in the whole text. Another number is another sentence. */
    val sentence: Int,
    /** Measured from the beginning of everything that scrolls. */
    val top: Float,
    val bottom: Float,
    /** How much of it is spoken, from 0 to 1. */
    val progress: Float,
    /** How far the text is scrolled, and how far it can be. */
    val scroll: Int,
    val end: Int,
    /** What the user sees of it at once. */
    val height: Int,
) {
    val isSeen get() = bottom > scroll && top < scroll + height
}

/**
 * Moves the text along with the voice. The user can scroll away from it, and the text never pulls them back while
 * the spoken sentence is off the screen. Once the voice is on the screen again, it goes on with the next sentence.
 */
class ReadAlong(
    /** Each sentence moves to the same height. Otherwise the text stays until the voice comes near the edge, so that it moves less often. */
    private val movesEachSentence: Boolean = true,
) {
    private var hasMoved = false
    private var movedAt = 0L

    /** The sentence at which the user has let go. It stays where it is. */
    private var held: Int? = null

    fun onUserScroll(nowMillis: Long) {
        hasMoved = true
        movedAt = nowMillis
        held = null
    }

    /** The user wants to follow again. */
    fun goBack() {
        hasMoved = false
        held = null
    }

    /** Whether the user has to ask for the way back to the voice. */
    fun isAway(place: SpokenPlace) = hasMoved && !place.isSeen

    /** How far the text has to be scrolled now, or null when it stays. */
    fun target(place: SpokenPlace, nowMillis: Long): Int? {
        if (place.height <= 0) return null
        if (hasMoved) {
            // Between two strokes of the finger, nothing moves.
            if (!place.isSeen || nowMillis - movedAt < SETTLE_MILLIS) return null
            hasMoved = false
            held = place.sentence
        }
        if (held == place.sentence) return null
        held = null
        val length = place.bottom - place.top
        // A sentence that fills the panel moves up while it is spoken, so that its end can be read too.
        val inside = (length - place.height * LONG_PART).coerceAtLeast(0f) * place.progress
        if (!movesEachSentence) {
            val isLong = length > place.height * LONG_PART
            val from = if (isLong) place.top + length * place.progress else place.top
            val to = if (isLong) from else place.bottom
            if (from >= place.scroll + place.height * FIRST_CALM && to <= place.scroll + place.height * LAST_CALM) return null
        }
        val target = (place.top + inside - place.height * SPOKEN_AT).roundToInt().coerceIn(0, place.end.coerceAtLeast(0))
        return target.takeIf { abs(it - place.scroll) > CLOSE_ENOUGH }
    }

    companion object {
        const val SETTLE_MILLIS = 1_500L

        /** Above it stays what was just said, and below it what comes next. */
        private const val SPOKEN_AT = 0.22f
        private const val LONG_PART = 0.5f

        /** Between these two heights, the voice can go on without moving the text. */
        private const val FIRST_CALM = 0.05f
        private const val LAST_CALM = 0.8f

        /** Smaller steps would only make the text tremble. */
        private const val CLOSE_ENOUGH = 8
    }
}
