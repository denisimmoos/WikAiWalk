package app.wikaiwalk.core.settings

import app.wikaiwalk.core.map.FileSource
import app.wikaiwalk.core.map.TileId
import app.wikaiwalk.core.map.isPicture
import app.wikaiwalk.core.wiki.HttpClient
import app.wikaiwalk.core.wiki.wikiUrl
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import kotlin.time.Duration.Companion.seconds

/** What the user can point to another server. */
enum class DataSource(val usualAddress: String, val placeholders: List<String>) {
    Wiki(Settings.DEFAULT_WIKI_ADDRESS, emptyList()),
    Map(Settings.DEFAULT_MAP_ADDRESS, listOf("{z}", "{x}", "{y}")),
}

enum class AddressProblem { NotAnAddress, PlaceholderMissing, NoConnection, Busy, WrongAnswer }

/** Tries an address once before it is saved, so that a typing error can't silence the app. */
class AddressCheck(private val http: HttpClient, private val files: FileSource) {
    /** Null means that the address works. */
    suspend fun check(source: DataSource, address: String, language: String): AddressProblem? {
        if (source.placeholders.any { it !in address }) return AddressProblem.PlaceholderMissing
        val url = when (source) {
            DataSource.Wiki -> wikiUrl(address, language, SOMEWHERE)
            DataSource.Map -> TileId(0, 0, 0).address(address)
        }
        if (!isSecureAddress(url)) return AddressProblem.NotAnAddress
        return withTimeoutOrNull(LONGEST_WAIT) {
            try {
                when (source) {
                    DataSource.Wiki -> http.get(url).let { problem(it.status, isNearbyAnswer(it.body)) }
                    DataSource.Map -> files.get(url, etag = null).let { problem(it.status, isPicture(it.bytes)) }
                }.let { Checked(it) }
            } catch (_: IOException) {
                Checked(AddressProblem.NoConnection)
            }
        }.let { if (it == null) AddressProblem.NoConnection else it.problem }
    }

    private class Checked(val problem: AddressProblem?)

    private fun problem(status: Int, isUsable: Boolean) = when {
        status == 429 || status >= 500 -> AddressProblem.Busy
        status == 200 && isUsable -> null
        else -> AddressProblem.WrongAnswer
    }

    /** Also true for an empty list. A server that can't search nearby leaves the list out. */
    private fun isNearbyAnswer(body: String): Boolean = try {
        val query = (Json.parseToJsonElement(body) as? JsonObject)?.get("query") as? JsonObject
        query?.get("geosearch") is JsonArray
    } catch (_: SerializationException) {
        false
    }

    private companion object {
        val LONGEST_WAIT = 15.seconds

        /** The Eiffel Tower, never the position of the user. */
        val SOMEWHERE = mapOf(
            "action" to "query",
            "format" to "json",
            "formatversion" to "2",
            "list" to "geosearch",
            "gscoord" to "48.8584|2.2945",
            "gsradius" to "1000",
            "gslimit" to "1",
        )
    }
}

/** Android refuses addresses without encryption. */
internal fun isSecureAddress(url: String): Boolean = try {
    URI(url).let { it.scheme.equals("https", ignoreCase = true) && !it.host.isNullOrEmpty() }
} catch (_: URISyntaxException) {
    false
}
