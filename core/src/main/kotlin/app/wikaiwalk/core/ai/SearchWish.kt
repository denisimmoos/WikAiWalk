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

/** Whether other articles of Wikipedia can help before the internet does. */
enum class WikiHelp {
    /** Nobody can look there, or it is over. */
    None,

    /** The AI may ask for other articles. */
    Ready,

    /** Some have been read, and the AI answers from them or asks for one more. */
    More,

    /** They have been read, and the AI answers from them. */
    Done;

    val hasRead get() = this == More || this == Done
}

/**
 * The AI writes [WIKI] or [MARK] and search words when the article doesn't answer the question. They stand first, before the
 * sentence that asks the user to wait, so that the AI doesn't begin with half an answer. At the end they count too. It ends with
 * [OVER] when its goodbye replaces the one of the story, and with [FITS] and the numbers of the articles that the user can hear. This takes them out of the text while it is still growing, so that nobody hears or sees them.
 */
class SearchWish {
    private val text = StringBuilder()
    private var given = 0

    /** What the AI wants to search for. Null when the article was enough. */
    val words: String? get() = after(MARK)

    /** The other article of Wikipedia that the AI wants to read. Null when it wants none. */
    val article: String? get() = after(WIKI)

    /** The numbers of the found articles that have to do with the question or the place. Null when the AI says nothing about them. */
    val fitting: List<Int>? get() = after(FITS)?.let { line -> NUMBER.findAll(line).map { it.value.toInt() }.toList() }

    /** It wants to look somewhere. What follows only asks the user to wait. */
    val isWish: Boolean get() = MARK in text || WIKI in text

    private fun after(mark: String): String? =
        text.indexOf(mark).takeIf { it >= 0 }?.let { at ->
            text.substring(at + mark.length).lineSequence().takeWhile { line -> MARKS.none { it in line } }.map { it.trim(' ', '"', '*', '.') }.firstOrNull { it.isNotEmpty() }.orEmpty().take(LONGEST_WORDS)
        }

    /** Whether there was anything for the user. */
    var hasText = false
        private set

    /** The guide has said goodbye, and the rest of the story isn't needed. */
    val isOver: Boolean get() = OVER in text

    /** The new part of the answer that is meant for the user. */
    fun add(new: String): String {
        text.append(new)
        // The mark can come in pieces, so its possible beginning has to wait.
        val beginning = MARKS.maxOf { mark -> (mark.length - 1 downTo 0).first { text.endsWith(mark.take(it)) } }
        return give(withoutStars(text.length - beginning))
    }

    /** Signs for bold letters may belong to a mark that comes after them. */
    private fun withoutStars(end: Int): Int = (end downTo 1).firstOrNull { text[it - 1] != '*' } ?: 0

    /** What was held back and is no mark after all. */
    fun end(): String = give(text.length)

    private fun give(end: Int): String {
        // Signs for bold letters may stand before a mark.
        if (text.substring(0, end).isBare()) return ""
        val mark = markAt(0)
        val from: Int
        val to: Int
        if (mark == null || !text.substring(0, mark).isBare()) {
            from = 0
            to = mark?.let(::withoutStars) ?: end
        } else {
            // The wish came first. The line after it asks the user to wait, and more isn't wanted.
            from = sentenceAfter(mark) ?: return ""
            // Only its numbers came too early, and all the rest is the answer.
            val isAnswer = text.startsWith(FITS, mark)
            to = listOfNotNull(markAt(from), text.indexOf("\n", from).takeIf { it >= 0 && !isAnswer }, end).min()
        }
        val start = maxOf(from, given)
        if (to <= start) return ""
        given = to
        return text.substring(start, to).also { if (it.isNotBlank()) hasText = true }
    }

    /** Null while the line with the search words is still being written. */
    private fun sentenceAfter(mark: Int): Int? {
        fun nextLetter(from: Int) = (from until text.length).firstOrNull { !text[it].isWhitespace() && text[it] != '*' }
        var at = text.indexOf(":", mark) + 1
        if (!text.startsWith(OVER, mark)) {
            val words = nextLetter(at) ?: return null
            at = text.indexOf("\n", words).takeIf { it >= 0 } ?: return null
        }
        return nextLetter(at)
    }

    private fun String.isBare() = all { it.isWhitespace() || it == '*' }

    private fun markAt(from: Int) = MARKS.map { text.indexOf(it, from) }.filter { it >= 0 }.minOrNull()

    companion object {
        const val MARK = "SEARCH:"
        const val WIKI = "WIKIPEDIA:"
        const val OVER = "THE-END:"
        const val FITS = "FITTING:"
        private val MARKS = listOf(MARK, WIKI, OVER, FITS)
        private val NUMBER = Regex("""\d{1,3}""")
        private const val LONGEST_WORDS = 200
    }
}
