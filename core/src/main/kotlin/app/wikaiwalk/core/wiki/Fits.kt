package app.wikaiwalk.core.wiki

import java.text.Normalizer

private val WORD = Regex("""[\p{L}\p{N}]+""")
private val MARKS = Regex("""\p{M}+""")
private const val SHORTEST = 3

/** So much of a word has to be the same. Its end can differ, as in "Roman" and "Romans". */
private const val STEM = 6

private fun String.plain() = MARKS.replace(Normalizer.normalize(this, Normalizer.Form.NFD), "").lowercase()

/** Whether [text] is about [words]: it has more than half of them, or with [isOneEnough] any. Small words don't count. Without any other, everything fits. */
fun fits(words: String, text: String, isOneEnough: Boolean = false): Boolean {
    val wanted = WORD.findAll(words.plain()).map { it.value }.filter { it.length >= SHORTEST }.distinct().toList()
    val plain = text.plain()
    val found = wanted.count { it.take(STEM) in plain }
    return wanted.isEmpty() || if (isOneEnough) found > 0 else found * 2 > wanted.size
}
