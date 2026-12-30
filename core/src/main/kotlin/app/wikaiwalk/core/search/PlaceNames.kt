package app.wikaiwalk.core.search

import app.wikaiwalk.core.storage.tolerantJson
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import java.io.IOException

/** What a search needs to find the right place: many towns have a castle. */
data class PlaceName(val town: String?, val website: String?)

/**
 * In all languages: the [usual] name in each, and all [others], which can be older, newer or shorter ones. [languages] says
 * for each of them in which languages it is used.
 */
data class KnownNames(val usual: Set<String>, val others: Set<String>, val languages: Map<String, Set<String>> = emptyMap())

/** Asks Wikidata, which is free. */
class PlaceNames(private val http: HttpClient) {
    /** Null when Wikidata can't be asked. Only two properties are loaded, because a whole entry can be very long. */
    suspend fun of(wikidataId: String, language: String): PlaceName? {
        val website = best(claims(wikidataId, WEBSITE) ?: return null) as? JsonPrimitive
        val townId = ((best(claims(wikidataId, TOWN) ?: return null) as? JsonObject)?.get("id") as? JsonPrimitive)?.content
        val names = townId?.let { ask<Labels>("action=wbgetentities&props=labels&ids=$it&languages=$language%7Cen") }
            ?.entities?.get(townId)?.labels
        return PlaceName((names?.get(language) ?: names?.get("en"))?.value, website?.content)
    }

    /** Null when Wikidata can't be asked. */
    suspend fun namesOf(wikidataId: String): KnownNames? {
        val entity = (ask<Names>("action=wbgetentities&props=labels%7Caliases&ids=$wikidataId") ?: return null).entities[wikidataId]
        // Some versions of MediaWiki write an empty object as an empty list.
        fun JsonElement?.byLanguage() = (this as? JsonObject).orEmpty()
        fun JsonElement.name() = ((this as? JsonObject)?.get("value") as? JsonPrimitive)?.content
        val usual = entity?.labels.byLanguage().mapNotNull { (language, label) -> label.name()?.let { it to language } }
        val others = entity?.aliases.byLanguage().flatMap { (language, all) -> (all as? JsonArray).orEmpty().mapNotNull { alias -> alias.name()?.let { it to language } } }
        return KnownNames(
            usual.map { it.first }.toSet(), others.map { it.first }.toSet(),
            (usual + others).groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() },
        )
    }

    /** Null when there is no answer. */
    private suspend fun claims(wikidataId: String, property: String): List<Claim>? {
        val claims = ask<Claims>("action=wbgetclaims&entity=$wikidataId&property=$property")?.claims ?: return null
        // Some versions of MediaWiki write an empty object as an empty list.
        return (claims as? JsonObject)?.get(property)?.let {
            try {
                tolerantJson.decodeFromJsonElement<List<Claim>>(it)
            } catch (_: IllegalArgumentException) {
                return null
            }
        }.orEmpty()
    }

    /** Something that is over is marked as deprecated, or something newer is preferred. */
    private fun best(claims: List<Claim>) = claims.filter { it.rank != "deprecated" }
        .sortedByDescending { it.rank == "preferred" }.firstNotNullOfOrNull { it.mainsnak.datavalue?.value }

    private suspend inline fun <reified T> ask(question: String): T? = try {
        http.get("$ADDRESS?format=json&formatversion=2&$question").takeIf { it.status == 200 }?.let { tolerantJson.decodeFromString<T>(it.body) }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    @Serializable
    private data class Claims(val claims: JsonElement? = null)

    @Serializable
    private data class Claim(val mainsnak: Snak, val rank: String = "normal")

    @Serializable
    private data class Snak(val datavalue: Value? = null)

    @Serializable
    private data class Value(val value: JsonElement? = null)

    @Serializable
    private data class Labels(val entities: Map<String, WithLabels> = emptyMap())

    @Serializable
    private data class Names(val entities: Map<String, WithNames> = emptyMap())

    @Serializable
    private data class WithNames(val labels: JsonElement? = null, val aliases: JsonElement? = null)

    @Serializable
    private data class WithLabels(val labels: Map<String, Label> = emptyMap())

    @Serializable
    private data class Label(val value: String)

    private companion object {
        const val ADDRESS = "https://www.wikidata.org/w/api.php"
        const val WEBSITE = "P856"
        const val TOWN = "P131"
    }
}
