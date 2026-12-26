package app.wikaiwalk.core.ai

/**
 * Takes a [mark] and all that follows it out of a text that is still growing, so that nobody hears it
 * and the app can use it.
 */
class HiddenEnd(private val mark: String) {
    private val text = StringBuilder()
    private var given = 0

    /** What follows the mark, as far as it is there. Null without a mark. */
    val hidden: String? get() = markAt()?.let { text.substring(it + mark.length) }

    /** The new part of the text that is meant for the user. */
    fun add(new: String): String {
        text.append(new)
        // The mark can come in pieces, so its possible beginning has to wait.
        val beginning = (mark.length - 1 downTo 0).first { text.endsWith(mark.take(it)) }
        return give(markAt() ?: (text.length - beginning))
    }

    /** What was held back and is no mark after all. */
    fun end(): String = give(markAt() ?: text.length)

    private fun give(end: Int): String {
        if (end <= given) return ""
        return text.substring(given, end).also { given = end }
    }

    private fun markAt() = text.indexOf(mark).takeIf { it >= 0 }
}
