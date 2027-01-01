package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.map.differences
import java.text.Normalizer

private val WORD = Regex("""[\p{L}\p{N}]+""")
private val MARKS = Regex("""\p{M}+""")
private const val SHORTEST = 3

/** So much of a word has to be the same. Its end can differ, as in "Roman" and "Romans". */
private const val STEM = 6

private fun String.plain() = MARKS.replace(Normalizer.normalize(this, Normalizer.Form.NFD), "").lowercase()

/** A shorter word must stand at the beginning of another one, or "Rom" would be in "promenade". */
private const val SHORTEST_INSIDE = 5

/** In a shorter word, one other letter can make another name. */
private const val SHORTEST_MISSPELLED = 6
private const val LETTERS_FOR_A_MISTAKE = 4

/** They are in the names of thousands of places, so they don't say which one is meant. */
private val COMMON = """
    the and for from with near who what when where which how did does was were are about old new saint house church castle tower bridge town city hall street square museum building history garden park
    der die das den dem des und für von vom zum zur mit bei aus wer was wann welche alte alter altes neue neues neuer sankt haus kirche schloss burg turm brücke stadt rathaus strasse straße gasse platz museum gebäude geschichte garten
    les des une dans sur sous avec pour par aux qui quoi quand vieux vieille nouveau nouvelle maison église château tour pont ville hôtel rue place musée bâtiment histoire jardin parc
    del della dello dei delle degli per con chi cosa quando vecchio vecchia nuovo nuova san santa casa chiesa castello torre ponte città palazzo via piazza museo edificio storia giardino parco
    los las una por para quién qué cuándo viejo vieja nuevo nueva iglesia castillo puente ciudad palacio calle plaza historia jardín parque
    dels amb per què qui quan vell vella nou nova església castell torre pont ciutat palau carrer plaça museu edifici història jardí parc
    dos das uma com quem velho velha novo igreja castelo cidade palácio rua praça história jardim
    het een van voor met bij wie wat oude nieuwe huis kerk kasteel toren brug straat plein gebouw geschiedenis tuin
""".let { WORD.findAll(it.plain()).map { word -> word.value }.toSet() }

/** In most articles there is one of them. */
private val YEAR = setOf("jahr", "year", "any", "année", "annee", "año", "ano", "anno", "jaar")

private val ONLY_YEAR = Regex("""(\d{1,4}(er|s)?|(\p{L}{2,7} )?\d{3,4}|\d{3,4}er Jahre)""")

/** Whether an article with this [title] is about a year or some years, and not about anything one can see. */
fun isYear(title: String): Boolean = ONLY_YEAR.matches(title.trim()) &&
    (title.trim().first().isDigit() || title.plain().substringBefore(' ') in YEAR)

/** Whether [words] name nothing but a year. Thousands of articles have it, and hardly one is about the place. */
fun areOnlyYears(words: String): Boolean = WORD.findAll(words.plain()).map { it.value }.toList().let { all ->
    all.any { it.first().isDigit() } && all.all { it.first().isDigit() || it in YEAR || it in COMMON || it.length < SHORTEST }
}

/** The ones of [words] that say what is meant. Only when there are no others, the common ones count too. */
private fun telling(words: String): List<String> {
    val all = WORD.findAll(words.plain()).map { it.value }.filter { it.length >= SHORTEST }.distinct().toList()
    return all.filter { it !in COMMON && it !in YEAR && !it.all(Char::isDigit) }.ifEmpty { all }
}

private fun String.has(word: String) =
    if (word.length >= SHORTEST_INSIDE) word.take(STEM) in this else WORD.findAll(this).any { it.value.startsWith(word) }

/**
 * Whether [text] is about [words]: it has more than half of them, or with [isOneEnough] any. Small words and those that thousands of
 * places have in their names don't count. Without any word, everything fits.
 */
fun fits(words: String, text: String, isOneEnough: Boolean = false): Boolean {
    val wanted = telling(words)
    val plain = text.plain()
    val found = wanted.count(plain::has)
    return wanted.isEmpty() || if (isOneEnough) found > 0 else found * 2 > wanted.size
}

/** Whether [words] are nothing but the name [title], or a part of it. */
fun isNameOf(words: String, title: String): Boolean = title.plain().let { plain -> telling(words).all(plain::has) }

/** Whether [title] has all of [words], but written in another way, as in "Raffaele Monneo". */
fun isMisspelled(words: String, title: String): Boolean {
    val names = WORD.findAll(title.plain()).map { it.value }.toList()
    return telling(words).all { word -> word.length >= SHORTEST_MISSPELLED && names.any { differences(word, it) <= word.length / LETTERS_FOR_A_MISTAKE } }
}
