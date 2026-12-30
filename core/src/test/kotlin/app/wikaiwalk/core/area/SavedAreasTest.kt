@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.area

import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.StoryPiece
import app.wikaiwalk.core.ai.Usage
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.map.Download
import app.wikaiwalk.core.map.FakeFileSource
import app.wikaiwalk.core.map.LanguageMap
import app.wikaiwalk.core.map.WebFiles
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.sights.CreditMeter
import app.wikaiwalk.core.sights.HoursState
import app.wikaiwalk.core.sights.Sight
import app.wikaiwalk.core.sights.OpeningHours
import app.wikaiwalk.core.sights.GeoapifyClient
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.translate.FakeTranslator
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.ArticleTexts
import app.wikaiwalk.core.wiki.FakeCountrySource
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.NearbyArticles
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.WikipediaClient
import java.io.File
import java.net.URLDecoder
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

class SavedAreasTest {
    private val root: File = createTempDirectory().toFile()
    private val folder = File(root, "areas")
    private val http = FakeHttpClient()
    private val files = FakeFileSource()
    private val translator = FakeTranslator()
    private var settings = Settings(language = "en", mapLanguage = LanguageMap.LOCAL)
    private var now = 1_800_000_000_000L
    private val clock = WallClock { now }
    private val areas = SavedAreas(folder, clock)
    private val bounds = Bounds.around(43.7696, 11.2558, 1_500.0)

    /** Pages of Wikipedia that don't answer. */
    private val broken = mutableSetOf<Long>()
    private var isOnline = true
    private val titles = mapOf(1L to "Cathedral", 2L to "Old Bridge", 3L to "Town Hall")

    private val extras = object : AreaExtras {
        var stars = listOf<Article>()
        val told = mutableListOf<String>()
        var aiProblem: AiProblem? = null
        var sightsProblem: AiProblem? = null
        override fun starred() = stars
        var withStory = setOf<String>()
        override fun withStory(articles: List<Article>) = withStory
        override fun tell(article: Article, isNew: Boolean, paragraphs: suspend () -> List<String>): Flow<StoryPiece> = flow {
            aiProblem?.let { throw AiException(it) }
            told += paragraphs().first()
            emit(StoryPiece.End(Usage(1, 1)))
        }

        override suspend fun sights(latitude: Double, longitude: Double): List<Sight> {
            sightsProblem?.let { throw AiException(it) }
            return listOf(Sight(7, "Cathedral", 43.7696, 11.2558, openingHours = "24/7", url = "https://example.org", seenAtMillis = now))
        }
    }

    init {
        http.otherwise = ::wikipedia
        files.answerFor = ::web
    }

    @AfterTest
    fun clean() {
        root.deleteRecursively()
    }

    private fun page(id: Long) = """{"pageid":$id,"title":"${titles[id]}","lastrevid":5,"fullurl":"https://en.wikipedia.org/?curid=$id",
        "coordinates":[{"lat":${43.7696 + id * 0.001},"lon":11.2558,"type":"landmark"}],"pageprops":{"wikibase_item":"Q$id"},"pageimage":"$id.jpg",
        "thumbnail":{"source":"https://upload.wikimedia.org/a/640px-$id.jpg"}}"""

    /** Made up in the format of Wikipedia. */
    private fun wikipedia(url: String): HttpAnswer? {
        if (!isOnline) return null
        val asked = URLDecoder.decode(url, "UTF-8")
        val id = Regex("pageids=(\\d+)(&|$)").find(asked)?.groupValues?.get(1)?.toLong()
        return HttpAnswer(
            200,
            when {
                id in broken -> """{"error":{"code":"broken"}}"""
                "geosearch" in asked || "colimit" in asked -> if ("//en." in asked) """{"query":{"pages":[${titles.keys.joinToString(transform = ::page)}]}}""" else """{"batchcomplete":true}"""
                "imageinfo" in asked -> """{"query":{"pages":[{"imageinfo":[{"thumburl":"https://upload.wikimedia.org/large.jpg","extmetadata":{"LicenseShortName":{"value":"CC0"}}}]}]}}"""
                "exintro" in asked -> """{"query":{"pages":[{"pageid":$id,"extract":"In short.","pageimage":"$id.jpg"}]}}"""
                else -> """{"query":{"pages":[{"pageid":$id,"extract":"All about ${titles[id]}."}]}}"""
            },
        )
    }

