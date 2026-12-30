package app.wikaiwalk.core.storage

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.CostMeter
import app.wikaiwalk.core.ai.FakeNetworkSource
import app.wikaiwalk.core.ai.FakeStoryModel
import app.wikaiwalk.core.ai.GuardedStoryModel
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.ai.Prompt
import app.wikaiwalk.core.ai.PromptKind
import app.wikaiwalk.core.map.HeardPlaces
import app.wikaiwalk.core.photo.FakePhotoGallery
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.photo.SoundFiles
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.places.OwnNames
import app.wikaiwalk.core.places.YourPlaces
import app.wikaiwalk.core.search.DeepSeekSearch
import app.wikaiwalk.core.search.SearchMeter
import app.wikaiwalk.core.search.TavilyClient
import app.wikaiwalk.core.settings.GuidedStart
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.share.BackupProblem
import app.wikaiwalk.core.share.Backups
import app.wikaiwalk.core.share.FakeBackupFolder
import app.wikaiwalk.core.share.PhotoBackup
import app.wikaiwalk.core.share.Sharing
import app.wikaiwalk.core.sights.CreditMeter
import app.wikaiwalk.core.sights.GeoapifyClient
import app.wikaiwalk.core.usage.AiMeters
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.voice.CharacterMeter
import app.wikaiwalk.core.voice.GoogleVoice
import app.wikaiwalk.core.weather.OpenWeatherClient
import app.wikaiwalk.core.weather.WeatherMeter
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import java.nio.file.Files
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

class SafeStoreTest {
    private val disk = MemoryTextStore()
    private val clock = WallClock { 1_800_000_000_000 }
    private val source = MemoryKeySource()
    private val claude = AiService.Claude.name
    private val key = ApiKey.of("not-a-real-key-1234")!!
    private val mill = YourPlace(Article(9, "en", "Old mill", 43.3, -1.9, "https://x/9", 1))

    /** The app after a start. */
    private inner class Start {
        val store = SafeStore(disk)
        val settings = SettingsKeeper(store) { "en" }
        val keys = KeyKeeper(store, KeyCipher(source))
        val places = YourPlaces(store, clock)
        val photos = Photos(store)
        val heard = HeardPlaces(store)
    }

    private fun walk() = Start().run {
        settings.change { save(Profile(Profile.NEW, "Mine")) }
        keys.save(claude, null, key)
        places.star(mill, isStarred = true)
        heard.add(mill.article)
        photos.add(listOf(NewPhoto("a", 1, isOwn = true)), mill)
    }

    @Test
    fun `no failed read leads to an overwritten file of the user`() {
        walk()
        val before = disk.texts.toMap()
        disk.unreadable = before.keys
        Start().run {
            assertEquals(StoreProblem.Unreadable, store.problem.value)
            // Also when the storage works again right after it.
            disk.unreadable = emptySet()
            settings.change { copy(global = global.copy(showsSmallSights = !global.showsSmallSights)) }
            places.star(mill.copy(article = mill.article.copy(id = 10)), isStarred = true)
            heard.add(mill.article.copy(id = 10))
            photos.add(listOf(NewPhoto("b", 2, isOwn = true)), null)
            assertEquals(StoreProblem.Unreadable, store.problem.value)
        }
        assertEquals(before, disk.texts - SafeStore.FILE)
        Start().run {
            assertEquals("Mine", settings.user.value.profiles.last().name)
            assertEquals(key.secret, keys.key(claude, null)?.secret)
            assertEquals(1 to 1, places.places.value.size to photos.all.value.size)
            assertEquals(null, store.problem.value)
        }
    }

    @Test
    fun `saving one key never removes the others when they can't be read`() {
        walk()
        disk.unreadable = setOf(KeyKeeper.FILE)
        val start = Start()
        assertFalse(start.keys.save(AiService.Tavily.name, null, key))
        disk.unreadable = emptySet()
        assertNotNull(Start().keys.key(claude, null))
    }

    @Test
    fun `what can't be read at two starts is kept under another name, and the app can save again`() {
        walk()
        disk.unreadable = setOf(Photos.FILE)
        val photos = disk.texts[Photos.FILE]
        Start()
        assertEquals(photos, disk.texts[Photos.FILE])
        Start().run {
            assertEquals(StoreProblem.BegunAnew, store.problem.value)
            this.photos.add(listOf(NewPhoto("b", 2, isOwn = true)), null)
        }
        assertEquals(photos, disk.texts[Photos.BROKEN_FILE])
        Start().run {
            assertEquals(listOf("b"), this.photos.all.value.map { it.address })
            assertEquals(null, store.problem.value)
        }
    }

    @Test
    fun `a good start in between makes it bad luck again`() {
        walk()
        for (start in 1..3) {
            disk.unreadable = setOf(Photos.FILE)
            assertEquals(StoreProblem.Unreadable, Start().store.problem.value)
            disk.unreadable = emptySet()
            assertEquals(1, Start().photos.all.value.size)
        }
    }

    @Test
    fun `a first start without any file has no problem, and an unreadable file is no first start`() {
        val store = SafeStore(disk)
        assertNotNull(GuidedStart(store).state.value.step)
        assertNull(store.problem.value)
        disk.texts.clear()
        walk()
        disk.unreadable = setOf(SettingsKeeper.FILE)
        assertNull(GuidedStart(SafeStore(disk)).state.value.step)
    }

