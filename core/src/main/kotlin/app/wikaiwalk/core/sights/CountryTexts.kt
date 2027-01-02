package app.wikaiwalk.core.sights

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** The fixed words of the page about a country, in languages that were written in advance. The translator on the phone writes the others. */
object CountryTexts {
    private val known = ConcurrentHashMap<String, Map<String, String>>()

    /** By the English text. Empty for a language without a file. */
    fun of(language: String): Map<String, String> = known.getOrPut(language.substringBefore('-')) {
        try {
            CountryTexts::class.java.getResourceAsStream("/country-info-${language.substringBefore('-')}.txt")?.bufferedReader()?.use { it.readLines() }.orEmpty()
        } catch (_: IOException) {
            emptyList() // Then the translator on the phone writes it.
        }.mapNotNull { line -> line.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
    }
}
