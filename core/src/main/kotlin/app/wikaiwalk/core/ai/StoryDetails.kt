package app.wikaiwalk.core.ai

/**
 * Opening hours, prices and the like are tiring to hear. The voice only sums them up, and the AI writes
 * them in full below [MARK] at the end of a story. They are shown on the screen and never spoken.
 */
class StoryDetails {
    private val end = HiddenEnd(MARK)

    /** One line for each fact, as far as they are written. */
    val lines: List<String>
        get() = end.hidden.orEmpty().lines().map { it.replace(FORMATTING, "").trim() }.filter { line -> line.any { it.isLetterOrDigit() } }

    /** The new part of the story that is spoken. */
    fun add(new: String): String = end.add(new)

    /** What was held back and is no mark after all. */
    fun end(): String = end.end()

    companion object {
        const val MARK = "DETAILS:"
        private val FORMATTING = Regex("^\\s*(#+|[-*•])\\s+|\\*\\*|__")
    }
}
