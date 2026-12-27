package app.wikaiwalk.core.voice

/** Turns the plain text of an article into something that sounds right when read aloud. */
object SpeakableText {
    /** The whole article without its headings and without the lists at its end. */
    fun article(extract: String): List<String> =
        clean(extract.lineSequence().takeWhile { headingText(it)?.lowercase() !in CLOSING_SECTIONS }.filterNot(::isHeading))

    /**
     * Splits [paragraphs] into parts for the voice. The first one is short, so that the voice
     * starts soon. A part never ends inside a sentence, unless that sentence is longer than [maxLength].
     */
    fun parts(paragraphs: List<String>, maxLength: Int = 500, firstLength: Int = 200): List<String> {
        val parts = mutableListOf<String>()
        for (paragraph in paragraphs) {
            var part = ""
            for (piece in sentences(paragraph).flatMap { cutToLength(it, maxLength) }) {
                val limit = if (parts.isEmpty()) minOf(firstLength, maxLength) else maxLength
                if (part.isNotEmpty() && part.length + 1 + piece.length > limit) {
                    parts += part
                    part = piece
                } else {
                    part = if (part.isEmpty()) piece else "$part $piece"
                }
            }
            if (part.isNotEmpty()) parts += part
        }
        return parts
    }

    private fun clean(lines: Sequence<String>): List<String> =
        lines.map(::cleanLine).filter { line -> line.any { it.isLetter() } }.toList()

    private fun cleanLine(line: String): String {
        var text = line.replace(FOOTNOTE, "").replace(LEFTOVER_COORDINATES, "")
        // From the inside out, because brackets can hold brackets.
        while (true) {
            val shorter = BRACKETS.replace(text) { if (isForReadingOnly(it.groupValues[1])) "" else "\u0001${it.groupValues[1]}\u0002" }
            if (shorter == text) break
            text = shorter
        }
        return text.replace('\u0001', '(').replace('\u0002', ')')
            .replace(SPACES, " ")
            .replace(SPACE_BEFORE_SIGN, "$1")
            .trim()
    }

    /** Pronunciations, other languages ("Basque: ...") and empty leftovers help the eye, not the ear. */
    private fun isForReadingOnly(inside: String): Boolean =
        inside.none { it.isLetterOrDigit() } || OTHER_LANGUAGE.containsMatchIn(inside) || inside.any { it in PHONETIC_SIGNS }

    private fun isHeading(line: String) = headingText(line) != null

    private fun headingText(line: String): String? = HEADING.matchEntire(line.trim())?.groupValues?.get(1)

    internal fun sentences(paragraph: String): List<String> {
        val sentences = mutableListOf<String>()
        var start = 0
        for (end in SENTENCE_END.findAll(paragraph)) {
            val word = paragraph.substring(start, end.range.first).takeLastWhile { !it.isWhitespace() }.trimStart('(')
            // "St. Sebastian", "J. S. Bach", "am 3. Mai": the full stop belongs to a short word or a number.
            val isAbbreviation = paragraph[end.range.first] == '.' &&
                (word.length <= 3 && word.any { it.isLetter() } && !isWholeWord(word, paragraph.substring(end.range.last + 1)) || '.' in word || word.isNotEmpty() && word.all { it.isDigit() } && word.length <= 2)
            if (isAbbreviation) continue
            sentences += paragraph.substring(start, end.range.last + 1).trim()
            start = end.range.last + 1
        }
        sentences += paragraph.substring(start).trim()
        return sentences.filter { it.isNotEmpty() }
    }

    /** "She likes it. The ..." is a sentence, "ca. Dreißig", "St. Sebastian" and "vol. two" are not. */
    private fun isWholeWord(word: String, rest: String) =
        word.length > 1 && word.all { it.isLowerCase() && it < LAST_LATIN } && word.any { it !in CONSONANTS } && word !in SHORT_FORMS &&
            rest.trimStart().trimStart('"', '“', '„', '«', '(').firstOrNull()?.isUpperCase() == true

    private fun cutToLength(sentence: String, maxLength: Int): List<String> {
        val pieces = mutableListOf<String>()
        var rest = sentence
        while (rest.length > maxLength) {
            val cut = rest.lastIndexOf(' ', maxLength).takeIf { it > 0 } ?: maxLength
            pieces += rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
        }
        return if (rest.isEmpty()) pieces else pieces + rest
    }

    private val HEADING = Regex("=+\\s*(.*?)\\s*=+")
    private val FOOTNOTE = Regex("\\[\\d+]")

    // Seen in German articles: "14 Einwohner !547.5901605513.6569185".
    private val LEFTOVER_COORDINATES = Regex("\\s*!\\d[\\d.]{9,}")
    private val BRACKETS = Regex("\\(([^()]*)\\)")
    private val OTHER_LANGUAGE = Regex("^\\s*[\\p{L} -]{3,30}:\\s")
    private const val PHONETIC_SIGNS = "ˈˌːəɐɑɒæɔɛɜɪʊʌʃʒθðŋɡʁɹɾʔⓘ"
    private val SPACES = Regex("[\\s\u00a0]+")
    private val SPACE_BEFORE_SIGN = Regex(" ([,.;:!?])")
    private val SENTENCE_END = Regex("[.!?…。！？]+[\"”»)]?(?=\\s)|[。！？]")
    private const val CONSONANTS = "bcdfghjklmnpqrstvwxzß"
    private const val LAST_LATIN = '\u0250'

    /** With a vowel, so they look like words. */
    private val SHORT_FORMS = setOf("ca", "no", "nos", "al", "ed", "eds", "vol", "av", "ave", "rev", "gen", "est", "inc", "op", "abb", "art", "aug", "jan", "ev", "ehm", "geb", "etc", "ing", "fig", "sec", "pag", "ver", "núm")
    private val CLOSING_SECTIONS = setOf(
        "see also", "references", "notes", "footnotes", "sources", "citations", "bibliography", "further reading",
        "external links", "gallery",
        "siehe auch", "literatur", "weblinks", "einzelnachweise", "anmerkungen", "quellen", "galerie", "belege",
        "voir aussi", "notes et références", "bibliographie", "liens externes", "références",
        "véase también", "referencias", "bibliografía", "enlaces externos", "notas",
        "voci correlate", "note", "bibliografia", "altri progetti", "collegamenti esterni",
    )
}
