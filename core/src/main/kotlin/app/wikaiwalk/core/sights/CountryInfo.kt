package app.wikaiwalk.core.sights

import java.io.IOException
import java.time.LocalDate
import java.time.MonthDay
import java.time.format.DateTimeParseException
import java.util.Currency
import java.util.IllformedLocaleException
import java.util.Locale

/** Something to do, or better not. */
data class Advice(val text: String, val isGood: Boolean)

/** What matters most in this country, for example in a mosque. It comes before everything else. */
data class FirstAdvice(val title: String, val advice: List<Advice>)

enum class CustomsTopic(val key: String) { Meeting("meet"), Clothes("wear"), Eating("eat"), Traditions("tradition"), Laws("law") }

/** A holiday or a festival. Without a [year], it is on the same days every year. */
data class CountryEvent(val name: String, val note: String, val from: MonthDay, val to: MonthDay, val year: Int? = null) {
    /** The next time from [today] on, as first and last day. Null when it is over. */
    fun next(today: LocalDate): Pair<LocalDate, LocalDate>? = (if (year != null) listOf(year) else listOf(today.year, today.year + 1))
        .map { from.atYear(it) to to.atYear(it) }.firstOrNull { it.second >= today }
}

/** A part of the country with a language of its own. What it has replaces that of the whole country. */
data class LanguageRegion(val language: String, /** In place of the first one. */ val greeting: Advice?, val topics: Map<CustomsTopic, String>)

/** The same for every profile (Denis). The file is in simple English, and [CountryTexts] has other languages. */
data class CountryInfo(
    val country: String,
    val first: FirstAdvice?,
    val advice: List<Advice>,
    val topics: Map<CustomsTopic, String>,
    val events: List<CountryEvent>,
    /** Title and text, for example "Money" and "Euro". */
    val facts: List<Pair<String, String>>,
    /** Empty when people greet each other in the same way everywhere. */
    val regions: List<LanguageRegion> = emptyList(),
) {
    /** As it is where people speak this [language], or in the first region when it is unknown. */
    fun where(language: String?): CountryInfo {
        val region = regions.firstOrNull { it.language == language } ?: regions.firstOrNull() ?: return this
        return copy(advice = if (region.greeting == null) advice else listOf(region.greeting) + advice.drop(1), topics = topics + region.topics)
    }

    /** The same with other texts. [write] gets each English one. */
    fun written(write: (String) -> String): CountryInfo {
        fun List<Advice>.written() = map { it.copy(text = write(it.text)) }
        return copy(
            first = first?.run { FirstAdvice(write(title), advice.written()) },
            advice = advice.written(),
            topics = topics.mapValues { write(it.value) },
            events = events.map { it.copy(name = write(it.name), note = write(it.note)) },
            facts = facts.map { write(it.first) to write(it.second) },
        )
    }

    /** The next event that begins soon, or is on now. */
    fun soon(today: LocalDate): Soon? = events.mapNotNull { event -> event.next(today)?.let { Soon(event, it.first, it.second) } }
        .filter { it.from <= today.plusDays(SOON_DAYS) }.minByOrNull { it.from }

    private companion object {
        const val SOON_DAYS = 60L
    }
}

data class Soon(val event: CountryEvent, val from: LocalDate, val to: LocalDate)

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

/** From a file in the app, so it works without internet and costs nothing. How it was checked is in `docs/COUNTRY_INFO.md`. */
object CountryInfoList {
    private const val FILE = "/country-info.txt"

    private val all: Map<String, CountryInfo> by lazy {
        val text = try {
            CountryInfoList::class.java.getResourceAsStream(FILE)?.bufferedReader()?.use { it.readText() }.orEmpty()
        } catch (_: IOException) {
            "" // Then the app says that it has no information about the country.
        }
        read(text).associateBy { it.country }
    }

    val countries: Set<String> get() = all.keys

    fun of(country: String): CountryInfo? = all[country]

    internal fun read(text: String): List<CountryInfo> =
        text.lineSequence().filterNot { it.startsWith("#") }.joinToString("\n").split(Regex("^@", RegexOption.MULTILINE)).drop(1).map(::country)

    private fun country(text: String): CountryInfo {
        val (whole, regions) = text.split(Regex("^~", RegexOption.MULTILINE)).map { part -> part.lines().filter { it.isNotBlank() } }.let { it.first() to it.drop(1) }
        val (start, end) = whole.indexOfFirst { it.startsWith("= ") } to whole.indexOf("=")
        return CountryInfo(
            whole[0].trim(),
            if (start < 0) null else FirstAdvice(whole[start].drop(2), advice(whole.subList(start, end))),
            advice(whole.drop(end + 1)),
            topics(whole),
            values(whole, "event").map(::event),
            values(whole, "fact").map { it[0] to it[1] },
            regions.map { LanguageRegion(it[0].trim(), advice(it).firstOrNull(), topics(it)) },
        )
    }

    private fun values(lines: List<String>, key: String) = lines.filter { it.startsWith("$key: ") }.map { it.substringAfter(": ").split("|").map(String::trim) }

    private fun topics(lines: List<String>) = CustomsTopic.entries.mapNotNull { topic -> values(lines, topic.key).firstOrNull()?.let { topic to it[0] } }.toMap()

    private fun advice(lines: List<String>) = lines.filter { it.startsWith("+ ") || it.startsWith("- ") }.map { Advice(it.drop(2), it[0] == '+') }

    private fun event(parts: List<String>): CountryEvent {
        val days = parts[0].split(" ")
        val note = parts.getOrElse(2) { "" }
        return try {
            val (from, to) = LocalDate.parse(days[0]) to LocalDate.parse(days.last())
            CountryEvent(parts[1], note, MonthDay.from(from), MonthDay.from(to), from.year)
        } catch (_: DateTimeParseException) {
            CountryEvent(parts[1], note, MonthDay.parse("--${days[0]}"), MonthDay.parse("--${days.last()}"))
        }
    }
}

/** For the countries without an entry in the file. Null when there is no money of its own, or nobody knows it. */
fun moneyOf(country: String, language: Locale = Locale.ENGLISH): String? = try {
    Currency.getInstance(Locale.Builder().setRegion(country).build())?.getDisplayName(language)
} catch (_: IllformedLocaleException) {
    null
} catch (_: IllegalArgumentException) {
    null
}
