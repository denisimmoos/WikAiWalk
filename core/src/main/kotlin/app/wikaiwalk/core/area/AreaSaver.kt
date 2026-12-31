package app.wikaiwalk.core.area

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.StoryPiece
import app.wikaiwalk.core.map.FileSource
import app.wikaiwalk.core.map.LanguageMap
import app.wikaiwalk.core.map.isPicture
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.sights.GeoapifyClient
import app.wikaiwalk.core.sights.Sight
import app.wikaiwalk.core.translate.Translations
import app.wikaiwalk.core.translate.Translator
import app.wikaiwalk.core.voice.SpeakableText
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.core.wiki.thumbnailUrl
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.withTimeoutOrNull

/** What an area gets besides Wikipedia and the map. */
interface AreaExtras {
    /** The places with a star. */
    fun starred(): List<Article>

    /** Those of the articles that have a story for the profile of now. */
    fun withStory(articles: List<Article>): Set<String>

    /** As when the user taps "Listen", so with the same budget and the same settings. Ends with an [AiException]. */
    fun tell(article: Article, isNew: Boolean, paragraphs: suspend () -> List<String>): Flow<StoryPiece>

    /** The places of OpenStreetMap around a point. Ends with an [AiException]. */
    @Throws(AiException::class)
    suspend fun sights(latitude: Double, longitude: Double): List<Sight>
}

/**
 * Loads an area, politely: one request after the other to Wikipedia, and four at a time for the map. It can end at any
 * time and goes on where it was, because every answer is saved right away.
 */