    @Test
    fun `no backup is made of only a part of the data`() {
        walk()
        fun backups(start: Start) = Backups(
            start.store, KeyCipher(source), Sharing(start.settings, start.keys, start.places, start.heard, OwnNames(start.store)),
            PhotoBackup(start.store, start.photos, FakePhotoGallery(), SoundFiles(Files.createTempDirectory("sounds").toFile())), clock, isComplete = { !start.store.isIncomplete },
        ) { folder }
        backups(Start()).run {
            setPassword("walk2026")
            change { copy(folder = "x") }
            assertNull(backUp(isDaily = true))
        }
        for (file in listOf(KeyKeeper.FILE, Photos.FILE)) {
            disk.unreadable = setOf(file)
            assertEquals(BackupProblem.NotComplete, backups(Start()).backUp(isDaily = true))
            disk.unreadable = emptySet()
        }
        assertEquals(1, folder.files.size)
    }

    private val folder = FakeBackupFolder()

    @Test
    fun `on a full phone the changes wait with a message, and are saved when there is room`() {
        val start = Start()
        disk.isFull = true
        start.settings.change { save(Profile(Profile.NEW, "Mine")) }
        assertEquals(StoreProblem.Full, start.store.problem.value)
        assertEquals("Mine", SettingsKeeper(start.store) { "en" }.user.value.profiles.last().name)
        disk.isFull = false
        start.store.flush()
        assertNull(start.store.problem.value)
        assertEquals("Mine", Start().settings.user.value.profiles.last().name)
    }

    @Test
    fun `quick changes are written once, and end in the last one`() {
        val work = mutableListOf<() -> Unit>()
        var written = 0
        val counting = object : TextStore by disk {
            override fun write(name: String, text: String) = disk.write(name, text).also { written++ }
        }
        val store = SafeStore(counting) { work += it }
        val settings = SettingsKeeper(store) { "en" }
        repeat(20) { step -> settings.change { save(profiles.first().copy(name = "Step $step")) } }
        assertEquals(0, written)
        work.forEach { it() }
        assertEquals(1, written)
        assertEquals("Step 19", Start().settings.user.value.profiles.first().name)
    }

    @Test
    fun `a full phone is never called a reached budget, by none of the six services`() = runTest {
        disk.isFull = true
        val http = FakeHttpClient()
        val allowance = FakeAllowance()
        val prompt = Prompt("r", "m", "t", PromptKind.Story)
        val google = GoogleVoice(http, CharacterMeter(disk, clock), allowance, { 0 }) { key }
        val asked = listOf<suspend () -> Unit>(
            { GuardedStoryModel(FakeStoryModel(), AiMeters(disk, clock, AiService.Claude), FakeNetworkSource(), allowance) { true }.write(prompt, key).toList() },
            { GeoapifyClient(http, CreditMeter(disk, clock), allowance, clock).nearby(43.3, -1.9, key) },
            { TavilyClient(http, SearchMeter(disk, clock), allowance).search("x", null, key) },
            { DeepSeekSearch(http, CostMeter(disk, clock, AiService.DeepSeek), allowance).search("x", null, key) },
            { OpenWeatherClient(http, WeatherMeter(disk, clock), allowance).now(43.3, -1.9, key) },
            { google.test(key)?.let { throw it } },
        )
        for (ask in asked) assertEquals(AiProblem.NotCounted, assertFailsWith<AiException> { ask() }.problem)
        google.speakToFile("Hi", File("x"), "en-US-Chirp3-HD-Kore")
        assertEquals(AiProblem.NotCounted, google.failure.value?.problem)
        assertEquals(emptyList(), allowance.alerts)
        assertTrue(http.requests.isEmpty())
    }

    @Test
    fun `a count that can't be read once goes on afterwards, and does not begin again`() {
        val meter = CostMeter(disk, clock, AiService.Claude)
        assertEquals(Take.Taken, meter.take(100, 1_000))
        disk.unreadable = setOf(CostMeter.FILE)
        assertEquals(Take.NotSaved, meter.take(1, 1_000))
        disk.unreadable = emptySet()
        assertEquals(Take.Taken, meter.take(1, 1_000))
        assertEquals(101, meter.used.value)
        // For good, it is like a broken one.
        disk.unreadable = setOf(CostMeter.FILE)
        repeat(4) { assertEquals(Take.NotSaved, meter.take(1, 1_000)) }
    }

    @Test
    fun `the user's own names are never overwritten when they can't be read`() {
        OwnNames(Start().store).give(mill.article, "The new mill")
        val before = disk.texts[OwnNames.FILE]
        assertNotNull(before)
        disk.unreadable = setOf(OwnNames.FILE)
        val start = Start()
        val names = OwnNames(start.store)
        assertEquals(StoreProblem.Unreadable, start.store.problem.value)
        assertTrue(start.store.isIncomplete, "no backup without them")
        disk.unreadable = emptySet()
        names.give(mill.article.copy(id = 10), "Another one")
        assertEquals(before, disk.texts[OwnNames.FILE])
    }
}
