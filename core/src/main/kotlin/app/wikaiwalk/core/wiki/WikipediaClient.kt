package app.wikaiwalk.core.wiki

import app.wikaiwalk.core.SPACES
import app.wikaiwalk.core.places.Symbol
import app.wikaiwalk.core.places.symbolOf
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.tolerantJson
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

enum class WikiProblem { NoConnection, TooManyRequests, BadAnswer }

class WikiException(val problem: WikiProblem, val waitMillis: Long = 0, cause: Throwable? = null, /** Only this question must wait, and others may be asked. */ val isForThisOnly: Boolean = false) :
    Exception(problem.name, cause)

/** [complete] is false when Wikipedia stopped answering halfway. Some details are missing then. */
data class NearbyAnswer(
    val articles: List<Article>,
    val complete: Boolean,
    /** There are probably more, further away than these. */
    val isCut: Boolean = false,
)

/** What the card of a place shows. [author] and [licence] belong to the image. */
data class PlaceCard(
    val introduction: String?,
    val imageUrl: String? = null,
    val author: String? = null,
    val licence: String? = null,
    /** The same image with more pixels, for zooming in. Null when Wikipedia names none. */
    val sharpImageUrl: String? = null,
)

/** Asks Wikipedia, one request at a time, and waits as long as Wikipedia asks for. */
class WikipediaClient(private val http: HttpClient) {
    private val oneAtATime = Mutex()

    @Throws(WikiException::class)
    suspend fun nearby(settings: Settings, language: String, latitude: Double, longitude: Double): NearbyAnswer {
        val parameters = COMMON + DETAILS + mapOf(
            "generator" to "geosearch",
            // Four decimals are about 10 m. Wikipedia needs no more than that.
            "ggscoord" to String.format(Locale.ROOT, "%.4f|%.4f", latitude, longitude),
            "ggsradius" to SEARCH_RADIUS_METERS.toString(),
            "ggslimit" to MOST_NEARBY.toString(),
            "colimit" to "50",
            "pilimit" to "50",
        )
        val (pages, isComplete) = allPages(settings, language, parameters)
        return NearbyAnswer(pages.mapNotNull { it.toArticle(language) }, isComplete, isCut = pages.size >= MOST_NEARBY)
    }

    /** Wikipedia can hand out details in portions. Every further answer repeats the pages with more details. False when it stopped answering halfway. */
    private suspend fun allPages(settings: Settings, language: String, parameters: Map<String, String>): Pair<Collection<Page>, Boolean> {
        val pages = LinkedHashMap<Long, Page>()
        var next = emptyMap<String, String>()
        repeat(MAX_PORTIONS) {
            val answer = try {
                request(settings, language, parameters + next)
            } catch (e: WikiException) {
                if (pages.isEmpty()) throw e
                return pages.values to false
            }
            for (page in answer.query?.pages.orEmpty()) pages.merge(page.pageid, page, Page::plus)
            if (answer.next.isEmpty()) return pages.values to true
            next = answer.next.mapValues { (it.value as? JsonPrimitive)?.content.orEmpty() }
        }
        return pages.values to false
    }

    /** An article with little more than its point. */
    data class Spotted(val id: Long, val language: String, val latitude: Double, val longitude: Double, val wikidataId: String?)

    /** What is around a point, as far as Wikipedia looks at once: [WIDEST_METERS] and [MOST_SPOTTED] articles, the nearest ones. */
    @Throws(WikiException::class)
    suspend fun spotted(settings: Settings, language: String, latitude: Double, longitude: Double, radiusMeters: Int): List<Spotted> {
        val (pages, isComplete) = allPages(
            settings,
            language,
            COMMON + mapOf(
                "generator" to "geosearch",
                "ggscoord" to String.format(Locale.ROOT, "%.4f|%.4f", latitude, longitude),
                "ggsradius" to radiusMeters.coerceIn(10, WIDEST_METERS).toString(),
                "ggslimit" to MOST_SPOTTED.toString(),
                "prop" to "coordinates|pageprops",
                "colimit" to "max",
                "ppprop" to "wikibase_item",
            ),
        )
        // Without the rest, places would be missing, and nobody would know.
        if (!isComplete) throw WikiException(WikiProblem.TooManyRequests)
        return pages.mapNotNull { page ->
            page.coordinates.firstOrNull()?.let { Spotted(page.pageid, language, it.lat, it.lon, page.pageprops?.wikidataId) }
        }
    }

