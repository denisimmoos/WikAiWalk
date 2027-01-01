package app.wikaiwalk.core.sights

import app.wikaiwalk.core.places.symbolOf
import app.wikaiwalk.core.wiki.Article
import kotlinx.serialization.Serializable

/** What OpenStreetMap knows about a place. */
@Serializable
data class Sight(
    /** The same number is never used for two places. */
    val id: Long,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    /** In English, for example `church`. */
    val kind: String? = null,
    /** In the format of OpenStreetMap, see [readableHours]. */
    val openingHours: String? = null,
    val website: String? = null,
    val wikidataId: String? = null,
    /** For example `de:Kölner Dom`. */
    val wikipedia: String? = null,
    /** Whole sentences in English. */
    val facts: List<String> = emptyList(),
    val url: String,
    /** When the app asked for it. OpenStreetMap doesn't say when somebody last checked a place. */
    val seenAtMillis: Long,
    /** For another question to Geoapify. */
    val placeId: String? = null,
    /** Street and number. */
    val address: String? = null,
    val town: String? = null,
) {
    /** Address and town, as far as they are known. */
    val where: String get() = listOfNotNull(address, town).joinToString(", ")

    /** For a place that has no article. The facts are its text. */
    fun toArticle() = Article(
        id = -id,
        language = "en",
        title = name,
        latitude = latitude,
        longitude = longitude,
        url = url,
        revision = facts.hashCode().toLong(),
        wikidataId = wikidataId,
        facts = facts,
        symbol = symbolOf("en", kind, name),
    )
}

/**
 * Turns `Mo-Fr 09:00-17:00; PH off` into lines that can be read without knowing the format. What is
 * rare stays as it is, because a wrong time would be worse than a strange one.
 */
fun readableHours(hours: String): List<String> {
    if (hours.trim() == "24/7") return listOf("Always open")
    return hours.split(';').map { it.trim() }.filter { it.isNotEmpty() }.map { rule ->
        // Text in quotes was written by people for people.
        rule.split('"').mapIndexed { index, part ->
            if (index % 2 == 1) part else WORDS.replace(part) { READABLE.getValue(it.value) }.replace(COMMA, ", ")
        }.joinToString("")
    }
}

private val READABLE = mapOf(
    "Mo" to "Mon", "Tu" to "Tue", "We" to "Wed", "Th" to "Thu", "Fr" to "Fri", "Sa" to "Sat", "Su" to "Sun",
    "PH" to "Public holidays", "SH" to "School holidays", "off" to "closed",
)
private val COMMA = Regex(",(?=\\S)")
private val WORDS = Regex(READABLE.keys.joinToString("|", "\\b(", ")\\b"))
