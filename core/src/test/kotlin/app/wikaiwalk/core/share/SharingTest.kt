package app.wikaiwalk.core.share

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.map.HeardPlaces
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.places.OwnNames
import app.wikaiwalk.core.places.YourPlaces
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.usage.Budget
import app.wikaiwalk.core.walk.Tour
import app.wikaiwalk.core.walk.Tours
import app.wikaiwalk.core.walk.Way
import app.wikaiwalk.core.wiki.Article
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharingTest {
    private class Phone(val store: TextStore = MemoryTextStore()) {
        val settings = SettingsKeeper(store) { "en" }
        val source = MemoryKeySource()
        val keys = KeyKeeper(store, KeyCipher(source))
        val places = YourPlaces(store, WallClock { 1_000 })
        val heard = HeardPlaces(store)
        val ownNames = OwnNames(store)
        val tours = Tours(store)
        val sharing = Sharing(settings, keys, places, heard, ownNames, tours = tours)

        fun add(profile: Profile) = settings.change { save(profile) }
        fun key(service: AiService, text: String, profile: Long? = null) = assertTrue(keys.save(service.name, profile, ApiKey.of(text)!!))
        fun secret(service: AiService, profile: Long? = null) = keys.key(service.name, profile)?.secret
        val names get() = settings.user.value.profiles.map { it.name }
        val chosen get() = settings.user.value.chosen
    }

    private val global = "not-a-real-key-global"
    private val own = "not-a-real-key-own-one"
    private val password = "Größe1"
    private val phone = Phone().apply {
        add(Profile(name = "Surfer", words = "Talk like a surfer.", language = "de", storySeconds = 60))
        key(AiService.Claude, global)
        key(AiService.Claude, own, chosen.id)
        places.star(place(1), isStarred = true)
    }

    private fun place(id: Long) = YourPlace(Article(id, "en", "Place $id", 1.0, 2.0, "https://x/$id", 1))
    private fun profileIn(text: String, password: String? = null) = assertIs<Shared.Profiles>(assertIs<FileResult.Read>(SharedFile.read(text, password)).content)
    private fun backupIn(text: String) = assertIs<Shared.Everything>(assertIs<FileResult.Read>(SharedFile.read(text, password)).content)

    /** As version 0.48 and older wrote it, with keys. */
    private fun oldFile(password: String): String {
        val plain = Json.encodeToString(Shared.Profiles(listOf(phone.chosen))).dropLast(1) + ""","keys":[{"service":"Claude","profile":null,"secret":"$global"}]}"""
        val zipped = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(plain.encodeToByteArray()) } }.toByteArray()
        return """{"app":"WikAiWalk","version":1,"kind":"profiles","locked":${Json.encodeToString(PasswordCipher.lock(zipped, password, "WikAiWalk 1 profiles"))}}"""
    }

    @Test
    fun `a profile travels, but never a key`() {
        val text = SharedFile.write(listOf(phone.chosen))
        assertFalse("not-a-real-key" in text)
        assertTrue("Talk like a surfer." in text)
        val other = Phone().apply { key(AiService.Claude, "not-a-real-key-of-the-other") }
        other.sharing.import(profileIn(text))
        assertEquals("Talk like a surfer.", other.chosen.words)
        assertEquals(60, other.chosen.storySeconds)
        assertEquals("not-a-real-key-of-the-other", other.secret(AiService.Claude))
        assertEquals(1, other.keys.all().size)
    }

    @Test
    fun `a file with keys from an older version still opens, and its keys are left out`() {
        val text = oldFile(password)
        assertEquals(FileResult.NeedsPassword, SharedFile.read(text))
        assertEquals(FileResult.WrongPassword, SharedFile.read(text, "Größe2"))
        val other = Phone()
        other.sharing.import(profileIn(text, password))
        assertEquals("Surfer", other.chosen.name)
        assertEquals(emptyList(), other.keys.all())
    }

    @Test
    fun `all profiles travel in one file, and only the picked ones are added`() {
        val all = phone.settings.user.value.profiles
        assertEquals("WikAiWalk profiles.json.wikaiw", SharedFile.nameOf(all))
        val content = profileIn(SharedFile.write(all))
        val other = Phone().apply { add(Profile(name = "Surfer")) }
        val before = other.settings.user.value
        // The three that come with the app are on every phone.
        assertEquals(listOf("Surfer"), content.profiles.filterNot(other.sharing::isHere).map { it.name })
        other.sharing.import(content.only(all.takeLast(2).map { it.id }.toSet()))
        assertEquals(before.profiles.map { it.name } + listOf("${all[2].name} (copy)", "Surfer (copy)"), other.names)
        assertEquals(before.chosenId, other.chosen.id, "the guide of now stays")
    }

    @Test
    fun `a finished backup shows nothing, notices every change and is never the same twice`() {
        repeat(200) { phone.places.star(place(it + 10L), isStarred = true) }
        val text = phone.sharing.writeEverything(password, nowMillis = 5_000)
        val outside = Json.parseToJsonElement(text).jsonObject
        assertEquals(setOf("app", "version", "kind", "open", "locked"), outside.keys)
        assertEquals(JsonNull, outside["open"])
        val data = Base64.getDecoder().decode(outside.getValue("locked").jsonObject.getValue("data").jsonPrimitive.content)
        for (hidden in listOf("not-a-real-key", "Surfer", "surfer", "Place", "profiles", "secret", "Claude", password)) {
            assertFalse(hidden in text, hidden)
            assertFalse(hidden in data.toString(Charsets.ISO_8859_1), hidden)
        }
        // Encrypted data doesn't shrink any more. Something readable would.
        val zipped = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(data) } }.size()
        assertTrue(zipped >= data.size, "$zipped of ${data.size}")
        val plain = Json.encodeToString(backupIn(text))
        assertTrue(text.length < plain.length / 3, "compressed: ${text.length} of ${plain.length}")

        val again = phone.sharing.writeEverything(password, nowMillis = 5_000)
        val locked = listOf(text, again).map { Json.parseToJsonElement(it).jsonObject.getValue("locked").jsonObject }
        for (part in listOf("salt", "iv", "data")) assertTrue(locked[0][part] != locked[1][part], part)

        for (place in listOf(0, data.size / 2, data.size - 1)) {
            val changed = data.copyOf().also { it[place] = (it[place].toInt() xor 1).toByte() }
            val file = text.replace(Base64.getEncoder().encodeToString(data), Base64.getEncoder().encodeToString(changed))
            assertTrue(file != text)
            assertEquals(FileResult.WrongPassword, SharedFile.read(file, password))
        }
    }

    @Test
    fun `a small file with a huge content is refused`() {
        val huge = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { zip -> repeat(300) { zip.write(ByteArray(1_000_000) { ' '.code.toByte() }) } }
        }.toByteArray()
        for (content in listOf(huge, "not compressed".encodeToByteArray())) {
            val locked = Json.encodeToString(PasswordCipher.lock(content, password, "WikAiWalk 1 backup"))
            assertEquals(FileResult.Damaged, SharedFile.read("""{"app":"WikAiWalk","version":1,"kind":"backup","locked":$locked}""", password))
        }
    }

    @Test
    fun `the letters of a password count, not how the keyboard writes them`() {
        val text = oldFile("Gr\u00f6\u00dfe1")
        assertIs<FileResult.Read>(SharedFile.read(text, "Gro\u0308\u00dfe1"))
    }

    @Test
    fun `values that somebody has typed into a file can't break the app`() {
        val odd = phone.chosen.copy(speakingSpeed = 0f, storySeconds = 9_999, voicePitch = -90, searchAddress = "javascript:alert(1)")
        val read = profileIn(SharedFile.write(listOf(odd))).profiles.single()
        assertEquals(odd.copy(speakingSpeed = 0.5f, storySeconds = 300, voicePitch = -5, searchAddress = null), read)
    }

    @Test
    fun `damaged, foreign and newer files are told apart`() {
        val open = SharedFile.write(listOf(phone.chosen))
        val locked = oldFile(password)
        for (text in listOf("", "x", "{}", "[]", "null", open.dropLast(20), locked.take(100), open.replace("WikAiWalk", "Other"), open.replace("\"profiles\":[", "\"p\":["))) {
            assertEquals(FileResult.Damaged, SharedFile.read(text, password), text.take(80))
        }
        for (text in listOf(open, locked)) assertEquals(FileResult.TooNew, SharedFile.read(text.replace("\"version\":1", "\"version\":2"), password))
        // A backup can't be passed off as a profile, and a changed letter is noticed.
        assertEquals(FileResult.WrongPassword, SharedFile.read(locked.replace("\"kind\":\"profiles\"", "\"kind\":\"backup\""), password))
        assertEquals(FileResult.WrongPassword, SharedFile.read(locked.replace("\"rounds\":600000", "\"rounds\":2000000000"), password))
    }

    @Test
    fun `a backup brings everything to a new phone`() {
        phone.settings.change { copy(global = global.copy(budgets = mapOf(AiService.Claude to Budget(700)))) }
        val text = phone.sharing.writeEverything(password, nowMillis = 5_000)
        assertFalse("not-a-real-key" in text)
        val other = Phone().apply {
            add(Profile(name = "Gone"))
            key(AiService.Gemini, "not-a-real-key-gemini")
        }
        assertTrue(other.sharing.replaceAll(backupIn(text)))
        assertEquals(phone.settings.user.value, other.settings.user.value)
        assertEquals(phone.places.places.value, other.places.places.value)
        assertEquals(phone.keys.all(), other.keys.all())
        // It is also there after a restart.
        assertEquals(phone.settings.user.value, SettingsKeeper(other.store) { "en" }.user.value)
    }

    @Test
    fun `adding what is missing changes nothing that is there`() {
        val text = phone.sharing.writeEverything(password, nowMillis = 5_000)
        val other = Phone().apply {
            add(Profile(name = "Surfer", words = "Another one."))
            key(AiService.Gemini, "not-a-real-key-gemini")
            places.star(place(2), isStarred = true)
        }
        val before = other.settings.user.value
        assertTrue(other.sharing.addMissing(backupIn(text)))
        val after = other.settings.user.value
        assertEquals(before.global to before.chosenId, after.global to after.chosenId)
        assertEquals(before.profiles, after.profiles.dropLast(1))
        assertEquals("Surfer (copy)", after.profiles.last().name)
        assertEquals(own, other.secret(AiService.Claude, after.profiles.last().id))
        assertEquals(global, other.secret(AiService.Claude))
        assertEquals("not-a-real-key-gemini", other.secret(AiService.Gemini))
        assertEquals(setOf(1L, 2L), other.places.places.value.map { it.article.id }.toSet())
    }

    @Test
    fun `keys that the phone has lost come back when missing things are added`() {
        val content = backupIn(phone.sharing.writeEverything(password, nowMillis = 5_000))
        phone.source.create()
        // The user has pasted one of them again already.
        phone.key(AiService.Claude, "not-a-real-key-newer", phone.chosen.id)
        assertEquals(null, phone.secret(AiService.Claude))
        assertTrue(phone.sharing.addMissing(content))
        assertEquals(global, phone.secret(AiService.Claude))
        assertEquals("not-a-real-key-newer", phone.secret(AiService.Claude, phone.chosen.id))
        assertEquals(AiService.Claude, phone.settings.user.value.global.aiService)
    }

    @Test
    fun `the same backup twice adds nothing`() {
        val content = backupIn(phone.sharing.writeEverything(password, nowMillis = 5_000))
        val before = phone.settings.user.value
        assertTrue(phone.sharing.addMissing(content))
        assertEquals(before, phone.settings.user.value)
        assertEquals(2, phone.keys.all().size)
    }

    @Test
    fun `when the phone can't save the keys, nothing has changed`() {
        val content = backupIn(phone.sharing.writeEverything(password, nowMillis = 5_000))
        val memory = MemoryTextStore()
        val other = Phone(object : TextStore by memory {
            override fun write(name: String, text: String) = name != KeyKeeper.FILE && memory.write(name, text)
        })
        val before = other.settings.user.value
        assertFalse(other.sharing.replaceAll(content))
        assertFalse(other.sharing.addMissing(content))
        assertEquals(before, other.settings.user.value)
        assertEquals(emptyList(), other.places.places.value)
    }

    @Test
    fun `a clone of the app's own profile can be deleted, and keeps its keys apart`() {
        val first = phone.settings.user.value.profiles.first()
        phone.key(AiService.Gemini, "not-a-real-key-gemini", first.id)
        assertTrue(phone.sharing.clone(first))
        val clone = phone.settings.user.value.profiles.last()
        assertEquals("${first.name} (copy)", clone.name)
        assertEquals(first.words, clone.words)
        assertEquals("not-a-real-key-gemini", phone.secret(AiService.Gemini, clone.id))
        phone.settings.change { delete(clone.id) }
        assertFalse(clone.name in phone.names)
        repeat(2) { phone.sharing.clone(phone.chosen) }
        phone.sharing.clone(phone.settings.user.value.profiles.last())
        assertEquals("Surfer", phone.chosen.name)
        assertEquals(listOf("Surfer (copy)", "Surfer (copy 2)", "Surfer (copy 3)"), phone.names.takeLast(3))
    }

    @Test
    fun `the file has a name that every phone can save`() {
        assertEquals("Surfer dude.json.wikaiw", SharedFile.nameOf(listOf(Profile(name = " Surfer/dude "))))
        assertEquals("Profile.json.wikaiw", SharedFile.nameOf(listOf(Profile(name = "../.."))).replace(".. ..", "Profile"))
    }

    @Test
    fun `the pins of heard places come along with their list`() {
        phone.places.onHeard(place(3).article)
        val content = backupIn(phone.sharing.writeEverything(password, nowMillis = 5_000))
        val other = Phone().apply { heard.add(place(4).article) }
        assertTrue(other.sharing.addMissing(content))
        assertEquals(setOf("en:3", "en:4"), other.heard.keys.value)
        assertTrue(other.sharing.replaceAll(content))
        assertEquals(setOf("en:3"), HeardPlaces(other.store).keys.value)
    }

    @Test
    fun `a place heard in two languages has its pin in both after a backup`() {
        val german = Article(7, "de", "Ort 7", 1.0, 2.0, "https://x/de/7", 1, wikidataId = "Q7")
        phone.places.onHeard(german)
        phone.places.onHeard(german.copy(id = 70, language = "en"))
        val content = backupIn(phone.sharing.writeEverything(password, nowMillis = 5_000))
        for (take in listOf(Sharing::replaceAll, Sharing::addMissing)) {
            val other = Phone()
            assertTrue(take(other.sharing, content))
            assertEquals(setOf("de:7", "en:70"), other.heard.keys.value)
        }
    }

    @Test
    fun `a place that is here gets the star or the story that only the backup has`() {
        phone.places.onHeard(place(1).article)
        val content = backupIn(phone.sharing.writeEverything(password, nowMillis = 5_000))
        val other = Phone().apply { places.onHeard(place(1).article.copy(title = "Newer title")) }
        assertTrue(other.sharing.addMissing(content))
        val both = other.places.places.value.single()
        assertEquals("Newer title", both.article.title)
        assertTrue(both.isStarred && both.heardAtMillis != null)

        val starred = Phone().apply { places.star(place(1), isStarred = true) }
        assertTrue(starred.sharing.addMissing(content))
        assertEquals(1_000, starred.places.places.value.single().heardAtMillis)
        assertEquals(setOf("en:1"), starred.heard.keys.value)
    }

    @Test
    fun `a shared profile can't lead the app to another server`() {
        fun languageOf(text: String) = profileIn(SharedFile.write(listOf(phone.chosen.copy(language = text)))).profiles.single().language
        for (odd in listOf("evil.example/x?", "evil.example#", "en.evil", "", "en/", "en\n", "../en", "ü")) assertNull(languageOf(odd), odd)
        for (good in listOf("de", "pt-BR", "zh-min-nan", "be-x-old", "simple", "zh-Hant-TW")) assertEquals(good, languageOf(good))
    }

    @Test
    fun `tours are in a backup only when the user wants it, and those on the phone stay`() {
        val tour = Tour(1, isAutomatic = true, startedAtMillis = 1_000, way = Way(listOf(listOf(Spot(43.3, -1.9), Spot(43.301, -1.9)))), meters = 111.0, steps = 150, stops = listOf(place(1).copy(heardAtMillis = 2_000)))
        phone.tours.put(tour)
        assertTrue(backupIn(phone.sharing.writeEverything(password, 5_000)).tours.isEmpty())
        val content = backupIn(phone.sharing.writeEverything(password, 5_000, hasTours = true))
        assertEquals(listOf(tour), content.tours)
        val other = Phone().apply { tours.put(tour.copy(id = 2, startedAtMillis = 9_000)) }
        assertTrue(other.sharing.addMissing(content))
        assertEquals(listOf(2L, 1L), other.tours.all.value.map { it.id })
        assertTrue(other.sharing.replaceAll(content.copy(tours = emptyList())))
        assertEquals(2, other.tours.all.value.size)
        assertTrue(other.sharing.replaceAll(content))
        assertEquals(listOf(tour), other.tours.all.value)
    }
}