    private fun web(url: String): Download? = when {
        !isOnline -> null
        url == LanguageMap.STYLE_ADDRESS -> Download(200, STYLE.encodeToByteArray())
        url.endsWith("/planet") -> Download(200, """{"tiles":["https://tiles.openfreemap.org/planet/2026_1_pt/{z}/{x}/{y}.pbf"],"minzoom":0,"maxzoom":14}""".encodeToByteArray())
        url.endsWith(".pbf") && "/fonts/" !in url -> Download(200, tileWith("name" to "Firenze"))
        url.endsWith(".jpg") -> Download(200, FakeFileSource.PICTURE)
        else -> Download(200, "part".encodeToByteArray())
    }

    private fun saver(web: FakeHttpClient = http) =
        AreaSaver(areas, web, files, AreaFinder(FakeCountrySource("IT"), clock) { settings }, translator, extras, clock) { settings }

    private suspend fun save(wishes: AreaWishes = AreaWishes(), mayGoOn: () -> Boolean = { isOnline }): SavedArea {
        val area = areas.add("Florence", bounds, wishes)
        saver().load(area.id, mayGoOn)
        return areas.find(area.id)!!
    }

    private fun offline() = AreaHttp(http, areas, Clock { 0 }) { isOnline }

    @Test
    fun `without internet, places, texts, cards, pictures and the map come from the saved area`() = runTest {
        val area = save()
        assertEquals(AreaState.Saved, area.state)
        assertEquals(listOf(3, 3, 0), listOf(area.done, area.total, area.missing))
        assertTrue(area.hasMap && area.bytes > 1_000)

        isOnline = false
        val client = WikipediaClient(offline())
        val nearby = NearbyArticles(
            client, MemoryTextStore(), Clock { 0 }, clock, FakeCountrySource("IT"), { false },
            { areas.articlesAt(it.latitude, it.longitude, 1_000.0) },
        ) { settings }.around(flowOf(Position(43.7696, 11.2558, 5.0, 0))).lastOrNull()!!
        assertTrue(nearby.isFromArea)
        assertNull(nearby.problem)
        assertEquals(listOf("Cathedral", "Old Bridge", "Town Hall"), nearby.articles?.map { it.title })
        val bridge = nearby.articles!![1]
        assertEquals("All about Old Bridge.", ArticleTexts(client, MemoryTextStore()) { settings }.of(bridge))
        assertTrue(bridge.key in areas.ready)
        val card = client.card(settings, bridge).lastOrNull()!!
        assertEquals("In short.", card.introduction)
        val images = WebFiles(files, File(root, "cache"), clock, 1_000_000, Dispatchers.Unconfined, areas::answer)
        assertContentEquals(FakeFileSource.PICTURE, images.get(card.imageUrl!!))

        // The map may have become newer in the meantime.
        val tile = Bounds.around(43.7696, 11.2558, 10.0).tiles(14).first()
        assertNotNull(areas.mapPart("https://tiles.openfreemap.org/planet/2026_2_pt/14/${tile.x}/${tile.y}.pbf"))
        assertNotNull(areas.mapPart("https://tiles.openfreemap.org/fonts/Noto Sans Bold/0-255.pbf"))
        assertEquals(0, areas.mapPart("https://tiles.openfreemap.org/fonts/Noto%20Sans%20Bold/2048-2303.pbf")?.size, "names without these letters")
        assertNull(areas.mapPart("https://tiles.openfreemap.org/planet/2026_2_pt/14/1/1.pbf"))
        assertTrue(areas.hasMapAt(43.7696, 11.2558))
        assertNull(areas.articlesAt(47.56, 13.65, 1_000.0), "somewhere else")
    }

