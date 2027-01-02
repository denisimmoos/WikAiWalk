package app.wikaiwalk.core.settings

import app.wikaiwalk.core.usage.Currencies
import java.text.Normalizer
import java.util.Currency
import java.util.Locale

/**
 * Finds a language or a country in a long list. A name counts when one of its words begins with what was
 * [typed], with or without accents. The [code] only counts as a whole, because "de" is also the beginning of other names.
 */
fun isFound(typed: String, code: String, names: List<String>): Boolean = Searchable(code, names).isFound(typed)

/** One line of the list. Its names are made ready once, and not again with every letter that is typed. */
class Searchable(code: String, names: List<String>) {
    private val code = plain(code)
    private val names = names.map { " " + plain(it) }.distinct()

    fun isFound(typed: String): Boolean {
        val wanted = plain(typed)
        return wanted.isEmpty() || wanted == code || names.any { " $wanted" in it }
    }
}

/** In the language of the phone, in English and as the people who speak it call it. */
fun namesOfLanguage(code: String, phone: Locale = Locale.getDefault()): List<String> =
    Locale.forLanguageTag(code).let { listOf(it.getDisplayLanguage(phone), it.getDisplayLanguage(Locale.ENGLISH), it.getDisplayLanguage(it)) }.distinct()

/** In the language of the phone and in English. With [inMany] also in those of many users, so that "Kolumbien" finds it on an English phone too (Denis). That takes a moment. */
fun namesOfCountry(code: String, inMany: Boolean = false, phone: Locale = Locale.getDefault()): List<String> =
    Locale.Builder().setRegion(code).build().let { country -> searchedIn(phone, inMany).map(country::getDisplayCountry) }.distinct()

/** Its own names, and those of the countries where people pay with it. */
fun namesOfCurrency(code: String, inMany: Boolean = false, phone: Locale = Locale.getDefault()): List<String> =
    (Currency.getInstance(code).let { currency -> searchedIn(phone, inMany).map(currency::getDisplayName) } + Currencies.countriesOf(code).flatMap { namesOfCountry(it, inMany, phone) }).distinct()

private fun searchedIn(phone: Locale, inMany: Boolean) = listOf(phone) + if (inMany) SEARCHED else listOf(Locale.ENGLISH)
private val SEARCHED = "en de fr it es pt nl pl sv tr ru uk ar zh ja ko".split(' ').map(Locale::forLanguageTag)

private fun plain(text: String): String = Normalizer.normalize(text.trim().lowercase(), Normalizer.Form.NFD)
    .replace(ACCENTS, "").replace(BREAKS, " ")

/** Only those of Latin, Greek and Cyrillic letters. In other scripts they change the word. */
private val ACCENTS = Regex("[\\u0300-\\u036f]")
private val BREAKS = Regex("[\\s()\\-–,]+")