    /** The articles with these [ids], at most [MOST_AT_ONCE]. */
    @Throws(WikiException::class)
    suspend fun withIds(settings: Settings, language: String, ids: List<Long>): List<Article> = allPages(
        settings,
        language,
        COMMON + DETAILS + mapOf("pageids" to ids.joinToString("|"), "colimit" to "50", "pilimit" to "50"),
    ).first.mapNotNull { it.toArticle(language) }

    /** The articles with one of these [titles], also when a title only leads to another one. Without a point on the map they don't count. */
    @Throws(WikiException::class)
    suspend fun titled(settings: Settings, language: String, titles: List<String>): List<Article> =
        articles(settings, language, mapOf("titles" to titles.joinToString("|"), "redirects" to "1"))

    /** The articles that fit the [words] best, the best one first. */
    @Throws(WikiException::class)
    suspend fun search(settings: Settings, language: String, words: String): List<Article> =
        articles(settings, language, mapOf("generator" to "search", "gsrsearch" to words, "gsrlimit" to MOST_FOUND.toString()))

    /** For what the user is typing: articles whose name begins with the [words], the best known ones first. Without a point on the map they don't count. */
    @Throws(WikiException::class)
    suspend fun beginningWith(settings: Settings, language: String, words: String): List<FoundPlace> =
        found(settings, language, mapOf("generator" to "prefixsearch", "gpssearch" to words, "gpslimit" to MOST_BEGINNINGS.toString(), "redirects" to "1"))

    /** Like [beginningWith], but the [words] can stand anywhere in the article. */
    @Throws(WikiException::class)
    suspend fun mentioning(settings: Settings, language: String, words: String): List<FoundPlace> =
        found(settings, language, mapOf("generator" to "search", "gsrsearch" to words, "gsrlimit" to MOST_BEGINNINGS.toString()))

    private suspend fun found(settings: Settings, language: String, which: Map<String, String>): List<FoundPlace> =
        // Otherwise Wikipedia names the points of only ten articles.
        pages(settings, language, which + ("colimit" to MOST_BEGINNINGS.toString()))
            .mapNotNull { page -> page.toArticle(language)?.let { FoundPlace(it, page.description.orEmpty()) } }

    /** An article about a thing, which needs no point on the map. [intro] is how it begins. */
    data class ObjectArticle(val article: Article, val intro: String)

    /** Like [titled], for paintings, statues and other things. */
    @Throws(WikiException::class)
    suspend fun objectsTitled(settings: Settings, language: String, titles: List<String>): List<ObjectArticle> =
        objects(settings, language, mapOf("titles" to titles.joinToString("|"), "redirects" to "1"))

    /** Like [search], for paintings, statues and other things. */
    @Throws(WikiException::class)
    suspend fun searchObjects(settings: Settings, language: String, words: String, most: Int = MOST_FOUND): List<ObjectArticle> =
        objects(settings, language, mapOf("generator" to "search", "gsrsearch" to words, "gsrlimit" to most.toString()))

    private suspend fun objects(settings: Settings, language: String, which: Map<String, String>): List<ObjectArticle> {
        val details = mapOf(
            "prop" to "coordinates|description|pageprops|info|extracts",
            "ppprop" to "wikibase_item|disambiguation",
            "inprop" to "url",
            "exintro" to "1",
            "explaintext" to "1",
            "exlimit" to "max",
        )
        return request(settings, language, COMMON + which + details).query?.pages.orEmpty().sortedBy { it.index }.mapNotNull { it.toObject(language) }
    }