    @Test
    fun `an answer of the web comes first, and a server in trouble doesn't hide the saved one`() = runTest {
        save()
        val answers = offline()
        val url = http.requests.last { "explaintext" in it && "exintro" !in it }
        http.otherwise = { HttpAnswer(200, "new") }
        assertEquals("new", answers.get(url).body)
        http.otherwise = { HttpAnswer(503, "") }
        assertTrue("All about" in answers.get(url).body)
        assertEquals(503, answers.get("https://en.wikipedia.org/other").status)
        // Connected, but nothing comes. Then the next ones don't wait for it.
        http.otherwise = { null }
        assertTrue("All about" in answers.get(url).body)
        val asked = http.requests.size
        answers.get(url)
        assertEquals(asked, http.requests.size)
    }

    @Test
    fun `it goes on where it was when the Wi-Fi comes back or the app starts again`() = runTest {
        val area = areas.add("Florence", bounds, AreaWishes())
        assertFalse(saver().load(area.id) { areas.find(area.id)!!.done < 1 })
        assertEquals(AreaState.Loading, areas.find(area.id)?.state)
        val before = http.requests.toList()
        assertTrue(saver().load(area.id) { true })
        val again = http.requests.drop(before.size)
        assertTrue(again.isNotEmpty() && again.none { it in before })
        assertEquals(3, areas.find(area.id)?.done)

        // What another start of the app reads.
        val read = SavedAreas(folder, clock)
        assertEquals(areas.all.value, read.all.value)
        assertEquals(3, read.ready.size)
    }

    @Test
    fun `one place that fails is counted, and an update brings it without losing the others`() = runTest {
        broken += 2
        val area = save()
        assertEquals(1, area.missing)
        assertEquals(AreaState.Saved, area.state)
        assertEquals(setOf("en:1", "en:3"), areas.ready)

        now += 1_000
        broken.clear()
        broken += 1
        areas.update(area.id)
        saver().load(area.id) { true }
        assertEquals(setOf("en:1", "en:2", "en:3"), areas.ready, "the old text is still there")
        assertNotNull(areas.answer(http.requests.first { "pageids=1&" in it && "exintro" !in it }))
        now += 1_000
        broken.clear()
        areas.update(area.id)
        saver().load(area.id) { true }
        assertEquals(3, areas.ready.size)
        assertEquals(0, areas.find(area.id)?.missing)
    }

    @Test
    fun `a stop keeps what is there, and a deleted area leaves nothing and touches no other`() = runTest {
        val first = save()
        now += 1
        val second = areas.add("Florence again", bounds, AreaWishes())
        saver().load(second.id) {
            if (areas.find(second.id)?.done == 1) areas.change(second.id) { copy(state = AreaState.Stopped) }
            true
        }
        assertEquals(AreaState.Stopped, areas.find(second.id)?.state)
        assertEquals(1, areas.find(second.id)?.done)
        areas.delete(first.id)
        assertFalse(File(folder, first.id).exists())
        assertNotNull(areas.answer(LanguageMap.STYLE_ADDRESS))
        areas.delete(second.id)
        assertNull(areas.answer(LanguageMap.STYLE_ADDRESS))
        assertEquals(emptyList(), folder.list()?.toList())
    }

    @Test
    fun `an area goes by itself 30 days after it was saved or updated`() = runTest {
        val day = 24 * 3_600_000L
        val old = save()
        now += 5 * day
        val young = save()
        now = old.savedAtMillis!! + 27 * day
        assertEquals(listOf(old.id), areas.warn().map { it.id })
        assertEquals(emptyList(), areas.warn(), "only once")
        now += 3 * day - 1
        areas.clean(isConnected = true)
        assertEquals(2, areas.all.value.size)
        now += 1
        File(folder, "left over").mkdirs()
        areas.clean(isConnected = false)
        assertEquals(2, areas.all.value.size, "without internet, nothing goes")
        areas.clean(isConnected = true)
        assertEquals(listOf(young.id), areas.all.value.map { it.id })
        assertEquals(listOf(young.id), folder.list()?.toList())
        // An update begins the time anew.
        areas.update(young.id)
        saver().load(young.id) { true }
        now += 31 * day
        areas.clean(isConnected = true)
        assertEquals(1, areas.all.value.size, "never without a warning")
        assertEquals(1, areas.warn().size)
        areas.onVisit(43.7696, 11.2558)
        now += day + 1
        areas.clean(isConnected = true)
        assertEquals(1, areas.all.value.size, "the user is there")
        now += 2 * day
        areas.clean(isConnected = true)
        assertEquals(0, areas.all.value.size)
    }

