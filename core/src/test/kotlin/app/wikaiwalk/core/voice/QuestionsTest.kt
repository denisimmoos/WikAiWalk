@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.voice

import app.wikaiwalk.core.ai.AiException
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
import app.wikaiwalk.core.ai.WayBack
import app.wikaiwalk.core.search.QuestionSearch
import app.wikaiwalk.core.search.WebFacts
import app.wikaiwalk.core.search.WebPage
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

    private class FakeSearch(var pages: List<WebPage>, val failure: AiException? = null) : QuestionSearch {
        override var isReady = true
        val asked = mutableListOf<String>()
        override suspend fun search(article: Article, words: String): WebFacts.Pages {
            asked += words
            delay(3000)
            return WebFacts.Pages("Town", pages, 5, failure, AiService.Tavily)
        }
    }

    private val search = FakeSearch(listOf(WebPage("Parking", "https://parking.example/kursaal", "The garage costs 2 euros.")))

    /** A story about the Kursaal is playing. */
    private fun TestScope.start() {
        keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        val stories = AiStories({ model }, keys, store, settings)
        teller = StoryTeller(ArticleTexts(WikipediaClient(http), store) { Settings() }, stories, storyNarrator, { currentTime }, backgroundScope)
        questions = Questions(teller, stories, narrator, backgroundScope, search = search)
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
        assertTrue("your story about another place, \"Kursaal\"" in model.prompts.last().rules)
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
        assertEquals(AnswerPhase.None to listOf(Exchange("Who built it?", "Rafael Moneo built it. ", writer = "Claude, fake")), questions.state.value.let { it.phase to it.talk })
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
        for (rule in listOf("Use only facts from the article", "Write in English", "60 words at most", "last sentence of your story", settings.user.value.chosen.words)) {
            assertTrue(rule in prompt.rules, rule)
        }
        narrator.finish()
        runCurrent()
        storyNarrator.finish()
        runCurrent()
        model.answer("Yes.")
        questions.ask("Is it still open?")
        runCurrent()
        assertTrue("interrupted" !in model.prompts.last().rules)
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
    fun `what the article doesn't say is searched on the internet`() = runTest {
        start()
        model.answer("I will look on ", "the internet.\nSEA", "RCH: Kursaal parking price")
        model.answer("parking.example says 2 euros.")
        questions.ask("What does parking cost?")
        runCurrent()
        // The user hears at once that a search is running.
        assertTrue(questions.state.value.isSearching)
        assertEquals("I will look on the internet.", questions.state.value.talk.single().answer.trim())
        assertEquals(AnswerPhase.Speaking, questions.state.value.phase)
        assertTrue("SEARCH:" in model.prompts.last().rules)
        testScheduler.advanceTimeBy(3001)
        runCurrent()
        assertEquals(listOf("Kursaal parking price"), search.asked)
        val prompt = model.prompts.last()
        assertTrue("https://parking.example/kursaal\nParking\nThe garage costs 2 euros." in prompt.material)
        assertTrue("SEARCH:" !in prompt.rules, "one search is enough")
        assertEquals(listOf("I will look on the internet.", "parking.example says 2 euros."), narrator.played.single().parts.toList())
        val state = questions.state.value
        assertEquals(false, state.isSearching)
        assertEquals(
            listOf(Exchange("What does parking cost?", "I will look on the internet.\n\nparking.example says 2 euros.", listOf("https://parking.example/kursaal"), 5, "Claude, fake")),
            state.talk,
        )
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
    }

    @Test
    fun `an answer from the article searches nothing`() = runTest {
        start()
        model.answer("Moneo.")
        questions.ask("Who built it?")
        runCurrent()
        assertEquals(emptyList(), search.asked)
        assertEquals(false, questions.state.value.isSearchMissing)
    }

    @Test
    fun `without a key for the search, the answer comes with a hint`() = runTest {
        start()
        search.isReady = false
        model.answer("The article does not say it.\nSEARCH:")
        questions.ask("What does parking cost?")
        runCurrent()
        assertTrue("say so" in model.prompts.last().rules)
        assertEquals(listOf("The article does not say it."), narrator.played.single().parts.toList())
        assertTrue(questions.state.value.isSearchMissing)
        assertEquals(emptyList(), search.asked)
    }

    @Test
    fun `a search that fails has a reason, and the AI still says something`() = runTest {
        val failing = FakeSearch(emptyList(), AiException(AiProblem.LimitReached))
        start()
        questions = Questions(teller, AiStories({ model }, keys, store, settings), narrator, backgroundScope, search = failing)
        runCurrent()
        model.answer("SEARCH:")
        model.answer("I could not find it.")
        questions.ask("What does parking cost?")
        runCurrent()
        assertEquals(AnswerPhase.Thinking, questions.state.value.phase)
        testScheduler.advanceTimeBy(3001)
        runCurrent()
        assertEquals(listOf("What does parking cost?"), failing.asked)
        assertEquals(SearchFailure(AiProblem.LimitReached, null, AiService.Tavily), questions.state.value.searchFailure)
        assertEquals(listOf("I could not find it."), narrator.played.single().parts.toList())
    }

    @Test
    fun `stopping during a search ends everything`() = runTest {
        start()
        model.answer("SEARCH: parking")
        questions.ask("What does parking cost?")
        runCurrent()
        questions.cancel()
        testScheduler.advanceTimeBy(5000)
        runCurrent()
        assertEquals(AnswerPhase.None to false, questions.state.value.let { it.phase to it.isSearching })
        assertEquals(2, model.prompts.size)
        assertIs<StoryState.Speaking>(teller.state.value)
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

    @Test
    fun `a question while the story is still being written is answered first, and then the story begins`() = runTest {
        start()
        val mill = Article(2, "en", "Mill", 0.0, 0.0, "https://x/2", 1)
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        model.answer {
            delay(4000)
            emit(AiPiece.Text("An old mill stands here. "))
            emit(AiPiece.Done(Usage(1, 1)))
        }
        teller.tell(mill)
        runCurrent()
        assertIs<StoryState.Preparing>(teller.state.value)
        model.answer("A miller lived here.")
        questions.ask("Who lived here?")
        runCurrent()
        assertIs<StoryState.Paused>(teller.state.value)
        assertEquals(AnswerPhase.Speaking, questions.state.value.phase)
        testScheduler.advanceTimeBy(5000)
        runCurrent()
        assertIs<StoryState.Paused>(teller.state.value, "the story is ready, but the answer isn't over")
        assertEquals(AnswerPhase.Speaking, questions.state.value.phase)
        narrator.finish()
        runCurrent()
        assertEquals(StoryState.Speaking(mill), teller.state.value)
    }

    /** The story from [start], with other words. */
    private fun TestScope.startWith(story: String) {
        start()
        settings.change { choose(3) }
        model.answer(story)
        teller.tell(kursaal)
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
    }

    @Test
    fun `the guide leads back to the sentence that was cut, each time in another way`() = runTest {
        startWith("Two cubes of glass stand here. They shine at night. The sea is behind them.")
        storyNarrator.sentence = 1
        val ways = (1..6).map {
            model.answer("Moneo. Where was I?")
            questions.ask("Who built it?")
            runCurrent()
            narrator.finish()
            runCurrent()
            assertIs<StoryState.Speaking>(teller.state.value)
            val prompt = model.prompts.last()
            assertTrue("<interrupted_sentence>\nThey shine at night.\n</interrupted_sentence>" in prompt.material)
            WayBack.entries.single { way -> way.text in prompt.rules }
        }
        assertTrue(ways.zipWithNext().none { (one, next) -> one == next }, "$ways")
    }

    @Test
    fun `cut in the last sentence, the guide finishes it, and leaves out a goodbye`() = runTest {
        startWith("Two cubes of glass stand here. They shine at night.")
        storyNarrator.part.value = 1
        model.answer("Moneo. Let me finish my last thought.")
        questions.ask("Who built it?")
        runCurrent()
        assertTrue("last sentence of your story" in model.prompts.last().rules && "THE-END:" in model.prompts.last().rules)
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)

        model.answer("In 1999. Enjoy your walk!\nTHE-END:")
        questions.ask("When?")
        runCurrent()
        assertEquals("In 1999. Enjoy your walk!", questions.state.value.talk.last().answer.trim())
        assertIs<StoryState.Paused>(teller.state.value)
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Finished>(teller.state.value)
        assertEquals(listOf("In 1999. Enjoy your walk!"), narrator.played.last().parts.toList())

        // After the end there is nothing to go back to.
        model.answer("Yes.")
        questions.ask("Is it still open?")
        runCurrent()
        assertTrue("interrupted" !in model.prompts.last().toString())
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Finished>(teller.state.value)
    }

    @Test
    fun `an answer that fails never ends the story`() = runTest {
        startWith("Two cubes of glass stand here. They shine at night.")
        storyNarrator.part.value = 1
        model.fail(AiProblem.NoConnection, "In 1999.\nTHE-END:")
        questions.ask("When?")
        runCurrent()
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
    }

    @Test
    fun `a story that is still being written has no last sentence`() = runTest {
        start()
        settings.change { choose(3) }
        model.answer {
            emit(AiPiece.Text("Two cubes of glass stand here. They"))
            delay(9000)
            emit(AiPiece.Text(" shine at night."))
            emit(AiPiece.Done(Usage(1, 1)))
        }
        teller.tell(kursaal)
        runCurrent()
        model.answer("Moneo.")
        questions.ask("Who built it?")
        runCurrent()
        assertTrue("last sentence" !in model.prompts.last().rules)
    }
}
