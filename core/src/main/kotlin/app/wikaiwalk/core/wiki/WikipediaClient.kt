package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.settings.Settings
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

enum class WikiProblem { NoConnection, TooManyRequests, BadAnswer }

class WikiException(val problem: WikiProblem, val waitMillis: Long = 0, cause: Throwable? = null) :
    Exception(problem.name, cause)

/** [complete] is false when Wikipedia stopped answering halfway. Some details are missing then. */
data class NearbyAnswer(val articles: List<Article>, val complete: Boolean)

/** What the card of a place shows. [author] and [licence] belong to the image. */
data class PlaceCard(
    val introduction: String?,
    val imageUrl: String? = null,
    val author: String? = null,
    val licence: String? = null,
)

/** Asks Wikipedia, one request at a time, and waits as long as Wikipedia asks for. */
class WikipediaClient(private val http: HttpClient) {
    private val oneAtATime = Mutex()

    @Throws(WikiException::class)
    suspend fun nearby(settings: Settings, language: String, latitude: Double, longitude: Double): NearbyAnswer {
        val parameters = mapOf(
            "action" to "query",
            "format" to "json",
            "formatversion" to "2",
            "generator" to "geosearch",
            // Four decimals are about 10 m. Wikipedia needs no more than that.
            "ggscoord" to String.format(Locale.ROOT, "%.4f|%.4f", latitude, longitude),
            "ggsradius" to SEARCH_RADIUS_METERS.toString(),
            "ggslimit" to "50",
            "prop" to "coordinates|description|pageimages|pageprops|info",
            "colimit" to "50",
            "coprop" to "type",
            "piprop" to "thumbnail",
            "pilimit" to "50",
            "pithumbsize" to "640",
            "ppprop" to "wikibase_item",
            "inprop" to "url",
        )
        // Wikipedia can hand out details in portions. Every further answer repeats the pages with more details.
        val pages = LinkedHashMap<Long, Page>()
        var next = emptyMap<String, String>()
        repeat(MAX_PORTIONS) {
            val answer = try {
                request(settings, language, parameters + next)
            } catch (e: WikiException) {
                if (pages.isEmpty()) throw e
                return NearbyAnswer(pages.values.mapNotNull { it.toArticle(language) }, complete = false)
            }
            for (page in answer.query?.pages.orEmpty()) pages.merge(page.pageid, page, Page::plus)
            if (answer.next.isEmpty()) {
                return NearbyAnswer(pages.values.mapNotNull { it.toArticle(language) }, complete = true)
            }
            next = answer.next.mapValues { (it.value as? JsonPrimitive)?.content.orEmpty() }
        }
        return NearbyAnswer(pages.values.mapNotNull { it.toArticle(language) }, complete = false)
    }

    /** The whole article as plain text, with headings like `== History ==`. */
    @Throws(WikiException::class)
    suspend fun text(settings: Settings, language: String, articleId: Long): String {
        val answer = request(
            settings,
            language,
            mapOf(
                "action" to "query",
                "format" to "json",
                "formatversion" to "2",
                "pageids" to articleId.toString(),
                "prop" to "extracts",
                "explaintext" to "1",
            ),
        )
        return answer.query?.pages?.firstOrNull()?.extract?.takeIf { it.isNotBlank() }
            ?: throw WikiException(WikiProblem.BadAnswer)
    }

    /** The first sentences and a free image. Without a licence, there is no image, because it must be named. */
    @Throws(WikiException::class)
    suspend fun card(settings: Settings, language: String, articleId: Long): PlaceCard {
        val common = mapOf("action" to "query", "format" to "json", "formatversion" to "2")
        val page = request(
            settings,
            language,
            common + mapOf(
                "pageids" to articleId.toString(),
                "prop" to "extracts|pageimages",
                "exintro" to "1",
                "explaintext" to "1",
                "exsentences" to "2",
                "piprop" to "name|thumbnail",
                "pithumbsize" to "640",
            ),
        ).query?.pages?.firstOrNull() ?: throw WikiException(WikiProblem.BadAnswer)
        val text = PlaceCard(page.extract?.trim()?.ifEmpty { null })
        val image = page.thumbnail?.source ?: return text
        val file = page.pageimage ?: return text
        val details = try {
            request(
                settings,
                language,
                common + mapOf(
                    "titles" to "File:$file",
                    "prop" to "imageinfo",
                    "iiprop" to "extmetadata",
                    "iiextmetadatafilter" to "Artist|LicenseShortName",
                ),
            ).query?.pages?.firstOrNull()?.imageinfo?.firstOrNull()?.extmetadata.orEmpty()
        } catch (_: WikiException) {
            return text
        }
        fun detail(name: String) = (details[name]?.value as? JsonPrimitive)?.content?.let(::withoutHtml)?.ifEmpty { null }
        val licence = detail("LicenseShortName") ?: return text
        return text.copy(imageUrl = image, author = detail("Artist"), licence = licence)
    }