    @Test
    fun `an old area is loaded again while the user is there, and that costs nothing`() = runTest {
        val area = save(AreaWishes(stories = true))
        val told = extras.told.size
        val day = 24 * 3_600_000L
        now += 31 * day
        assertEquals(emptyList(), areas.due, "nobody is there")
        assertTrue(areas.onVisit(43.7696, 11.2558))
        assertFalse(areas.onVisit(43.7696, 11.2558), "not every step is written down")
        assertEquals(listOf(area.id), areas.due.map { it.id })
        areas.refresh(area.id)
        assertTrue(saver().load(area.id) { true })
        assertEquals(told, extras.told.size)
        assertEquals(emptyList(), areas.due)
        val fresh = areas.find(area.id)!!
        assertEquals(now, fresh.savedAtMillis)
        assertTrue(fresh.isReady && fresh.stories == area.stories && !fresh.isRefresh)
        // Only when the user asks for it, all stories are written anew.
        areas.refresh(area.id, isRewrite = true)
        assertTrue(saver().load(area.id) { true })
        assertEquals(2 * told, extras.told.size)
        assertFalse(areas.find(area.id)!!.isRewrite)
        // Whoever has left doesn't need it.
        now += 33 * day
        assertEquals(emptyList(), areas.due)
    }

    @Test
    fun `another language brings its articles, but no new map, no younger date and no new stories`() = runTest {
        extras.stars = listOf(Article(2, "en", "Old Bridge", 43.7716, 11.2558, "https://en.wikipedia.org/?curid=2", 5, wikidataId = "Q2"))
        val area = save(AreaWishes(stories = true))
        val loaded = files.requests.size
        now += 3_600_000L
        settings = settings.copy(language = "it")
        areas.changeLanguage(area.id)
        assertTrue(saver().load(area.id) { true })
        val now = areas.find(area.id)!!
        assertEquals(listOf<Any?>("it", AreaState.Saved, area.savedAtMillis, 1), listOf(now.language, now.state, now.savedAtMillis, extras.told.size))
        assertEquals(loaded, files.requests.size)
        assertTrue("en:2" in now.stories)
        assertEquals(3, areas.ready.size)
    }

    @Test
    fun `new stories that were interrupted go on with the next one`() = runTest {
        val area = save(AreaWishes(stories = true))
        val count = extras.told.size
        extras.withStory = area.stories
        areas.refresh(area.id, isRewrite = true)
        saver().load(area.id) { extras.told.size <= count }
        assertEquals(count + 1, extras.told.size)
        assertTrue(saver().load(area.id) { true })
        assertEquals(2 * count, extras.told.size)
    }

    @Test
    fun `new stories that the AI has stopped are not paid for twice at the next try`() = runTest {
        val area = save(AreaWishes(stories = true))
        val count = extras.told.size
        extras.withStory = area.stories
        areas.refresh(area.id, isRewrite = true)
        saver().load(area.id) {
            if (extras.told.size > count) extras.aiProblem = AiProblem.LimitReached
            true
        }
        assertEquals(AiProblem.LimitReached, areas.find(area.id)?.storyProblem)
        assertEquals(count + 1, extras.told.size)
        extras.aiProblem = null
        areas.refresh(area.id, isRewrite = true)
        saver().load(area.id) { true }
        assertEquals(2 * count, extras.told.size, "only the rest")
        assertNull(areas.find(area.id)?.storyProblem)
        // The next time, the user wants all of them again.
        areas.refresh(area.id, isRewrite = true)
        saver().load(area.id) { true }
        assertEquals(3 * count, extras.told.size)
    }

    @Test
    fun `an area whose description is broken takes no space for ever`() = runTest {
        val area = save()
        File(folder, area.id).walk().first { it.name == "area.json" }.writeText("{broken")
        val next = SavedAreas(folder, clock)
        assertEquals(emptyList(), next.all.value)
        next.clean(isConnected = false)
        assertFalse(File(folder, area.id).exists())
    }

