package app.wikaiwalk.core.voice

/**
 * Cuts a text that is still being written into parts for the voice. The first sentence goes out
 * as soon as it is complete, so that the voice starts early.
 */
class SpeakableStream {
    private var open = ""
    private var isFirst = true

    fun add(text: String): List<String> {
        open += text
        val lines = open.split('\n')
        open = lines.last()
        return lines.dropLast(1).flatMap(::partsOf) + finishedSentences()
    }

    /** What is left. With [isCut] the last sentence is left out if it has no end. */
    fun end(isCut: Boolean): List<String> {
        val rest = open.trim()
        open = ""
        return if (isCut && rest.lastOrNull()?.let { it in ENDINGS } != true) {
            partsOf(SpeakableText.sentences(rest).dropLast(1).joinToString(" "))
        } else {
            partsOf(rest)
        }
    }

    private fun finishedSentences(): List<String> {
        val sentences = SpeakableText.sentences(open)
        val finished = sentences.dropLast(1).joinToString(" ")
        if (finished.isEmpty() || !isFirst && finished.length < ENOUGH) return emptyList()
        // The space at the end stays, because the next piece may be a new word.
        open = open.substring(open.trimEnd().length - sentences.last().length)
        return partsOf(finished)
    }

    private fun partsOf(paragraph: String): List<String> {
        val parts = SpeakableText.parts(SpeakableText.article(paragraph.replace(FORMATTING, "")), firstLength = if (isFirst) 200 else 500)
        if (parts.isNotEmpty()) isFirst = false
        return parts
    }

    private companion object {
        const val ENOUGH = 300
        const val ENDINGS = ".!?…。！？\"”»"

        /** The AI is asked not to use any, but a voice would read them aloud. */
        val FORMATTING = Regex("^\\s*(#+|[-*•])\\s+|\\*\\*|__")
    }
}