    private suspend fun request(settings: Settings, language: String, parameters: Map<String, String>): Answer {
        val address = settings.wikiAddress.replace("{language}", language)
        val url = address + (if ('?' in address) "&" else "?") +
            parameters.entries.joinToString("&") { (key, value) -> "$key=${URLEncoder.encode(value, "UTF-8")}" }

        // The lock is also held while waiting, so that nothing else asks in between.
        return oneAtATime.withLock {
            var failure: WikiException? = null
            for (attempt in 1..ATTEMPTS) {
                failure = try {
                    return@withLock read(http.get(url))
                } catch (e: IOException) {
                    WikiException(WikiProblem.NoConnection, FIRST_WAIT_MILLIS shl (attempt - 1), e)
                } catch (e: WikiException) {
                    if (e.waitMillis == 0L) throw e
                    e
                }
                if (attempt == ATTEMPTS || failure.waitMillis > LONGEST_WAIT_MILLIS) break
                delay(failure.waitMillis)
            }
            throw checkNotNull(failure)
        }
    }

    private fun read(answer: HttpAnswer): Answer {
        when {
            answer.status == 429 -> {
                val asked = (answer.retryAfter?.trim()?.toLongOrNull() ?: 0) * 1000
                throw WikiException(WikiProblem.TooManyRequests, maxOf(asked, SHORTEST_429_WAIT_MILLIS))
            }
            answer.status >= 500 -> throw IOException("Error ${answer.status} from the server")
            answer.status != 200 -> throw WikiException(WikiProblem.BadAnswer)
        }
        val read = try {
            json.decodeFromString<Answer>(answer.body)
        } catch (e: SerializationException) {
            throw WikiException(WikiProblem.BadAnswer, cause = e)
        }
        if (read.error != null) throw WikiException(WikiProblem.BadAnswer)
        return read
    }

    @Serializable
    private data class Answer(
        @SerialName("continue") val next: Map<String, JsonElement> = emptyMap(),
        val query: Query? = null,
        val error: JsonElement? = null,
    )

    @Serializable
    private data class Query(val pages: List<Page> = emptyList())

    @Serializable
    private data class Page(
        val pageid: Long = 0,
        val title: String = "",
        val lastrevid: Long = 0,
        val fullurl: String? = null,
        val coordinates: List<Coordinates> = emptyList(),
        val thumbnail: Thumbnail? = null,
        val description: String? = null,
        val pageprops: Properties? = null,
        val extract: String? = null,
        val pageimage: String? = null,
        val imageinfo: List<ImageInfo> = emptyList(),
    ) {
        operator fun plus(more: Page) = Page(
            pageid,
            title,
            maxOf(lastrevid, more.lastrevid),
            fullurl ?: more.fullurl,
            coordinates.ifEmpty { more.coordinates },
            thumbnail ?: more.thumbnail,
            description ?: more.description,
            pageprops ?: more.pageprops,
        )

        fun toArticle(language: String): Article? {
            val place = coordinates.firstOrNull() ?: return null
            return Article(
                id = pageid,
                language = language,
                title = title,
                latitude = place.lat,
                longitude = place.lon,
                url = fullurl ?: return null,
                revision = lastrevid,
                imageUrl = thumbnail?.source,
                placeType = place.type,
                wikidataId = pageprops?.wikidataId,
                isBroad = isBroadPlace(language, place.type, description),
            )
        }
    }

    @Serializable
    private data class Coordinates(val lat: Double, val lon: Double, val type: String? = null)

    @Serializable
    private data class Properties(@SerialName("wikibase_item") val wikidataId: String? = null)

    @Serializable
    private data class ImageInfo(val extmetadata: Map<String, Detail> = emptyMap())

    @Serializable
    private data class Detail(val value: JsonElement? = null)

    @Serializable
    private data class Thumbnail(val source: String)

    companion object {
        const val SEARCH_RADIUS_METERS = 1000
        private const val MAX_PORTIONS = 10
        private const val ATTEMPTS = 3
        private const val FIRST_WAIT_MILLIS = 2_000L
        private const val SHORTEST_429_WAIT_MILLIS = 5_000L
        private const val LONGEST_WAIT_MILLIS = 60_000L
        private val json = Json { ignoreUnknownKeys = true }
    }
}

/** Authors are often given as a link. */
internal fun withoutHtml(text: String): String = text
    .replace(Regex("<[^>]*>"), " ")
    .replace("&nbsp;", " ").replace("&#160;", " ")
    .replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'")
    .replace("&lt;", "<").replace("&gt;", ">")
    .replace("&amp;", "&")
    .replace(Regex("\\s+"), " ")
    .trim()