    @Test
    fun `an area from a backup gets stories only when the user says so again`() = runTest {
        save(AreaWishes(stories = true, hours = true))
        val told = extras.told.size
        val other = SavedAreas(File(root, "other phone"), clock)
        other.takeOver(areas.plans)
        val id = other.all.value.single().id
        other.loadListed(id, withStories = false)
        assertEquals(AreaWishes(stories = false, hours = true) to AreaState.Loading, other.find(id)!!.run { wishes to state })
        AreaSaver(other, http, files, AreaFinder(FakeCountrySource("IT"), clock) { settings }, translator, extras, clock) { settings }.load(id) { true }
        assertEquals(AreaState.Saved, other.find(id)?.state)
        assertEquals(told, extras.told.size)
    }

    @Test
    fun `stories are only written for places with a star, and for another profile from the saved articles`() = runTest {
        extras.stars = listOf(Article(2, "en", "Old Bridge", 43.7716, 11.2558, "", 5), Article(9, "en", "Far away", 47.0, 11.0, "", 5))
        val area = save(AreaWishes(stories = true))
        assertEquals(listOf("All about Old Bridge."), extras.told)
        assertEquals(setOf("en:2"), areas.stories)

        val requests = http.requests.size
        val pictures = files.requests.size
        now += 1_000
        areas.writeStories(area.id)
        assertTrue(saver().load(area.id) { true })
        assertEquals(2, extras.told.size)
        assertEquals(requests to pictures, http.requests.size to files.requests.size, "nothing is downloaded again")
        assertEquals(area.savedAtMillis, areas.find(area.id)?.savedAtMillis)
        assertEquals(AreaState.Saved, areas.find(area.id)?.state)

        extras.aiProblem = AiProblem.LimitReached
        areas.writeStories(area.id)
        saver().load(area.id) { true }
        assertEquals(AiProblem.LimitReached, areas.find(area.id)?.storyProblem)
        assertEquals(AreaState.Saved, areas.find(area.id)?.state)

        // The user has paid for them, so they stay when the area goes.
        areas.delete(area.id)
        assertEquals(setOf("en:2"), SavedAreas(folder, clock).stories)
    }

    @Test
    fun `without a star, the places with the longest articles get a story`() = runTest {
        val area = save(AreaWishes(stories = true))
        // Three places are fewer than ten.
        assertEquals(setOf("en:1", "en:2", "en:3"), area.stories)
        assertEquals("All about Old Bridge.", extras.told.first(), "the longest one comes first")
        assertTrue(area.isReady)
        assertFalse(area.copy(missing = 1).isReady)
        assertFalse(area.copy(hasMap = false).isReady)
    }

    @Test
    fun `a backup knows the areas, and they are loaded again with a tap`() = runTest {
        val area = save()
        val other = SavedAreas(File(root, "other phone"), clock)
        other.takeOver(areas.plans)
        other.takeOver(areas.plans)
        val listed = other.all.value.single()
        assertEquals(listOf(area.name, area.bounds, AreaState.Listed), listOf(listed.name, listed.bounds, listed.state))
        now += 100L * 24 * 3_600_000
        assertEquals(emptyList(), other.warn())
        other.clean(isConnected = true)
        assertEquals(1, other.all.value.size)
        other.update(listed.id)
        assertEquals(AreaState.Loading, other.all.value.single().state)
        assertEquals(1, areas.plans.size)
        areas.takeOver(other.plans)
        assertEquals(1, areas.all.value.size, "the one that is here stays")
    }

    @Test
    fun `opening hours are there without internet, and their failure stops nothing`() = runTest {
        val area = save(AreaWishes(hours = true))
        val article = areas.content(area.id).articles.first()
        isOnline = false
        val hours = OpeningHours(GeoapifyClient(http, CreditMeter(MemoryTextStore(), clock), FakeAllowance(), clock), MemoryTextStore(), clock, inArea = areas::sightOf) { ApiKey.of("not-a-real-key-1234") }
        assertEquals("24/7", assertIs<HoursState.Known>(hours.of(Place(article, 0.0))).hours)

        isOnline = true
        extras.sightsProblem = AiProblem.LimitReached
        now += 1_000
        val second = save(AreaWishes(hours = true))
        assertEquals(AiProblem.LimitReached, second.hoursProblem)
        assertEquals(3, second.done)
    }

