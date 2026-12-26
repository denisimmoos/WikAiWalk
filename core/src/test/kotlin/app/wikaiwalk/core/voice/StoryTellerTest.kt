@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.voice

import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiPiece
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.FakeStoryModel
import app.wikaiwalk.core.ai.GuideSources
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.ai.StoryPiece
import app.wikaiwalk.core.ai.Usage
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.settings.storeOfEarlierVersion
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.translate.ArticleTranslation
import app.wikaiwalk.core.translate.FakeTranslator
import app.wikaiwalk.core.translate.Translator
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.ArticleTexts
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.WikipediaClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class StoryTellerTest {
    private val http = FakeHttpClient()
    private val narrator = FakeNarrator()
    private val kursaal = Article(1, "en", "Kursaal", 0.0, 0.0, "https://x/1", 1)
    private val other = Article(2, "en", "Other", 0.0, 0.0, "https://x/2", 1)

    private val model = FakeStoryModel()
    private val store = storeOfEarlierVersion()
    private val keys = KeyKeeper(store, KeyCipher(MemoryKeySource()))
    private val settings = SettingsKeeper(store) { "en" }

    private var ending: suspend (Article) -> String? = { null }

    private fun TestScope.teller() = StoryTeller(
        ArticleTexts(WikipediaClient(http), store) { Settings() },
        AiStories({ model }, keys, store, settings),
        narrator,
        { currentTime },
        backgroundScope,
        ending = { ending(it) },
        translation = { translation },
    )

    private var translation: ArticleTranslation? = null

    @Test
    fun `the plain article is read in the language of the user, and nothing of it is left out`() = runTest {
        http.otherwise = { FakeHttpClient.saved("text-kursaal-en") }
        val teller = teller()
        teller.tell(kursaal)
        runCurrent()
        val plain = teller.parts.value
        assertEquals(emptyList(), teller.originals.value)

        val translator = FakeTranslator("de")
        var count = 0
        translation = ArticleTranslation("en", "de", object : Translator by translator {
            override suspend fun translate(text: String, from: String, to: String) =
                if (++count == 3) null else translator.translate(text, from, to)
        })
        teller.tell(kursaal)
        runCurrent()
        val story = narrator.played.last()
        assertEquals("de", story.language)
        assertEquals(plain.mapIndexed { index, part -> if (index == 2) part else "[de] $part" }, teller.parts.value)
        assertEquals(teller.parts.value, story.parts.toList())
        assertEquals(plain, teller.originals.value)
        assertEquals("en", teller.ai.value.translatedFrom)
        assertEquals(StoryState.Speaking(kursaal), teller.state.value)

        // When not even the beginning can be translated, the original is read.
        translator.isBroken = true
        teller.tell(kursaal)
        runCurrent()
        assertEquals("en", narrator.played.last().language)
        assertEquals(plain, teller.parts.value)
        assertEquals(null, teller.ai.value.translatedFrom)
    }

    @Test
    fun `current facts come at the end, and the story never waits for them`() = runTest {
        addKey()
        http.otherwise = { FakeHttpClient.saved("text-kursaal-en") }
        suspend fun told(millis: Long): Pair<Long, List<String>> {
            model.answer("Two cubes of glass.")
            store.texts.remove(AiStories.FILE)
            ending = { delay(millis); "Open until six." }
            val teller = teller()
            val start = currentTime
            teller.tell(kursaal)
            runCurrent()
            assertEquals(StoryState.Speaking(kursaal), teller.state.value)
            assertEquals("Two cubes of glass.", teller.text)
            val parts = narrator.played.last().parts.toList()
            return currentTime - start to parts
        }
        assertEquals(5_000L to listOf("Two cubes of glass.", "Open until six."), told(5_000))
        assertEquals(15_000L to listOf("Two cubes of glass."), told(60_000), "too late")
    }

    @Test
    fun `details are shown in full and never spoken, however the story is cut into pieces`() = runTest {
        addKey()
        http.otherwise = { FakeHttpClient.saved("text-kursaal-en") }
        val story = "It is open every day except Monday. This can be old.\nDETAILS:\n- Tue to Sun, 10:00 to 17:00\n**Entry:** 8 euros"
        for (size in listOf(1, 3, 7, story.length)) {
            store.texts.remove(AiStories.FILE)
            model.answer(*story.chunked(size).toTypedArray())
            val teller = teller()
            // The second time, it is a saved one.
            repeat(2) {
                teller.tell(kursaal)
                runCurrent()
                assertEquals("It is open every day except Monday. This can be old.", narrator.played.last().parts.toList().joinToString(" "), "$size")
                assertEquals(listOf("Tue to Sun, 10:00 to 17:00", "Entry: 8 euros"), teller.ai.value.details)
            }
            teller.stop()
            assertEquals(emptyList(), teller.ai.value.details)
        }
    }

    @Test
    fun `the guide's story is told instead of the article, and can be told again`() = runTest {
        ending = { error("The guide has searched itself.") }
        val teller = teller()
        var asked = 0
        val guide = {
            asked++
            flowOf(StoryPiece.Start("de", false, Profile(2), GuideSources(listOf("https://a.example"))), StoryPiece.Text("Hallo."), StoryPiece.End(Usage(1, 2)))
        }
        teller.tell(kursaal, guide)
        runCurrent()
        assertEquals("Hallo.", teller.text)
        assertEquals("de", narrator.played.last().language)
        assertEquals(listOf("https://a.example"), teller.ai.value.sources?.urls)
        teller.tellAgain()
        runCurrent()
        assertEquals(2, asked)
        // There is no plain article that could be read instead.
        teller.tell(kursaal) { flow { throw AiException(AiProblem.TooSlow) } }
        runCurrent()
        assertEquals(StoryState.Failed(kursaal, StoryProblem.NoAi, emptyList()), teller.state.value)
        assertEquals(AiProblem.TooSlow, teller.ai.value.problem)
        assertTrue(teller.ai.value.isGuide && http.requests.isEmpty())
    }

    private fun addKey() = keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)

    @Test
    fun `tells the whole article`() = runTest {
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        val teller = teller()
        teller.tell(kursaal)
        assertEquals(StoryState.Preparing(kursaal), teller.state.value)
        runCurrent()
        assertEquals(StoryState.Speaking(kursaal), teller.state.value)
        assertTrue(narrator.played.single().parts.toList().sumOf(String::length) > 3000)
        narrator.finish()
        runCurrent()
        assertEquals(StoryState.Finished(kursaal), teller.state.value)
    }

    @Test
    fun `changing the story is never idle in between`() = runTest {
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        val teller = teller()
        val seen = mutableListOf<StoryState>()
        teller.tell(kursaal)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { teller.state.collect { seen += it } }
        runCurrent()
        teller.tell(kursaal)
        runCurrent()
        assertTrue(StoryState.Idle !in seen, "$seen")
    }

    @Test
    fun `no internet and no text`() = runTest {
        repeat(3) { http.add(null) }
        val teller = teller()
        teller.tell(kursaal)
        advanceTimeBy(10_000)
        assertEquals(StoryState.Failed(kursaal, StoryProblem.NoText, emptyList()), teller.state.value)
        assertTrue(narrator.played.isEmpty())
    }

    @Test
    fun `without a voice the text can be read on the screen`() = runTest {
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        val teller = teller()
        teller.tell(kursaal)
        runCurrent()
        narrator.fail(VoiceResult.NoVoice)
        runCurrent()
        val failed = assertIs<StoryState.Failed>(teller.state.value)
        assertEquals(StoryProblem.NoVoice, failed.problem)
        assertTrue(failed.text.first().startsWith("The Kursaal"))
    }

    @Test
    fun `another tap or a stop during the search wins`() = runTest {
        repeat(3) { http.add(null) }
        val teller = teller()
        teller.tell(kursaal)
        advanceTimeBy(1000)
        teller.stop()
        advanceTimeBy(60_000)
        assertEquals(StoryState.Idle, teller.state.value)
        assertTrue(narrator.played.isEmpty())

        http.add(FakeHttpClient.saved("text-kursaal-en")) // not reached, two answers are still prepared
        teller.tell(kursaal)
        teller.tell(other)
        advanceTimeBy(10_000)
        assertEquals(listOf(other), narrator.played.map { it.article })
    }

    @Test
    fun `the AI's story is spoken in the profile's language while it is still being written`() = runTest {
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        addKey()
        settings.change { choose(3) }
        model.answer {
            delay(2000)
            emit(AiPiece.Text("Schaut mal! Zwei gro"))
            delay(1000)
            emit(AiPiece.Text("ße Würfel.\n\nUnd das Meer."))
            emit(AiPiece.Done(Usage(5000, 700)))
        }
        val teller = teller()
        teller.tell(kursaal)
        advanceTimeBy(2001)
        assertEquals(StoryState.Speaking(kursaal), teller.state.value)
        assertEquals("de", narrator.played.single().language)
        advanceTimeBy(1000)
        assertEquals(listOf("Schaut mal!", "Zwei große Würfel.", "Und das Meer."), narrator.played.single().parts.toList())
        assertEquals(AiState(isRetold = true, profile = settings.user.value.chosen, firstWordsMillis = 2000, usage = Usage(5000, 700)), teller.ai.value)
    }

    @Test
    fun `every problem before the first word leads to the plain article, and is news only once`() = runTest {
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        val teller = teller()
        teller.tell(kursaal)
        runCurrent()
        assertEquals(AiProblem.NoKey, teller.ai.value.problem)
        assertTrue(teller.ai.value.isNews)
        teller.tell(kursaal)
        runCurrent()
        assertEquals(AiState(problem = AiProblem.NoKey, isNews = false, firstWordsMillis = 0), teller.ai.value)
        addKey()
        for (problem in AiProblem.entries - setOf(AiProblem.NoKey, AiProblem.KeyLost)) {
            val tries = when (problem) {
                AiProblem.NoConnection -> 2
                AiProblem.ServiceDown -> 3
                else -> 1
            }
            repeat(tries) { model.fail(problem) }
            teller.tell(kursaal)
            runCurrent()
            if (problem == AiProblem.ServiceDown) advanceTimeBy(7001)
            assertEquals(problem, teller.ai.value.problem)
            assertEquals(StoryState.Speaking(kursaal), teller.state.value)
            assertTrue(narrator.played.last().parts.toList().first().startsWith("The Kursaal"))
        }
    }

    @Test
    fun `after a problem, the same AI can be asked again, and its story replaces the plain article`() = runTest {
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        addKey()
        model.fail(AiProblem.TooManyRequests)
        val teller = teller()
        teller.tell(kursaal)
        runCurrent()
        model.fail(AiProblem.TooManyRequests)
        teller.tellAgain()
        runCurrent()
        assertTrue(teller.ai.value.isNews, "a second time, because the user has asked")
        model.answer("Two cubes.")
        teller.tellAgain()
        runCurrent()
        assertEquals("Two cubes.", teller.text)
        assertEquals(null, teller.ai.value.problem)
    }

    @Test
    fun `a story that breaks off ends with a whole sentence and a message`() = runTest {
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        addKey()
        model.fail(AiProblem.NoConnection, "First sentence. Second sentence. Third with", "out an")
        val teller = teller()
        teller.tell(kursaal)
        runCurrent()
        assertEquals(listOf("First sentence. Second sentence."), narrator.played.single().parts.toList())
        narrator.finish()
        runCurrent()
        assertEquals(StoryState.Finished(kursaal), teller.state.value)
        assertEquals(AiProblem.NoConnection, teller.ai.value.problem)
    }

    @Test
    fun `without a voice the whole story appears on the screen`() = runTest {
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        addKey()
        settings.change { choose(3) }
        model.answer {
            emit(AiPiece.Text("Eins ist hier. Zwei"))
            delay(1000)
            emit(AiPiece.Text(" kommt noch."))
            emit(AiPiece.Done(Usage(1, 1)))
        }
        val teller = teller()
        teller.tell(kursaal)
        runCurrent()
        narrator.fail(VoiceResult.NoVoice)
        advanceTimeBy(2000)
        val failed = assertIs<StoryState.Failed>(teller.state.value)
        assertEquals("de", failed.language)
        assertEquals(listOf("Eins ist hier.", "Zwei kommt noch."), failed.text)
    }

    @Test
    fun `stop ends the request`() = runTest {
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        addKey()
        var hasEnded = false
        model.answer {
            try {
                delay(10_000)
            } finally {
                hasEnded = true
            }
        }
        val teller = teller()
        teller.tell(kursaal)
        runCurrent()
        teller.stop()
        runCurrent()
        assertTrue(hasEnded)
        assertEquals(StoryState.Idle, teller.state.value)
    }

    @Test
    fun `the same place sounds different after another profile is chosen`() = runTest {
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        addKey()
        model.answer("Hey dude, great waves here.")
        model.answer("Hallo Kinder, schaut mal hier.")
        val teller = teller()
        teller.tell(kursaal)
        runCurrent()
        settings.change { choose(3) }
        teller.tell(kursaal)
        runCurrent()
        assertEquals(listOf("en", "de"), narrator.played.map { it.language })
        assertEquals(listOf("Hey dude, great waves here."), narrator.played[0].parts.toList())
        assertEquals(listOf("Hallo Kinder, schaut mal hier."), narrator.played[1].parts.toList())
        assertEquals("Mit Kindern", teller.ai.value.profile?.name)
        assertTrue("surfing" in model.prompts[0].rules && "Kinder" in model.prompts[1].rules)
    }

    @Test
    fun `the user can prefer silence, which always says why`() = runTest {
        addKey()
        val teller = StoryTeller(
            ArticleTexts(WikipediaClient(http), store) { Settings() },
            AiStories({ model }, keys, store, settings),
            narrator,
            { currentTime },
            backgroundScope,
            readsPlainArticle = { false },
        )
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        repeat(2) {
            model.fail(AiProblem.Unpaid)
            teller.tell(kursaal)
            runCurrent()
            assertEquals(StoryState.Failed(kursaal, StoryProblem.NoAi, emptyList()), teller.state.value)
            assertEquals(AiProblem.Unpaid to true, teller.ai.value.let { it.problem to it.isNews })
        }
        assertEquals(emptyList(), narrator.played)
    }
}