    /** What Wikivoyage has about the towns around there, the nearest first. Whole regions are left out. */
    @Throws(WikiException::class)
    suspend fun townGuides(settings: Settings, language: String, latitude: Double, longitude: Double): List<Article> = pages(
        settings.copy(wikiAddress = WIKIVOYAGE),
        language,
        mapOf(
            "generator" to "geosearch",
            "ggscoord" to String.format(Locale.ROOT, "%.4f|%.4f", latitude, longitude),
            "ggsradius" to WIDEST_METERS.toString(),
            "ggslimit" to "20",
            "colimit" to "20",
            "pilimit" to "20",
        ),
    ).filterNot { isRegion(it.title, it.description) }.mapNotNull { it.toArticle(language)?.ofVoyage() }.sortedBy { it.distanceFrom(latitude, longitude) }

    /** The one with this [title] on Wikivoyage, or null when there is none. */
    @Throws(WikiException::class)
    suspend fun guide(settings: Settings, language: String, title: String): Article? =
        pages(settings.copy(wikiAddress = WIKIVOYAGE), language, mapOf("titles" to title, "redirects" to "1"))
            .firstOrNull { it.pageid != 0L && it.pageprops?.disambiguation == null }?.toArticle(language)?.ofVoyage()

    private suspend fun articles(settings: Settings, language: String, which: Map<String, String>): List<Article> =
        pages(settings, language, which).mapNotNull { it.toArticle(language) }

    private suspend fun pages(settings: Settings, language: String, which: Map<String, String>): List<Page> =
        request(settings, language, COMMON + which + DETAILS).query?.pages.orEmpty().sortedBy { it.index }

    /** The whole article as plain text, with headings like `== History ==`. */
    @Throws(WikiException::class)
    suspend fun text(settings: Settings, article: Article): String {
        val answer = request(
            settings.of(article),
            article.language,
            COMMON + mapOf(
                "pageids" to article.id.toString(),
                "prop" to "extracts",
                "explaintext" to "1",
            ),
        )
        return answer.query?.pages?.firstOrNull()?.extract?.takeIf { it.isNotBlank() }
            ?: throw WikiException(WikiProblem.BadAnswer)
    }

    /**
     * The first sentences, and once more with a photo when there is one. It comes from the article, else
     * from Wikidata. Without a licence there is no image, because it must be named.
     */
    @Throws(WikiException::class)
    fun card(settings: Settings, article: Article): Flow<PlaceCard> = settings.of(article).let { card(it, article, article.language) }

    private fun card(settings: Settings, article: Article, language: String): Flow<PlaceCard> = flow {
        article.facts?.let { facts ->
            val text = PlaceCard(facts.joinToString(" "))
            emit(text)
            val card = try {
                article.wikidataId?.let { wikidataImage(it) }?.let { withImage(text, settings, language, it) }
            } catch (_: WikiException) {
                null
            }
            card?.let { emit(it) }
            return@flow
        }
        val page = request(
            settings,
            language,
            COMMON + mapOf(
                "pageids" to article.id.toString(),
                "prop" to "extracts|pageimages",
                "exintro" to "1",
                "explaintext" to "1",
                "exsentences" to "2",
                "piprop" to "name",
            ),
        ).query?.pages?.firstOrNull() ?: throw WikiException(WikiProblem.BadAnswer)
        val text = PlaceCard(page.extract?.trim()?.ifEmpty { null })
        emit(text)
        val card = try {
            page.pageimage?.let { withImage(text, settings, language, it) }
                ?: article.wikidataId?.let { wikidataImage(it) }?.let { withImage(text, settings, language, it) }
        } catch (_: WikiException) {
            null
        }
        card?.let { emit(it) }
    }

