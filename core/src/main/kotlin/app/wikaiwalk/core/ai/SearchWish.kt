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
 * The AI ends its answer with [MARK] and search words when the article doesn't answer the question, and with
 * [OVER] when its goodbye replaces the one of the story. This takes them out of the text while it is still growing, so that nobody hears or sees them.
 */
class SearchWish {
    private val text = StringBuilder()
    private var given = 0

    /** What the AI wants to search for. Null when the article was enough. */
    val words: String?
        get() = text.indexOf(MARK).takeIf { it >= 0 }?.let { at ->
            text.substring(at + MARK.length).lineSequence().map { it.trim(' ', '"', '*', '.') }.firstOrNull { it.isNotEmpty() }.orEmpty().take(LONGEST_WORDS)
        }

    /** The guide has said goodbye, and the rest of the story isn't needed. */
    val isOver: Boolean get() = OVER in text

    /** The new part of the answer that is meant for the user. */
    fun add(new: String): String {
        text.append(new)
        // The mark can come in pieces, so its possible beginning has to wait.
        val beginning = listOf(MARK, OVER).maxOf { mark -> (mark.length - 1 downTo 0).first { text.endsWith(mark.take(it)) } }
        return give(markAt() ?: (text.length - beginning))
    }

    /** What was held back and is no mark after all. */
    fun end(): String = give(markAt() ?: text.length)

    private fun give(end: Int): String {
        if (end <= given) return ""
        return text.substring(given, end).also { given = end }
    }

    private fun markAt() = listOf(MARK, OVER).map { text.indexOf(it) }.filter { it >= 0 }.minOrNull()

    companion object {
        const val MARK = "SEARCH:"
        const val OVER = "THE-END:"
        private const val LONGEST_WORDS = 200
    }
}
