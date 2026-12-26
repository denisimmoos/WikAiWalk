package app.wikaiwalk.core.ai

/** Whether the internet can help with a question that the article doesn't answer. */
enum class SearchHelp {
    /** There is no key for a search. The AI only says that it doesn't know. */
    Missing,

    /** The AI may ask for a search. */
    Ready,

    /** It has been done, and the AI must answer now. */
    Done,
}

/**
 * The AI ends its answer with [MARK] and search words when the article doesn't answer the question. This
 * takes both out of the text while it is still growing, so that nobody hears or sees them.
 */
class SearchWish {
    private val end = HiddenEnd(MARK)

    /** What the AI wants to search for. Null when the article was enough. */
    val words: String?
        get() = end.hidden?.let { hidden ->
            hidden.lineSequence().map { it.trim(' ', '"', '*', '.') }.firstOrNull { it.isNotEmpty() }.orEmpty().take(LONGEST_WORDS)
        }

    /** The new part of the answer that is meant for the user. */
    fun add(new: String): String = end.add(new)

    /** What was held back and is no mark after all. */
    fun end(): String = end.end()

    companion object {
        const val MARK = "SEARCH:"
        private const val LONGEST_WORDS = 200
    }
}