class AreaSaver(
    private val areas: SavedAreas,
    private val http: HttpClient,
    private val files: FileSource,
    private val finder: AreaFinder,
    private val translator: Translator,
    private val extras: AreaExtras,
    private val clock: WallClock,
    private val settings: () -> Settings,
) {
    /** It must wait, or it isn't wanted any more. */
    private class Pause : RuntimeException()

    /** False when something is left for later. [mayGoOn] is asked before every step. */
    suspend fun load(id: String, mayGoOn: () -> Boolean): Boolean = try {
        areas.find(id)?.let { Work(it, mayGoOn).run() }
        true
    } catch (_: Pause) {
        areas.find(id)?.state != AreaState.Loading
    } catch (_: WikiException) {
        false // Not even the list of the places is there.
    } catch (_: NoRoomException) {
        areas.change(id) { copy(state = AreaState.Full, bytes = areas.folder(id).bytes()) }
        true
    }

    private inner class Work(private val area: SavedArea, private val mayGoOn: () -> Boolean) {
        private val id = area.id
        private val folder = areas.folder(id)
        private val since = area.startedAtMillis
        private val client = WikipediaClient(Recorder())
        private var content = areas.content(id)

        /** A file or a picture that didn't come. */
        private var isAnyMissing = false

        /** The user can also have stopped it and asked for something else since. That is another work. */
        private fun check() {
            val mayGoOn = mayGoOn()
            val now = areas.find(id)
            val isSame = now != null && now.state == AreaState.Loading && now.startedAtMillis == area.startedAtMillis &&
                now.storiesOnly == area.storiesOnly && now.isRewrite == area.isRewrite
            if (!mayGoOn || !isSame) throw Pause()
        }

        suspend fun run() {
            check()
            if (area.storiesOnly) {
                stories()
                check()
                return areas.change(id) { copy(state = AreaState.Saved, storiesOnly = false, bytes = folder.bytes()) }
            }
            if (content.foundAtMillis < since || area.language != settings().language) find()
            areas.change(id) { copy(total = content.articles.size) }
            if (area.isMapWanted) {
                val isComplete = map()
                areas.change(id) { copy(hasMap = isComplete || hasMap, mapLanguage = settings().mapLanguage.orEmpty()) }
            }
            val missing = articles()
            if (area.wishes.hours) sights()
            translator()
            if (area.wishes.stories && (!area.isRefresh || area.isRewrite)) stories()
            check()
            // What didn't come again is still there from before.
            if (missing == 0 && !isAnyMissing) folder.deleteBefore(since)
            areas.change(id) { copy(state = AreaState.Saved, isRefresh = false, isRewrite = false, rewritten = if (storyProblem == null) emptySet() else rewritten, savedAtMillis = savedAtMillis?.takeIf { it >= startedAtMillis } ?: clock.epochMillis(), missing = missing, bytes = folder.bytes()) }
        }

        private suspend fun find() {
            val language = settings().language
            val before = content.articles
            val paced = WikipediaClient(Paced())
            val places = finder.find(paced, area.bounds)
            val found = finder.articles(paced, places)
            // A star may be outside of the languages that are searched.
            val stars = extras.starred().filter { star -> star.isHere() && found.none { it.isSameAs(star) } }
            // A place that has a story keeps it, also when its article is now in another language.
            val told = area.stories.mapNotNull { key -> before.firstOrNull { it.key == key } }
            val alsoTold = (found + stars).filter { new -> told.any { new.isSameAs(it) } }.map { it.key }
            content = content.copy(articles = found + stars, foundAtMillis = clock.epochMillis())
            areas.setContent(id, content)
            areas.change(id) { copy(language = language, stories = stories + alsoTold) }
            // Where the user has searched for no town, the nearest one gives the name.
            val name = (content.articles.firstOrNull { it.isTown } ?: content.articles.firstOrNull { it.isBroad && it.placeType != "event" } ?: content.articles.firstOrNull())?.title
            if (area.name.isEmpty() && name != null) areas.change(id) { copy(name = name) }
        }

        private fun Article.isHere() = facts == null && !isObject && area.bounds.contains(latitude, longitude)

        private fun Article.isSameAs(other: Article) = key == other.key || wikidataId != null && wikidataId == other.wikidataId

        /** The number of places that failed. */
        private suspend fun articles(): Int {
            var missing = 0
            var inARow = 0
            val ready = mutableSetOf<String>()
            val here = content.articles.map { it.key }.toSet()
            for ((number, article) in content.articles.withIndex()) {
                check()
                try {
                    client.text(settings(), article.language, article.id)
                    ready += article.key
                    inARow = 0
                    pictures(article)
                } catch (_: WikiException) {
                    check()
                    missing++
                    // That is no single broken article.
                    if (++inARow == MOST_IN_A_ROW) throw Pause()
                }
                // Before an update has come to a place, its old version counts.
                content = content.copy(ready = (content.ready intersect here) + ready)
                areas.setContent(id, content, isWritten = number % SavedAreas.WRITE_EVERY == 0 || number == content.articles.lastIndex)
                areas.change(id) { copy(done = number + 1) }
            }
            return missing
        }

        /** Without them, the place is still there. */
        private suspend fun pictures(article: Article) {
            val card = client.card(settings(), article).lastOrNull()
            for (url in listOfNotNull(article.thumbnailUrl(), card?.imageUrl)) file(url, ::isPicture)
        }

        /** Null when it doesn't come. */
        private suspend fun file(url: String, isRight: (ByteArray) -> Boolean = { true }): ByteArray? {
            folder.read(url, since)?.let { return it }
            for (attempt in 1..ATTEMPTS) {
                check()
                try {
                    val answer = files.get(url, etag = null)
                    if (answer.status == 200 && isRight(answer.bytes)) return answer.bytes.also { folder.write(url, it, clock.epochMillis()) }
                    // There is nothing in the middle of an ocean.
                    if (answer.status == 404 || answer.status == 204) return ByteArray(0).also { if (area.isMapWanted && isPartOfMap(url)) folder.write(url, it, clock.epochMillis()) }
                } catch (_: IOException) {
                    check()
                }
                if (attempt < ATTEMPTS) delay(WAIT_MILLIS * attempt)
            }
            isAnyMissing = true
            return null
        }

        private fun isPartOfMap(url: String) = url.startsWith(LanguageMap.STYLE_ADDRESS.substringBefore("/styles"))

        /** Whether everything of it is there. */
        private suspend fun map(): Boolean {
            val parts = file(LanguageMap.STYLE_ADDRESS, LanguageMap::isStyle)?.let(MapParts::of) ?: return false
            val sources = parts.tiles + parts.descriptions.map { address -> file(address)?.let(MapParts::source) ?: return false }
            val languages = setOfNotNull(settings().mapLanguage, settings().language)
            val blocks = MapParts.USUAL_BLOCKS.toMutableSet()
            var bytes = 0L
            var isComplete = true
            for (source in sources) {
                val addresses = source.addresses(area.bounds)
                if (addresses.size > MOST_TILES) return false
                for (few in addresses.chunked(AT_ONCE)) {
                    val tiles = coroutineScope { few.map { async { file(it) } }.awaitAll() }
                    for (tile in tiles) {
                        if (tile == null) isComplete = false else if (source.hasNames) blocks += MapParts.blocks(tile, languages)
                        bytes += tile?.size ?: 0
                    }
                    if (bytes > MOST_BYTES) return false
                }
            }
            for (few in (parts.symbols + parts.letters(blocks)).chunked(AT_ONCE)) {
                if (coroutineScope { few.map { async { file(it) } }.awaitAll() }.any { it == null }) isComplete = false
            }
            return isComplete
        }

        private suspend fun sights() {
            if (content.sightsAtMillis >= since) return
            val all = mutableListOf<Sight>()
            try {
                for ((latitude, longitude) in area.bounds.circles(GeoapifyClient.RADIUS_METERS.toDouble())) {
                    check()
                    all += extras.sights(latitude, longitude)
                }
            } catch (e: AiException) {
                check()
                areas.change(id) { copy(hoursProblem = e.problem) }
                if (all.isEmpty()) return
                content = content.copy(sights = (all + content.sights).distinctBy { it.id })
                return areas.setContent(id, content)
            }
            content = content.copy(sights = all.distinctBy { it.id }, sightsAtMillis = clock.epochMillis())
            areas.setContent(id, content)
            areas.change(id) { copy(hoursProblem = null) }
        }

        private suspend fun translator() {
            val to = settings().language
            val failed = content.articles.map { it.language }.distinct().filter { from ->
                check()
                from != to && (translator.missing(from, to) ?: 0) > 0 &&
                    // Android would wait for the internet without an end, and with it all other areas.
                    withTimeoutOrNull(Translations.LONGEST_LOADING_MILLIS) { translator.load(from, to) } != true
            }
            areas.change(id) { copy(untranslated = failed) }
        }

        /** From the articles that are saved already, so a new profile costs no new download. */
        private suspend fun stories() {
            val stars = extras.starred().filter { it.isHere() }
            // Later, the same places as before get one too.
            val before = areas.find(id)?.stories.orEmpty().takeIf { area.storiesOnly || area.isRefresh }.orEmpty()
            val chosen = content.articles.filter { article -> article.key in before || stars.any { article.isSameAs(it) } }
            val wanted = chosen.ifEmpty { bestKnown() }
            // Nothing is paid for twice.
            val told = if (area.isRewrite) areas.find(id)?.rewritten.orEmpty().let { done -> if (done.isEmpty()) done else done intersect extras.withStory(wanted) } else extras.withStory(wanted)
            areas.change(id) { copy(stories = stories + wanted.map { it.key }, storyProblem = null) }
            val articles = wanted.filter { it.key !in told }
            for (article in articles) {
                check()
                try {
                    extras.tell(article, area.isRewrite) { paragraphs(article) }.collect()
                    if (area.isRewrite) areas.change(id) { copy(rewritten = rewritten + article.key) }
                } catch (_: WikiException) {
                    continue
                } catch (e: AiException) {
                    check()
                    return areas.change(id) { copy(storyProblem = e.problem) }
                }
            }
        }

        /** Without a star. The more people know a place, the more they have written about it. */
        private suspend fun bestKnown(): List<Article> = content.articles.filter { !it.isBroad && it.key in content.ready }
            .map { it to client.text(settings(), it.language, it.id).length }.sortedByDescending { it.second }.take(BEST_KNOWN).map { it.first }

        private suspend fun paragraphs(article: Article): List<String> =
            SpeakableText.article(client.text(settings(), article.language, article.id))

        private open inner class Paced : HttpClient by http {
            override suspend fun get(url: String, headers: Map<String, String>): HttpAnswer {
                check()
                delay(PACE_MILLIS)
                return http.get(url, headers)
            }
        }

        /** Asks only for what isn't there, and saves every good answer. */
        private inner class Recorder : Paced() {
            override suspend fun get(url: String, headers: Map<String, String>): HttpAnswer {
                folder.read(url, if (area.storiesOnly) Long.MIN_VALUE else since)?.let { return HttpAnswer(200, it.decodeToString()) }
                return super.get(url, headers).also { answer ->
                    // Errors of Wikipedia and login pages of hotels also come with status 200.
                    val isGood = answer.status == 200 && answer.body.startsWith("{") && !answer.body.startsWith("{\"error\"")
                    if (isGood) folder.write(url, answer.body.encodeToByteArray(), clock.epochMillis())
                }
            }
        }
    }

    companion object {
        /** Wikipedia allows 200 requests in a minute. The app itself needs some of them. */
        const val PACE_MILLIS = 500L
        const val BEST_KNOWN = 10
        private const val WAIT_MILLIS = 2_000L
        private const val ATTEMPTS = 3
        private const val MOST_IN_A_ROW = 5

        /** The rules of OpenFreeMap for saving a part of the map. */
        private const val AT_ONCE = 4
        private const val MOST_TILES = 3_000
        private const val MOST_BYTES = 50_000_000L
    }
}
