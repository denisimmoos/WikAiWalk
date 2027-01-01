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
import app.wikaiwalk.core.ai.WayOn
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.settings.storeOfEarlierVersion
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

    private var search: suspend (Article) -> Unit = {}

    private fun TestScope.teller() = StoryTeller(
        ArticleTexts(WikipediaClient(http), store) { Settings() },
        AiStories({ model }, keys, store, settings),
        narrator,
        { currentTime },
        backgroundScope,
        search = { search(it) },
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
    fun `the search runs next to the story, which neither waits for it nor says what it finds`() = runTest {
        addKey()
        http.otherwise = { FakeHttpClient.saved("text-kursaal-en") }
        model.answer("Two cubes of glass.")
        var isFound = false
        search = { delay(5_000); isFound = true }
        val teller = teller()
        teller.tell(kursaal)
        runCurrent()
        assertEquals(StoryState.Speaking(kursaal), teller.state.value)
        assertEquals(listOf("Two cubes of glass."), narrator.played.last().parts.toList())
        assertEquals(0, currentTime)
        delay(5_001)
        assertTrue(isFound)
    }

    @Test
    fun `the guide's story is told instead of the article, and can be told again`() = runTest {
        search = { error("The guide has searched itself.") }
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

    @Test
    fun `after quick taps at two places, the story still goes on after a question`() = runTest {
        addKey()
        val teller = teller()
        for (place in listOf(kursaal, other)) {
            model.answer {
                emit(AiPiece.Text("The first sentence is here. The next one ha"))
                delay(5_000)
                emit(AiPiece.Text("s an end. And a third."))
                emit(AiPiece.Done(Usage(1, 1)))
            }
        }
        http.otherwise = { FakeHttpClient.saved("text-kursaal-en") }
        teller.tell(kursaal)
        testScheduler.advanceTimeBy(1_000)
        teller.tell(other)
        testScheduler.advanceTimeBy(1_000)
        assertEquals(StoryState.Speaking(other), teller.state.value)
        teller.interrupt()
        assertIs<WayOn.GoesOn>(teller.wayOn())
        teller.stop()
    }

    @Test
    fun `a whole story is known only when nothing of it is missing`() = runTest {
        addKey()
        http.otherwise = { FakeHttpClient.saved("text-kursaal-en") }
        val teller = teller()
        model.answer {
            emit(AiPiece.Text("Two cubes of glass. They shine at night."))
            delay(5_000)
            emit(AiPiece.Done(Usage(1, 1)))
        }
        teller.tell(kursaal)
        advanceTimeBy(1_000)
        assertEquals(null, teller.whole.value)
        advanceTimeBy(5_000)
        assertEquals(ToldStory.of(kursaal, "en", teller.parts.value, StoryOrigin.Retold), teller.whole.value)
        model.answer {
            emit(AiPiece.Text("Two cubes of glass. They sh"))
            throw AiException(AiProblem.TooSlow)
        }
        // The first one is saved, and would come again without a question.
        teller.tell(other)
        runCurrent()
        assertTrue(teller.parts.value.isNotEmpty())
        assertEquals(null, teller.whole.value)
        teller.tell(other) { flowOf(StoryPiece.Start("de", false, Profile(2)), StoryPiece.Text("Hallo."), StoryPiece.End(Usage(1, 2))) }
        runCurrent()
        assertEquals(ToldStory.of(other, "de", listOf("Hallo."), StoryOrigin.Guide), teller.whole.value)
        model.answer { throw AiException(AiProblem.TooSlow) }
        teller.tell(other)
        runCurrent()
        assertEquals(ToldStory.of(other, "en", teller.parts.value, StoryOrigin.Plain), teller.whole.value)
        model.answer { throw AiException(AiProblem.TooSlow) }
        translation = ArticleTranslation("en", "de", FakeTranslator("de"))
        teller.tell(other)
        runCurrent()
        assertEquals(ToldStory.of(other, "de", teller.parts.value, StoryOrigin.Plain, isTranslated = true), teller.whole.value)
        teller.stop()
        assertEquals(null, teller.whole.value)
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
        assertEquals(AiState(isRetold = true, profile = settings.user.value.chosen, firstWordsMillis = 2000, usage = Usage(5000, 700), writer = "Claude, fake"), teller.ai.value.copy(manner = null))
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

    @Test
    fun `a pause before the first words counts, and the story begins when the user wants it`() = runTest {
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        addKey()
        repeat(2) {
            model.answer {
                delay(2000)
                emit(AiPiece.Text("Two cubes. "))
                emit(AiPiece.Done(Usage(1, 1)))
            }
        }
        val teller = teller()
        teller.tell(kursaal)
        runCurrent()
        teller.pause()
        assertEquals(StoryState.Paused(kursaal), teller.state.value)
        advanceTimeBy(2001)
        assertEquals(StoryState.Paused(kursaal), teller.state.value)
        teller.resume()
        runCurrent()
        assertEquals(StoryState.Speaking(kursaal), teller.state.value)

        settings.change { choose(3) }
        teller.tell(kursaal)
        teller.pause()
        teller.resume()
        assertEquals(StoryState.Preparing(kursaal), teller.state.value)
        advanceTimeBy(2001)
        assertEquals(StoryState.Speaking(kursaal), teller.state.value, "the next story doesn't wait")
    }

    @Test
    fun `a story that was set aside goes on with the sentence that was cut, without asking the AI again`() = runTest {
        addKey()
        http.otherwise = { FakeHttpClient.saved("text-kursaal-en") }
        val teller = teller()
        model.answer {
            emit(AiPiece.Text("Two cubes of glass stand here. They shine at night. The sea is near them."))
            emit(AiPiece.Done(Usage(1, 1)))
        }
        teller.tell(kursaal)
        runCurrent()
        val before = teller.whole.value
        narrator.progress = 0.7f
        val aside = teller.setAside()!!
        teller.tell(other) { flowOf(StoryPiece.Start("de", false, Profile(2)), StoryPiece.Text("Hallo."), StoryPiece.End(Usage(1, 2))) }
        runCurrent()
        narrator.finish()
        runCurrent()
        assertEquals(null, teller.setAside())
        val asked = model.prompts.size
        teller.goOn(aside)
        runCurrent()
        assertEquals(StoryState.Speaking(kursaal), teller.state.value)
        assertEquals(listOf("They shine at night.", "The sea is near them."), teller.parts.value.drop(teller.part.value))
        assertEquals("en", narrator.played.last().language)
        assertEquals(asked, model.prompts.size)
        assertEquals(before, teller.whole.value)
        assertTrue(teller.ai.value.isRetold)
    }

    @Test
    fun `a story that was set aside before all of it was written begins again`() = runTest {
        addKey()
        http.otherwise = { FakeHttpClient.saved("text-kursaal-en") }
        val teller = teller()
        model.answer {
            emit(AiPiece.Text("The first sentence is here. The next one ha"))
            delay(5_000)
        }
        teller.tell(kursaal)
        advanceTimeBy(1_000)
        val aside = teller.setAside()!!
        teller.stop()
        model.answer {
            emit(AiPiece.Text("All of it."))
            emit(AiPiece.Done(Usage(1, 1)))
        }
        teller.goOn(aside)
        runCurrent()
        assertEquals(listOf("All of it."), teller.parts.value)
        assertEquals(0, teller.part.value)
    }

    @Test
    fun `the guess of what was heard never leaves out the sentence that was cut`() {
        val part = "One is here. Two is here. Three is here."
        assertEquals("" to part, SpeakableText.heard(part, 0f))
        assertEquals("" to part, SpeakableText.heard(part, 0.33f))
        assertEquals("One is here." to "Two is here. Three is here.", SpeakableText.heard(part, 0.5f))
        assertEquals("One is here. Two is here." to "Three is here.", SpeakableText.heard(part, 1f))
        assertEquals("" to "", SpeakableText.heard("", 0.5f))
    }
}