    /** Every Wikipedia also knows the files of Wikimedia Commons. */
    private suspend fun withImage(text: PlaceCard, settings: Settings, language: String, file: String): PlaceCard? {
        if (!isPhoto(file)) return null
        val parameters = COMMON + mapOf(
            "titles" to "File:$file",
            "prop" to "imageinfo",
            "iiprop" to "extmetadata|url",
            "iiurlwidth" to "960",
            "iiextmetadatafilter" to "Artist|LicenseShortName",
        )
        val image = askForImage(wikiUrl(settings.wikiAddress, language, parameters)).query?.pages?.firstOrNull()?.imageinfo?.firstOrNull()
        fun detail(name: String) =
            (image?.extmetadata?.get(name)?.value as? JsonPrimitive)?.content?.let(::withoutHtml)?.ifEmpty { null }
        val licence = detail("LicenseShortName") ?: return null
        return text.copy(imageUrl = image?.thumburl ?: return null, author = detail("Artist"), licence = licence, sharpImageUrl = image.sharpest())
    }

    /** The name of the file that Wikidata shows for a place. */
    private suspend fun wikidataImage(id: String): String? {
        val parameters = mapOf("action" to "wbgetclaims", "format" to "json", "formatversion" to "2", "entity" to id, "property" to "P18")
        return askForImage("$WIKIDATA?${query(parameters)}").claims["P18"].orEmpty()
            .sortedByDescending { it.rank == "preferred" }
            .firstNotNullOfOrNull { (it.mainsnak?.datavalue?.value as? JsonPrimitive)?.content }
    }

    /**
     * Once only and without waiting for its turn, so that an image never holds up the text of a story.
     */
    private suspend fun askForImage(url: String): Answer = try {
        read(http.get(url))
    } catch (e: IOException) {
        throw WikiException(WikiProblem.NoConnection, cause = e)
    }

