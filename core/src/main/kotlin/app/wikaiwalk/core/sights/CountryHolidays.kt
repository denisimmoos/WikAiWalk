package app.wikaiwalk.core.sights

import java.time.LocalDate
import java.time.MonthDay
import java.time.format.DateTimeFormatter

/** A holiday with the next time that it comes. */
data class Holiday(
    val name: String,
    val from: LocalDate,
    val to: LocalDate,
    val isNational: Boolean = false,
    /** It follows the moon, so nobody knows the day for sure yet. */
    val isAbout: Boolean = false,
)

/** National days and public holidays from a list in the app, so their dates are no guess (Denis). What isn't on it may come from the AI. Where it is from is in `docs/COUNTRY_INFO.md`. */
object CountryHolidays {
    private const val NEXT = 3
    private val DAY = DateTimeFormatter.ofPattern("yyyyMMdd")

    private class Listed(val name: String, val isNational: Boolean, val days: String)

    private val all: Map<String, List<Listed>> by lazy {
        CountryHolidays::class.java.getResourceAsStream("/holidays.txt")?.bufferedReader()?.use { it.readLines() }.orEmpty().filter { !it.startsWith("#") }
            .map { it.split("\t") }.filter { it.size == 4 }.groupBy({ it[0] }) { Listed(it[2], it[1] == "N", it[3]) }
    }

    /** In English, the national day first. The AI writes them in the language of the user. */
    fun names(country: String): List<String> = all[country].orEmpty().map { it.name }

    fun hasNationalDay(country: String): Boolean = all[country].orEmpty().any { it.isNational }

    /** The national day, which comes first (Denis), and then the next ones from [today] on. */
    fun next(country: String, info: CountryInfo?, today: LocalDate): List<Holiday> {
        val listed = all[country].orEmpty().mapNotNull { it.next(today) }
        val national = listed.firstOrNull { it.isNational } ?: info?.national?.on(today)?.copy(isNational = true)
        val others = (listed.filter { !it.isNational } + info?.events.orEmpty().map { it.on(today) }).distinctBy { it.from }
            .filter { it.from != national?.from && it.from < today.plusYears(1) }.sortedBy { it.from }.take(NEXT)
        return (listOfNotNull(national) + others).map { it.copy(name = info?.names?.get(it.name) ?: it.name) }
    }

    private fun CountryEvent.on(today: LocalDate) = next(today).let { (from, to) -> Holiday(name, from, to) }

    private fun Listed.next(today: LocalDate): Holiday? {
        if ('-' in days) {
            val day = MonthDay.parse("--" + days.substringBefore('+'))
            val more = days.substringAfter('+', "0").toLong()
            return (today.year - 1..today.year + 1).map { day.atYear(it) }.first { it.plusDays(more) >= today }.let { Holiday(name, it, it.plusDays(more), isNational) }
        }
        val known = days.split(",").map { one ->
            val from = LocalDate.parse("20" + one.take(6), DAY)
            Holiday(name, from, from.plusDays(one.trimEnd('~').substringAfter('+', "0").toLong()), isNational, one.endsWith('~'))
        }
        // The list ends after some years. A national day is never without a date (Denis), and it moves by a few days only.
        return known.firstOrNull { it.to >= today } ?: known.last().takeIf { isNational }?.let { last ->
            CountryEvent(name, MonthDay.from(last.from), MonthDay.from(last.to)).on(today).copy(isNational = true, isAbout = true)
        }
    }
}
