package app.wikaiwalk.core.voice

import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import java.io.File
import java.nio.file.Files
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class StorySoundTest {
    private val folder = Files.createTempDirectory("sound").toFile()
    private val to = File(folder, "story.wav")
    private val spoken = mutableListOf<Pair<String, String?>>()
    private var answer: suspend (text: String, voice: String?) -> VoiceResult = { _, _ -> VoiceResult.Done }

    /** Each part has as many thousand samples as its first letter says, at 24,000 a second. */
    private var read: (File) -> Sound? = { file -> Sound(ShortArray(file.readText().take(2).trim().toInt() * 1_000) { 1_000 }, 24_000) }

    private val voice = object : Voice {
        override suspend fun options(language: String) = emptyList<VoiceOption>()
        override suspend fun speakToFile(text: String, language: String, file: File, voice: String?): VoiceResult {
            spoken += text to voice
            return answer(text, voice).also { if (it == VoiceResult.Done) file.writeText(text) }
        }
    }
    private val sounds = StorySound(voice, { "google" }, { read(it) }, File(folder, "parts"), EmptyCoroutineContext)
    private val story = ToldStory("en:1", null, "en", listOf("24 a", "12 b"), StoryOrigin.Retold)

    @AfterTest
    fun clean() {
        folder.deleteRecursively()
    }

    @Test
    fun `all parts become one sound of the right length, with a pause between them`() = runTest {
        val parts = mutableListOf<Int>()
        // 1 second, a quarter of a second, and half a second.
        assertEquals(2, sounds.make(story, to) { parts += it })
        val sound = soundOf(to.readBytes())!!
        assertEquals(48_000, sound.samplesPerSecond)
        assertEquals(84_000, sound.samples.size)
        assertEquals(listOf<Short>(1_000, 0, 1_000), listOf(sound.samples[47_000], sound.samples[50_000], sound.samples[70_000]))
        assertEquals(listOf(1, 2), parts)
        assertEquals(listOf<Pair<String, String?>>("24 a" to "google", "12 b" to "google"), spoken)
        assertTrue(File(folder, "parts").list().isNullOrEmpty())
    }

    @Test
    fun `what lies between two samples is a part of each, and a faster sound keeps its length too`() {
        WavWriter(to).use { it.write(Sound(shortArrayOf(0, 100, -100), 24_000)) }
        assertEquals(listOf<Short>(0, 50, 100, 0, -100, -100), soundOf(to.readBytes())!!.samples.toList())
        WavWriter(to).use { it.write(Sound(ShortArray(96_000) { 7 }, 96_000)) }
        assertEquals(48_000, soundOf(to.readBytes())!!.samples.size)
    }

    @Test
    fun `sounds that are there already cost nothing, but are spoken anew when one is gone`() = runTest {
        val ready = story.parts.mapIndexed { index, part -> File(folder, "$index").apply { writeText(part) } }
        assertEquals(2, sounds.make(story, to, ready))
        assertTrue(spoken.isEmpty())
        ready[1].delete()
        read = { file -> if (file.exists()) Sound(ShortArray(24_000), 24_000) else null }
        assertEquals(3, sounds.make(story, to, ready))
        assertEquals(2, spoken.size)
        // Of another number of parts.
        spoken.clear()
        sounds.make(story, to, ready.take(1))
        assertEquals(2, spoken.size)
    }

    @Test
    fun `when the chosen voice fails in the middle, that of the phone tells all of it`() = runTest {
        answer = { text, voice -> if (voice == "google" && text == "12 b") VoiceResult.Failed else VoiceResult.Done }
        assertEquals(2, sounds.make(story, to))
        assertEquals(listOf("google", "google", null, null), spoken.map { it.second })
        assertEquals(84_000, soundOf(to.readBytes())!!.samples.size)
    }

    @Test
    fun `nothing is left when no voice works, no sound can be read, or the user has cancelled`() = runTest {
        answer = { _, _ -> VoiceResult.NoVoice }
        assertNull(sounds.make(story, to))
        assertFalse(to.exists())
        answer = { _, _ -> VoiceResult.Done }
        read = { null }
        assertNull(sounds.make(story, to))
        assertFalse(to.exists())
        answer = { text, _ -> if (text == "12 b") awaitCancellation() else VoiceResult.Done }
        read = { Sound(ShortArray(10), 24_000) }
        val making = launch { sounds.make(story, to) }
        runCurrent()
        assertTrue(to.exists())
        making.cancel()
        runCurrent()
        assertFalse(to.exists())
    }

    @Test
    fun `the last 100 stories are kept, and found in another language too`() {
        val store = MemoryTextStore()
        val stories = ToldStories(store)
        val port = Article(1, "en", "Port", 1.0, 1.0, "https://x/1", 1, wikidataId = "Q1")
        stories.keep(ToldStory.of(port, "de", listOf("Alt."), StoryOrigin.Retold, profile = 1))
        stories.keep(ToldStory.of(port, "de", listOf("Neu."), StoryOrigin.Retold, profile = 1))
        for (id in 2L..100) stories.keep(ToldStory.of(port.copy(id = id, wikidataId = "Q$id"), "de", listOf("$id"), StoryOrigin.Retold, profile = 1))
        val saved = ToldStories(store).all.value
        assertEquals(100, saved.size)
        assertEquals(listOf("Neu."), saved.about(port.copy(id = 700, language = "es"), 1)?.parts)
        assertNull(saved.about(port.copy(id = 700, wikidataId = null), 1))
        stories.keep(ToldStory.of(port.copy(id = 101, wikidataId = null), "de", listOf("101"), StoryOrigin.Retold, profile = 1))
        assertNull(stories.all.value.about(port, 1))
        store.texts[ToldStories.FILE] = "broken"
        assertTrue(ToldStories(store).all.value.isEmpty())
    }

    @Test
    fun `each profile has its own story of a place`() {
        val stories = ToldStories(MemoryTextStore())
        val port = Article(1, "en", "Port", 1.0, 1.0, "https://x/1", 1, wikidataId = "Q1")
        stories.keep(ToldStory.of(port, "en", listOf("One."), StoryOrigin.Retold, profile = 1))
        assertNull(stories.all.value.about(port, 2))
        // The same place in another language, which has another key.
        stories.keep(ToldStory.of(port.copy(id = 5, language = "de"), "de", listOf("Zwei."), StoryOrigin.Retold, profile = 2))
        assertEquals(listOf("Zwei."), stories.all.value.about(port, 2)?.parts)
        assertEquals(listOf("One."), stories.all.value.about(port, 1)?.parts)
        stories.keep(ToldStory.of(port, "en", listOf("Old, from 0.78.0."), StoryOrigin.Retold))
        assertEquals(listOf("One."), stories.all.value.about(port, 1)?.parts)
    }

    @Test
    fun `only a long article is shortened, and its first part stays in any case`() {
        val parts = List(5) { "x".repeat(1_000) }
        assertEquals(2, story.copy(parts = parts, origin = StoryOrigin.Plain).shortened().parts.size)
        assertEquals(5, story.copy(parts = parts).shortened().parts.size)
        assertEquals(1, story.copy(parts = listOf("x".repeat(4_000), "y"), origin = StoryOrigin.Plain).shortened().parts.size)
    }
}
