@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.voice

import app.wikaiwalk.core.ai.AiPiece
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.Exchange
import app.wikaiwalk.core.ai.FakeStoryModel
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.ai.Usage
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.ArticleTexts
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.WikipediaClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class QuestionsTest {
    private val http = FakeHttpClient()
    private val storyNarrator = FakeNarrator()
    private val narrator = FakeNarrator()
    private val kursaal = Article(1, "en", "Kursaal", 0.0, 0.0, "https://x/1", 1)
    private val model = FakeStoryModel()
    private val store = MemoryTextStore()
    private val keys = KeyKeeper(store, KeyCipher(MemoryKeySource()))
    private val settings = SettingsKeeper(store) { "en" }
    private lateinit var teller: StoryTeller
    private lateinit var questions: Questions

    /** A story about the Kursaal is playing. */
    private fun TestScope.start() {
        keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        val stories = AiStories({ model }, keys, store, settings)
        teller = StoryTeller(ArticleTexts(WikipediaClient(http), store) { Settings() }, stories, storyNarrator, { currentTime }, backgroundScope)
        questions = Questions(teller, stories, narrator, backgroundScope)
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        model.answer("Two cubes of glass stand here.")
        teller.tell(kursaal)
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
    }

    @Test
    fun `a question needs no story, and one about another place goes on afterwards`() = runTest {
        start()
        val mill = Article(2, "en", "Mill", 0.0, 0.0, "https://x/2", 1)
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        questions.open(mill)
        runCurrent()
        assertIs<StoryState.Paused>(teller.state.value)
        assertEquals(mill, questions.state.value.article)
        model.answer("A miller.")
        questions.ask("Who lived here?")
        runCurrent()
        assertTrue("Two cubes" !in model.prompts.last().toString(), "the story is about another place")
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
        assertEquals("A miller.", questions.state.value.talk.single().answer)
        teller.stop()
        runCurrent()
        questions.open(mill)
        questions.cancel()
        assertEquals(StoryState.Idle, teller.state.value)
    }

    @Test
    fun `the story waits for the answer and goes on afterwards`() = runTest {
        start()
        model.answer {
            delay(1000)
            emit(AiPiece.Text("Rafael Moneo built it. "))
            emit(AiPiece.Done(Usage(1, 1)))
        }
        questions.ask(" Who built it? ")
        runCurrent()
        assertIs<StoryState.Paused>(teller.state.value)
        assertEquals(AnswerPhase.Thinking, questions.state.value.phase)
        testScheduler.advanceTimeBy(1001)
        runCurrent()
        assertEquals(AnswerPhase.Speaking, questions.state.value.phase)
        assertEquals(listOf("Rafael Moneo built it."), narrator.played.single().parts.toList())
        assertIs<StoryState.Paused>(teller.state.value)
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
        assertEquals(AnswerPhase.None to listOf(Exchange("Who built it?", "Rafael Moneo built it. ")), questions.state.value.let { it.phase to it.talk })
    }

    @Test
    fun `the AI gets the article, the story and the talk so far`() = runTest {
        start()
        model.answer("Moneo.")
        questions.ask("Who built it?")
        runCurrent()
        narrator.finish()
        runCurrent()
        model.answer("In 1999.")
        questions.ask("And when?")
        runCurrent()
        val prompt = model.prompts.last()
        for (part in listOf("Rafael Moneo", "Two cubes of glass stand here.", "I asked: Who built it?\nYou answered: Moneo.")) {
            assertTrue(part in prompt.material, part)
        }
        assertEquals("My question: And when?", prompt.task)
        for (rule in listOf("say so honestly", "Write in English", "60 words at most", "leads back to the story", settings.user.value.chosen.words)) {
            assertTrue(rule in prompt.rules, rule)
        }
        narrator.finish()
        runCurrent()
        storyNarrator.finish()
        runCurrent()
        model.answer("Yes.")
        questions.ask("Is it still open?")
        runCurrent()
        assertTrue("leads back to the story" !in model.prompts.last().rules)
    }

    @Test
    fun `without an answer there is a reason, and the story goes on`() = runTest {
        start()
        model.fail(AiProblem.Unpaid)
        questions.ask("Who built it?")
        runCurrent()
        assertEquals(AiProblem.Unpaid, questions.state.value.problem)
        assertIs<StoryState.Speaking>(teller.state.value)
        assertEquals(emptyList(), narrator.played)
    }

    @Test
    fun `an answer that breaks off is spoken as far as it goes`() = runTest {
        start()
        model.fail(AiProblem.NoConnection, "Moneo built this house. In the ye")
        questions.ask("Who built it?")
        runCurrent()
        assertEquals(listOf("Moneo built this house."), narrator.played.single().parts.toList())
        assertEquals(AiProblem.NoConnection, questions.state.value.problem)
        assertIs<StoryState.Paused>(teller.state.value)
    }

    @Test
    fun `letting the story go on silences the answer, and a paused story stays paused`() = runTest {
        start()
        model.answer("Moneo.")
        questions.ask("Who built it?")
        runCurrent()
        teller.resume()
        runCurrent()
        assertEquals(NarratorState.Idle, narrator.state.value)
        assertEquals(AnswerPhase.None, questions.state.value.phase)
        teller.pause()
        runCurrent()
        model.answer("In 1999.")
        questions.ask("When?")
        runCurrent()
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Paused>(teller.state.value)
    }

    @Test
    fun `speaking a question pauses the story, and giving up lets it go on`() = runTest {
        start()
        questions.listen()
        runCurrent()
        assertIs<StoryState.Paused>(teller.state.value)
        questions.cancel()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
        questions.listen()
        runCurrent()
        model.answer("Moneo.")
        questions.ask("Who built it?")
        runCurrent()
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
    }

    @Test
    fun `the end of the story ends the talk`() = runTest {
        start()
        model.answer("Moneo.")
        questions.ask("Who built it?")
        runCurrent()
        teller.stop()
        runCurrent()
        assertEquals(QuestionState(), questions.state.value)
        assertEquals(NarratorState.Idle, narrator.state.value)
        questions.ask("Hello?")
        assertEquals(2, model.prompts.size)
    }
}
