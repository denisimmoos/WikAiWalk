package app.wikaiwalk.core.sights

import app.wikaiwalk.core.usage.Currencies
import java.time.DateTimeException
import java.time.LocalDate
import java.time.MonthDay
import java.util.Locale

/** Something to do, or better not. */
data class Advice(val text: String, val isGood: Boolean)

/** What matters most in this country, for example in a mosque. It comes before everything else. */
data class FirstAdvice(val title: String, val advice: List<Advice>)

enum class CustomsTopic(val key: String) { Meeting("meet"), Clothes("wear"), Eating("eat"), Traditions("tradition"), Laws("law") }

/** What is good to know, in the order of the page. [key] is the word for the AI, and the others are in the app, see [CountryFacts]. */
enum class CountryFact(val key: String? = null) { Money, Languages, Water("water"), Plug, Shops("shops"), Traffic }

/** A holiday or a festival that is on the same days every year. */
data class CountryEvent(val name: String, val from: MonthDay, val to: MonthDay) {
    /** The next time from [today] on, as first and last day. */
    fun next(today: LocalDate): Pair<LocalDate, LocalDate> = listOf(today.year - 1, today.year, today.year + 1)
        .map { from.atYear(it) to to.atYear(if (to < from) it + 1 else it) }.first { it.second >= today }
}

/** What the AI has written about a country, the same for every profile (Denis). What its sources don't say is missing, and the page shows a "-". */
data class CountryInfo(
    val first: FirstAdvice? = null,
    val advice: List<Advice> = emptyList(),
    val topics: Map<CustomsTopic, String> = emptyMap(),
    /** Festivals that aren't on the list in the app, see [CountryHolidays]. */
    val events: List<CountryEvent> = emptyList(),
    /** Only for a country without one on that list. */
    val national: CountryEvent? = null,
    /** The holidays of that list, from English to the language of the user. */
    val names: Map<String, String> = emptyMap(),
    val facts: Map<CountryFact, String> = emptyMap(),
    /** What the AI knows for [FamilyFacts]. Nobody has checked it. */
    val family: Map<FamilyFact, String> = emptyMap(),
) {
    val isEmpty get() = advice.isEmpty() && topics.isEmpty() && facts.isEmpty()

    /** What nearly every country has, and still isn't there. Clothes have their own sentence, and laws are never written without a source. */
    fun gaps(hasOwnNames: Boolean): List<String> = listOf(CustomsTopic.Meeting, CustomsTopic.Eating, CustomsTopic.Traditions).filter { it !in topics }.map { it.key } +
        listOf(CountryFact.Water, CountryFact.Shops).filter { it !in facts }.mapNotNull { it.key } + if (hasOwnNames && names.isEmpty()) listOf("name") else emptyList()

    fun hasTips(isGood: Boolean) = advice.count { it.isGood == isGood } >= CountryPrompt.LEAST_TIPS

    companion object {
        private const val LONGEST_FACT = 45
        private const val LONGEST_FAMILY_FACT = 90
        private val LINE = Regex("""^[\s*#•-]*([a-z][a-z-]*)[*\s]*:\s*(.*)$""", RegexOption.IGNORE_CASE)
        private val DAYS = Regex("""(\d{2}-\d{2})(?:\s+(?:to\s+)?(\d{2}-\d{2}))?""")

        /** The lines of the AI, see [CountryPrompt]. Also while the last one is still being written. */
        fun read(text: String): CountryInfo {
            val lines = text.lines().mapNotNull { line -> LINE.find(line)?.let { it.groupValues[1].lowercase() to it.groupValues[2].replace("**", "").trim() } }
                .filter { (_, value) -> value.any(Char::isLetterOrDigit) }
            fun all(key: String) = lines.filter { it.first == key }.map { it.second }
            fun advice(good: String, bad: String) = all(good).distinct().take(CountryPrompt.MOST_TIPS).map { Advice(it, true) } + all(bad).distinct().take(CountryPrompt.MOST_TIPS).map { Advice(it, false) }
            val first = advice("first-good", "first-bad")
            return CountryInfo(
                all("first").firstOrNull()?.takeIf { first.isNotEmpty() }?.let { FirstAdvice(it, first) },
                advice("good", "bad"),
                CustomsTopic.entries.mapNotNull { topic -> all(topic.key).firstOrNull()?.let { topic to it } }.toMap(),
                all("event").mapNotNull(::event),
                all("national").firstNotNullOfOrNull(::event),
                all("name").map { it.split("|").map(String::trim) }.filter { it.size == 2 && it[1].any(Char::isLetterOrDigit) }.associate { (english, own) -> english to own },
                CountryFact.entries.mapNotNull { fact -> fact.key?.let(::all)?.firstNotNullOfOrNull { short(it) }?.let { fact to it } }.toMap(),
                FamilyFact.entries.mapNotNull { fact -> all(fact.key).firstNotNullOfOrNull { short(it, LONGEST_FAMILY_FACT) }?.let { fact to it } }.toMap(),
            )
        }

        /** A few words (Denis). Of a sentence only its beginning is taken, and a long one without a comma is left out. */
        private fun short(text: String, longest: Int = LONGEST_FACT): String? = text.trimEnd('.').let { all ->
            if (all.length <= longest) all else all.split(Regex("""[.,;:(–]\s?""")).first().trim().takeIf { it.length in 3..longest }
        }

        private fun event(line: String): CountryEvent? {
            val parts = line.split("|").map { it.trim() }
            val (from, to) = DAYS.matchEntire(parts[0])?.destructured ?: return null
            val name = parts.getOrNull(1)?.ifEmpty { null } ?: return null
            return try {
                CountryEvent(name, MonthDay.parse("--$from"), MonthDay.parse("--${to.ifEmpty { from }}"))
            } catch (_: DateTimeException) {
                null // A day that doesn't exist.
            }
        }
    }
}

/** What the page about a country shows. Near a border there are several [countries] to choose from. */
data class CountryPage(
    val countries: List<String>,
    /** One of the [countries], or null when nobody knows where the user is. */
    val country: String? = countries.firstOrNull(),
    /** When the user was there. Null for right now. */
    val seenAtMillis: Long? = null,
    /** The user has chosen it from the list of all. */
    val isChosen: Boolean = false,
    /** The point that it is about, for the language that people speak there. */
    val at: Pair<Double, Double>? = null,
) {
    /** The one that people speak here. Null when the country has only one, or nobody knows. */
    val language: String? get() = country?.let { code -> at?.let { LanguagePlaces.at(code, it.first, it.second) } }

    /** The same page with what is known now. The country that the user has tapped stays, as long as it is close. */
    fun updated(now: CountryPage): CountryPage = if (isChosen) this else if (country in now.countries) now.copy(country = country) else now
}

/** From [Currencies]. Null when there is no money of its own, or nobody knows it. */
fun moneyOf(country: String, language: Locale = Locale.ENGLISH): String? = Currencies.ofCountry(country)?.getDisplayName(language)

/**
 * Words for Google's currency converter, from the user's [own] currency to that of the [country] (Denis). With the same one at home, it goes
 * to another big one. Null without a known currency.
 */
fun converterWords(country: String, own: String): String? {
    val there = Currencies.ofCountry(country)?.currencyCode ?: return null
    return if (there != own) "1 $own in $there" else "1 $there in ${if (there == "EUR") "USD" else "EUR"}"
}
