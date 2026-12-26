package app.wikaiwalk.core.settings

import java.text.Normalizer
import java.util.Locale

/**
 * Finds a language or a country in a long list. A name counts when one of its words begins with what was
 * [typed], with or without accents. The [code] only counts as a whole, because "de" is also the beginning of other names.
 */
fun isFound(typed: String, code: String, names: List<String>): Boolean {
    val wanted = plain(typed)
    if (wanted.isEmpty() || wanted == plain(code)) return true
    return names.any { name -> plain(name).let { it.startsWith(wanted) || " $wanted" in it } }
}

/** In the language of the phone, in English and as the people who speak it call it. */
fun namesOfLanguage(code: String, phone: Locale = Locale.getDefault()): List<String> =
    Locale.forLanguageTag(code).let { listOf(it.getDisplayLanguage(phone), it.getDisplayLanguage(Locale.ENGLISH), it.getDisplayLanguage(it)) }.distinct()

/** In the language of the phone and in English. */
fun namesOfCountry(code: String, phone: Locale = Locale.getDefault()): List<String> =
    Locale.Builder().setRegion(code).build().let { listOf(it.getDisplayCountry(phone), it.getDisplayCountry(Locale.ENGLISH)) }.distinct()

private fun plain(text: String): String = Normalizer.normalize(text.trim().lowercase(), Normalizer.Form.NFD)
    .replace(ACCENTS, "").replace(BREAKS, " ")

/** Only those of Latin, Greek and Cyrillic letters. In other scripts they change the word. */
private val ACCENTS = Regex("[\\u0300-\\u036f]")
private val BREAKS = Regex("[\\s()\\-–,]+")