    @Test
    fun `the translator gets the languages of the articles, and says which are missing`() = runTest {
        settings = settings.copy(language = "de", wikis = listOf("en"))
        save()
        assertEquals(setOf("en", "de"), translator.loaded)
        translator.loaded.clear()
        translator.gate = CompletableDeferred(false)
        now += 1
        assertEquals(listOf("en"), save().untranslated)
    }

    @Test
    fun `without the usual map or when the map fails, the places are saved anyway`() = runTest {
        val area = areas.add("Florence", bounds, AreaWishes(), isMapWanted = false)
        saver().load(area.id) { true }
        assertFalse(areas.find(area.id)!!.hasMap)
        assertTrue(files.requests.none { "openfreemap" in it.first })
        files.answerFor = { if ("openfreemap" in it) Download(500, ByteArray(0)) else web(it) }
        now += 1
        val second = save()
        assertFalse(second.hasMap)
        assertEquals(3, second.done)
    }

    @Test
    fun `a full phone stops it, and what is there stays`() = runTest {
        val area = areas.add("Florence", bounds, AreaWishes())
        // Nothing more can be written into it.
        File(folder, area.id + "/answers").writeText("in the way")
        assertTrue(saver().load(area.id) { true })
        assertEquals(AreaState.Full, areas.find(area.id)?.state)
    }

    @Test
    fun `when Wikipedia doesn't answer at all, it tries later`() = runTest {
        isOnline = false
        val area = areas.add("Florence", bounds, AreaWishes())
        assertFalse(saver().load(area.id) { true })
        assertEquals(AreaState.Loading, areas.find(area.id)?.state)
    }

    @Test
    fun `asks Wikipedia at most twice in a second`() = runTest {
        save()
        assertTrue(currentTime >= http.requests.size * 500L)
    }

    @Test
    fun `an update that brings no map or no picture keeps the old one`() = runTest {
        val area = save()
        val tile = Bounds.around(43.7696, 11.2558, 10.0).tiles(14).first().run { "https://tiles.openfreemap.org/planet/2026_1_pt/14/$x/$y.pbf" }
        val picture = files.requests.map { it.first }.first { it.endsWith(".jpg") }
        now += 1_000
        files.answerFor = { null }
        areas.refresh(area.id)
        assertTrue(saver().load(area.id) { true })
        assertEquals(AreaState.Saved, areas.find(area.id)?.state)
        assertTrue(areas.hasMapAt(43.7696, 11.2558))
        assertNotNull(areas.mapPart(tile))
        assertNotNull(areas.answer(picture))
    }

    @Test
    fun `an area that is not loaded yet doesn't say that places are there`() = runTest {
        val area = areas.add("Florence", bounds, AreaWishes(hours = true))
        assertNull(areas.articlesAt(43.7696, 11.2558, 1_000.0))
        assertNull(areas.sightsAt(43.7696, 11.2558, 1_000.0))
        saver().load(area.id) { true }
        assertEquals(3, areas.articlesAt(43.7696, 11.2558, 1_000.0)?.size)
        assertEquals(1, areas.sightsAt(43.7696, 11.2558, 1_000.0)?.size)
    }

    @Test
    fun `other names on the map bring their letters, and nothing else is loaded again`() = runTest {
        files.answerFor = { url -> if (url.endsWith(".pbf") && "/fonts/" !in url) Download(200, tileWith("name" to "Firenze", "name:ru" to "Флоренция")) else web(url) }
        val area = save()
        assertEquals(emptyList(), areas.foreign(settings))
        assertEquals(emptyList(), areas.foreign(settings.copy(mapLanguage = null)), "the pictures need no letters")
        settings = settings.copy(mapLanguage = "ru")
        assertEquals(listOf(area.id), areas.foreign(settings).map { it.id })
        val loaded = files.requests.size
        areas.changeLanguage(area.id)
        saver().load(area.id) { true }
        val new = files.requests.drop(loaded).map { it.first }
        assertTrue(new.isNotEmpty() && new.all { "/fonts/" in it && "1024-1279" in it }, "$new")
        assertEquals(emptyList(), areas.foreign(settings))
    }

    @Test
    fun `a translator that never answers doesn't hold up the area`() = runTest {
        settings = settings.copy(language = "de", wikis = listOf("en"))
        translator.gate = CompletableDeferred()
        val area = save()
        assertEquals(AreaState.Saved, area.state)
        assertEquals(listOf("en"), area.untranslated)
    }

