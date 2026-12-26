package app.wikaiwalk.core.wiki

/** In these languages the last word says what it is: a "city square" is a square. In others it is the first. */
internal val LAST_WORD_DECIDES = setOf("en", "de")

/**
 * The words of a short description that say what it is, the most important one first. "Church in the city of
 * Florence" is about a church, so only the words before "in" or a comma count.
 */
internal fun subjectWords(language: String, description: String): List<String> {
    val words = WORD.findAll(description.lowercase().split(SUBJECT_END, limit = 2).first()).map { it.value }.toList()
    return if (language in LAST_WORD_DECIDES) words.reversed() else words
}

/** A known word with a star also counts at the end of a longer one, as "*gemeinde" in "Marktgemeinde". */
internal fun Set<String>.knows(word: String) = any { if (it.startsWith("*")) word.endsWith(it.drop(1)) else word == it }

private val SUBJECT_END =
    Regex("[,;(]| (?:in|of|with|mit|at|on|near|im|am|an|auf|bei|von|der|des|de|du|del|della|di|en|dans|à|nel|nella) | dell['’]")
private val WORD = Regex("[\\p{L}-]+")