    private suspend fun request(settings: Settings, language: String, parameters: Map<String, String>): Answer {
        val url = wikiUrl(settings.wikiAddress, language, parameters)

        for (attempt in 1..ATTEMPTS) {
            val failure = oneAtATime.withLock {
                val failure = try {
                    return read(http.get(url))
                } catch (e: IOException) {
                    WikiException(WikiProblem.NoConnection, FIRST_WAIT_MILLIS shl (attempt - 1), e)
                } catch (e: WikiException) {
                    e
                }
                if (failure.waitMillis == 0L || attempt == ATTEMPTS || failure.waitMillis > LONGEST_WAIT_MILLIS) throw failure
                // The lock is held while waiting, so that nothing else asks in between.
                if (!failure.isForThisOnly) delay(failure.waitMillis)
                failure
            }
            // A search that is too busy must not hold up the text of a place.
            if (failure.isForThisOnly) delay(failure.waitMillis)
        }
        error("The last attempt always ends it")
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
            tolerantJson.decodeFromString<Answer>(answer.body)
        } catch (e: IllegalArgumentException) {
            throw WikiException(WikiProblem.BadAnswer, cause = e)
        }
        if (read.error != null) {
            // These come with status 200 and are over in a moment, above all when the search has too much to do.
            val code = ((read.error as? JsonObject)?.get("code") as? JsonPrimitive)?.contentOrNull.orEmpty()
            throw if (PASSING_ERROR.containsMatchIn(code)) WikiException(WikiProblem.TooManyRequests, SHORTEST_429_WAIT_MILLIS, isForThisOnly = "search" in code) else WikiException(WikiProblem.BadAnswer)
        }
        return read
    }

    @Serializable
    private data class Answer(
        @SerialName("continue") val next: Map<String, JsonElement> = emptyMap(),
        val query: Query? = null,
        val claims: Map<String, List<Claim>> = emptyMap(),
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
        /** Its place among the answers of a search. */
        val index: Int = 0,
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
            val isBroad = isBroadPlace(language, place.type, description)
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
                isBroad = isBroad,
                symbol = if (isBroad) Symbol.Place else symbolOf(language, description, title),
            )
        }
    }

    /** Null for a page that only lists others with the same name. */
    private fun Page.toObject(language: String): ObjectArticle? {
        if (pageid == 0L || pageprops?.disambiguation != null) return null
        val at = coordinates.firstOrNull()
        val article = Article(
            pageid, language, title, at?.lat ?: 0.0, at?.lon ?: 0.0, fullurl ?: return null, lastrevid,
            wikidataId = pageprops?.wikidataId, isObject = true,
        )
        return ObjectArticle(article, "${description.orEmpty()} ${extract.orEmpty()}".trim())
    }

    @Serializable
    private data class Coordinates(val lat: Double, val lon: Double, val type: String? = null)

    @Serializable
    private data class Properties(
        @SerialName("wikibase_item") val wikidataId: String? = null,
        /** Empty, but there. */
        val disambiguation: String? = null,
    )

    @Serializable
    private data class Claim(val mainsnak: Snak? = null, val rank: String = "")

    @Serializable
    private data class Snak(val datavalue: Detail? = null)

    @Serializable
    private data class ImageInfo(
        val thumburl: String? = null,
        val extmetadata: Map<String, Detail> = emptyMap(),
        /** For screens with more pixels: "1.5" and "2" times as wide. Only what the original is large enough for. */
        val responsiveUrls: JsonElement? = null,
    ) {
        fun sharpest(): String? = (responsiveUrls as? JsonObject)?.entries
            ?.maxByOrNull { it.key.toFloatOrNull() ?: 0f }
            ?.let { (it.value as? JsonPrimitive)?.contentOrNull }
            ?.let { if (it.startsWith("//")) "https:$it" else it }
            ?.takeIf { it.startsWith("https://") }
    }

    @Serializable
    private data class Detail(val value: JsonElement? = null)

    @Serializable
    private data class Thumbnail(val source: String)

    companion object {
        const val SEARCH_RADIUS_METERS = 1000
        private const val MOST_NEARBY = 50
        const val WIDEST_METERS = 10_000
        const val MOST_SPOTTED = 500
        const val MOST_AT_ONCE = 50
        internal const val WIKIVOYAGE = "https://{language}.wikivoyage.org/w/api.php"
        private const val WIKIDATA = "https://www.wikidata.org/w/api.php"
        private val COMMON = mapOf("action" to "query", "format" to "json", "formatversion" to "2")

        /** What an [Article] is made of. */
        private val DETAILS = mapOf(
            "prop" to "coordinates|description|pageimages|pageprops|info",
            "coprop" to "type",
            "piprop" to "thumbnail",
            "pithumbsize" to "640",
            "ppprop" to "wikibase_item",
            "inprop" to "url",
        )
        private const val MAX_PORTIONS = 10
        private const val MOST_FOUND = 5

        /** Many of them have no point on the map. */
        private const val MOST_BEGINNINGS = 20
        private const val ATTEMPTS = 3
        private val PASSING_ERROR = Regex("too-busy|ratelimited|maxlag|readonly|internal_api_error|timeout")
        private const val FIRST_WAIT_MILLIS = 2_000L
        private const val SHORTEST_429_WAIT_MILLIS = 5_000L
        private const val LONGEST_WAIT_MILLIS = 60_000L
    }
}

/** With the address where the [article] is. */
internal fun Settings.of(article: Article): Settings = if (article.isVoyage) copy(wikiAddress = WikipediaClient.WIKIVOYAGE) else this

private fun Article.ofVoyage() = copy(isVoyage = true, isBroad = true, symbol = Symbol.Place)

private fun query(parameters: Map<String, String>) =
    parameters.entries.joinToString("&") { (key, value) -> "$key=${URLEncoder.encode(value, "UTF-8")}" }

internal fun wikiUrl(pattern: String, language: String, parameters: Map<String, String>): String {
    val address = pattern.replace("{language}", language)
    return address + (if ('?' in address) "&" else "?") + query(parameters)
}

/** Authors are often given as a link. */
private val TAG = Regex("<[^>]*>")

internal fun withoutHtml(text: String): String = text
    .replace(TAG, " ")
    .replace("&nbsp;", " ").replace("&#160;", " ")
    .replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'")
    .replace("&lt;", "<").replace("&gt;", ">")
    .replace("&amp;", "&")
    .replace(SPACES, " ")
    .trim()