    @Test
    fun `an update after a stop is not taken for the work before it`() = runTest {
        val area = save(AreaWishes(stories = true))
        val count = extras.told.size
        now += 1_000
        areas.writeStories(area.id)
        val isDone = saver().load(area.id) {
            if (extras.told.size == count + 1 && areas.find(area.id)!!.storiesOnly) {
                areas.change(area.id) { copy(state = AreaState.Saved, storiesOnly = false) }
                areas.refresh(area.id)
            }
            true
        }
        assertFalse(isDone)
        assertEquals(count + 1, extras.told.size)
        assertEquals(AreaState.Loading, areas.find(area.id)?.state)
        assertTrue(saver().load(area.id) { true })
        assertEquals(now, areas.find(area.id)?.savedAtMillis)
        assertEquals(count + 1, extras.told.size, "an update costs nothing")
    }

    @Test
    fun `an area without a map gets one with an update after the user has chosen another map`() = runTest {
        val area = areas.add("Florence", bounds, AreaWishes(), isMapWanted = false)
        saver().load(area.id) { true }
        now += 1_000
        areas.refresh(area.id)
        saver().load(area.id) { true }
        assertFalse(areas.find(area.id)!!.hasMap)
        areas.refresh(area.id, isMapWanted = true)
        saver().load(area.id) { true }
        assertTrue(areas.find(area.id)!!.run { hasMap && isReady })
    }

    @Test
    fun `one language that fails doesn't hide the others, and the next try asks only that one`() = runTest {
        settings = settings.copy(language = "de")
        var isBusy = true
        http.otherwise = { url -> if ("//it." in url && isBusy) HttpAnswer(200, """{"error":{"code":"cirrussearch-too-busy-error"}}""") else if ("//de." in url) wikipedia(url.replace("//de.", "//en.")) else wikipedia(url) }
        val finder = AreaFinder(FakeCountrySource("IT"), clock) { settings }
        val client = WikipediaClient(http)
        val guess = finder.find(client, bounds, areAllNeeded = false)
        assertEquals(3 to true, guess.spotted.size to guess.isPart)
        val asked = http.requests.size
        assertFailsWith<WikiException> { finder.find(client, bounds) }
        assertEquals(listOf("https://it"), http.requests.drop(asked).map { it.substringBefore('.') }.distinct())
        isBusy = false
        assertFalse(finder.find(client, bounds).isPart)
        // What was just counted is not asked again for saving, but later it is.
        val before = http.requests.size
        finder.find(client, bounds)
        assertEquals(before, http.requests.size)
        now += 11 * 60_000L
        finder.find(client, bounds)
        assertEquals(before + 2, http.requests.size)
    }

    @Test
    fun `a broken server of one language doesn't hide the others, and one that never works doesn't stop saving`() = runTest {
        settings = settings.copy(language = "en")
        var answer = HttpAnswer(503, "")
        http.otherwise = { url -> if ("//it." in url) answer else wikipedia(url) }
        val finder = AreaFinder(FakeCountrySource("IT"), clock) { settings }
        val guess = finder.find(WikipediaClient(http), bounds, areAllNeeded = false)
        assertEquals(3 to true, guess.spotted.size to guess.isPart)
        assertFailsWith<WikiException> { finder.find(WikipediaClient(http), bounds) }
        answer = HttpAnswer(404, "")
        assertEquals(3, finder.find(WikipediaClient(http), bounds).spotted.size)
    }

    @Test
    fun `an answer that breaks off halfway is no answer`() = runTest {
        val first = """{"continue":{"cocontinue":"X"},"query":{"pages":[${page(1)}]}}"""
        http.otherwise = { url -> if ("cocontinue" in url) HttpAnswer(404, "") else HttpAnswer(200, first) }
        val finder = AreaFinder(FakeCountrySource("IT"), clock) { settings }
        assertFailsWith<WikiException> { finder.find(WikipediaClient(http), bounds, areAllNeeded = false) }
        http.otherwise = ::wikipedia
        assertEquals(3, finder.find(WikipediaClient(http), bounds).spotted.size)
    }
}
