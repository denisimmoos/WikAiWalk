package app.wikaiwalk.core.sights

import java.util.Locale

/**
 * What is the same for everybody and never needs an AI: languages, sockets and the side of the road (Denis). From a file in the app, so it is
 * there without internet. Where it comes from is in `docs/COUNTRY_INFO.md`.
 */
data class CountryFacts(
    /** As codes, the most important one first. */
    val languages: List<String>,
    /** The letters of the sockets, for example C and J. */
    val plugs: List<String>,
    /** For example `230` or `127/220`. */
    val volts: String?,
    val drivesLeft: Boolean?,
) {
    /** In the [language] of the user, for example "Deutsch, Französisch". Null when nobody knows them. */
    fun languagesIn(language: String): String? {
        val locale = Locale.forLanguageTag(language)
        // A phone that doesn't know a language gives its code back.
        return languages.mapNotNull { code -> Locale.forLanguageTag(code).getDisplayLanguage(locale).takeIf { it != code } }
            .joinToString(", ").ifEmpty { null }?.replaceFirstChar { it.titlecase(locale) }
    }

    companion object {
        private val all: Map<String, CountryFacts> by lazy {
            CountryFacts::class.java.getResourceAsStream("/country-facts.txt")?.bufferedReader()?.use { it.readLines() }.orEmpty().filter { !it.startsWith("#") }
                .map { it.split(" ") }.filter { it.size == 5 }.associate { (country, languages, plugs, volts, side) -> country to CountryFacts(known(languages), known(plugs), volts.takeIf { it != "-" }, if (side == "-") null else side == "L") }
        }
        val countries: Set<String> get() = all.keys

        fun of(country: String): CountryFacts? = all[country]

        private fun known(list: String) = if (list == "-") emptyList() else list.split(",")
    }
}
