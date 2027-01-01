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
import app.wikaiwalk.core.ai.Moment
import app.wikaiwalk.core.ai.ReadArticle
import app.wikaiwalk.core.ai.Usage
import app.wikaiwalk.core.ai.WayBack
import app.wikaiwalk.core.search.QuestionSearch
import app.wikaiwalk.core.search.WebFacts
import app.wikaiwalk.core.search.WebPage
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.walk.GuideWords
import app.wikaiwalk.core.walk.TourPhase
import app.wikaiwalk.core.walk.WordsBack
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.ArticleSearch
import app.wikaiwalk.core.wiki.ArticleTexts
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.FoundArticle
import app.wikaiwalk.core.wiki.FoundArticles
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuestionsTest {
    private val http = FakeHttpClient()
    private val storyNarrator = FakeNarrator()
    private val narrator = FakeNarrator()
    private val kursaal = Article(1, "en", "Kursaal", 0.0, 0.0, "https://x/1", 1)
    private val architect = Article(7, "en", "Rafael Moneo", 0.0, 0.0, "https://x/moneo", 1)
    private val topicNarrator = FakeNarrator()
    private var link: String? = null
    private val linked = mutableListOf<Pair<String, String>>()
    private val words = object : WordsBack {
        override suspend fun prepare() = Unit
        override fun back(isOnTour: Boolean) = GuideWords.Words(if (isOnTour) "Back to the tour." else "Where were we?", "en", canBeSaid = true)
        override fun begin() = GuideWords.Words("Then let's begin.", "en", canBeSaid = true)
        override fun noStory(button: String) = GuideWords.Words("Tap $button.", "en", canBeSaid = true)
        override fun noQuestion() = GuideWords.Words("Take your time.", "en", canBeSaid = true)
        override suspend fun link(place: String, heard: String): GuideWords.Words? {
            linked += place to heard
            return link?.let { GuideWords.Words(it, "en", canBeSaid = true) }
        }
    }
    private var tour = TourPhase.Off
    private val isOpen = MutableStateFlow(false)
    private var waits = AskWaits()
    private val model = FakeStoryModel()
    private val store = MemoryTextStore()
    private val keys = KeyKeeper(store, KeyCipher(MemoryKeySource()))
    private val settings = SettingsKeeper(store) { "en" }
    private lateinit var teller: StoryTeller
    private lateinit var questions: Questions

    private class FakeSearch(var pages: List<WebPage>, val failure: AiException? = null) : QuestionSearch {
        override var isReady = true
        val asked = mutableListOf<String>()
        val about = mutableListOf<String>()
        override suspend fun search(article: Article, words: String): WebFacts.Pages {
            asked += words
            about += article.title
            delay(3000)
            return WebFacts.Pages("Town", pages, 5, failure, AiService.Tavily)
        }
    }

    private val search = FakeSearch(listOf(WebPage("Parking", "https://parking.example/kursaal", "The garage costs 2 euros.")))

    private class FakeArticles(var found: FoundArticles) : ArticleSearch {
        val asked = mutableListOf<String>()
        override suspend fun search(article: Article, words: String): FoundArticles {
            asked += words
            delay(2000)
            return found
        }
    }

    private val moneo = FakeArticles(FoundArticles(listOf(FoundArticle("Rafael Moneo", "https://x/moneo", "He was born in Tudela.", architect))))

    /** A story about the Kursaal is playing. */
    private fun TestScope.start(more: ArticleSearch? = null, scope: CoroutineScope = backgroundScope) {
        keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        val stories = AiStories({ model }, keys, store, settings, today = { LocalDate.of(2026, 12, 30) })
        teller = StoryTeller(ArticleTexts(WikipediaClient(http), store) { Settings() }, stories, storyNarrator, { currentTime }, scope)
        questions = Questions(teller, stories, narrator, scope, search = search, more = more, wordsBack = words, tour = { tour }, isOpen = isOpen, waits = { waits }) { story ->
            StoryTeller(ArticleTexts(WikipediaClient(http), store) { Settings() }, stories, topicNarrator, { currentTime }, scope, ready = story)
        }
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
    fun `the talk about a place is over for good as soon as another one is shown`() = runTest {
        start(moneo)
        model.answer("I look.\nWIKIPEDIA: Rafael Moneo")
        model.answer("In Tudela.")
        questions.ask("Where was the architect born?")
        testScheduler.advanceTimeBy(5000)
        runCurrent()
        narrator.finish()
        runCurrent()
        questions.show(kursaal)
        assertEquals(1, questions.state.value.talk.single().articles.size)
        val mill = Article(2, "en", "Mill", 0.0, 0.0, "https://x/2", 1)
        questions.show(mill)
        assertEquals(emptyList(), questions.state.value.talk)
        assertIs<StoryState.Speaking>(teller.state.value)
        questions.show(kursaal)
        questions.open(kursaal)
        assertEquals(emptyList(), questions.state.value.talk, "also after coming back")
        // While the AI still thinks.
        model.answer { delay(9000) }
        questions.ask("Who built it?")
        runCurrent()
        questions.show(null)
        testScheduler.advanceTimeBy(10_000)
        runCurrent()
        assertEquals(emptyList(), questions.state.value.talk)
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
        assertEquals(AnswerPhase.None to listOf(Exchange("Who built it?", "Rafael Moneo built it. ", writer = "Claude, fake")), questions.state.value.let { it.phase to it.talk.map { one -> one.copy(manner = null) } })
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
        for (rule in listOf("Use only facts from the article", "Write in English", "60 words at most", "up to 200 words", "last sentence of your story", settings.user.value.chosen.words)) {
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
        assertEquals("Where were we?", questions.state.value.says)
        assertIs<StoryState.Paused>(teller.state.value)
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
        // The user can still read it.
        assertEquals(AiProblem.Unpaid, questions.state.value.problem)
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
            state.talk.map { it.copy(manner = null) },
        )
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
    }

    /** Seen on a phone: half an answer first, and after the reading the same once more. */
    @Test
    fun `after a search the AI knows what it has already said`() = runTest {
        start(moneo)
        model.answer("WIKIPEDIA: Rafael Moneo\nThe architect was Moneo.")
        model.answer("SEARCH: Moneo birthplace\nI look on the internet.")
        model.answer("In Tudela.")
        questions.ask("Who was the architect, and where was he born?")
        testScheduler.advanceTimeBy(5001)
        runCurrent()
        val prompts = model.prompts.takeLast(3)
        assertTrue(prompts.take(2).none { "already_said" in it.rules + it.material }, "nothing was said so soon")
        assertTrue("<already_said>\nThe architect was Moneo.\n</already_said>" in prompts[2].material)
        assertTrue("Do not say any of it again" in prompts[2].rules)
        assertEquals(listOf("The architect was Moneo.", "In Tudela."), narrator.played.single().parts.toList())
        assertEquals("The architect was Moneo.\n\nIn Tudela.", questions.state.value.talk.single().answer)
    }

    @Test
    fun `what the article doesn't say is read in another article, before the internet`() = runTest {
        start(moneo)
        model.answer("I will look it up.\nWIKIPEDIA: Rafael Moneo")
        model.answer("The article about Moneo says Tudela.")
        questions.ask("Where was the architect born?")
        runCurrent()
        assertTrue("WIKIPEDIA:" in model.prompts.last().rules && "SEARCH:" in model.prompts.last().rules)
        assertEquals(true to true, questions.state.value.let { it.isSearching to it.isInWikipedia })
        assertEquals(AnswerPhase.Thinking, questions.state.value.phase, "the screen says it, and the guide only when it takes long")
        testScheduler.advanceTimeBy(2001)
        runCurrent()
        assertEquals(listOf("Rafael Moneo"), moneo.asked)
        assertEquals(emptyList(), search.asked)
        val prompt = model.prompts.last()
        assertTrue("<other_article>\nRafael Moneo\nHe was born in Tudela.\n</other_article>" in prompt.material)
        assertTrue("reads once more in Wikipedia" in prompt.rules, "the internet is the last one")
        assertEquals(listOf("The article about Moneo says Tudela."), narrator.played.single().parts.toList())
        assertEquals(false to false, questions.state.value.let { it.isSearching to it.isInWikipedia })
        val said = questions.state.value.talk.single()
        assertEquals("The article about Moneo says Tudela.", said.answer)
        assertEquals(listOf(ReadArticle("Rafael Moneo", "https://x/moneo", architect)) to emptyList(), said.articles to said.pages)
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
        assertTrue("can choose one there" in prompt.rules)
        model.answer("I will look it up.\nWIKIPEDIA: Rafael Moneo")
        model.answer("In Tudela.")
        questions.ask("Where was he born?")
        testScheduler.advanceTimeBy(2001)
        runCurrent()
        assertTrue("can choose one there" !in model.prompts.last().rules, "once at a place is enough")
    }

    @Test
    fun `before other articles the guide says something else each time, and before the internet always the same`() = runTest {
        start(moneo)
        val moments = (1..6).map {
            model.answer("One moment.\nWIKIPEDIA: Rafael Moneo")
            model.answer("In Tudela.")
            questions.ask("Where was the architect born?")
            runCurrent()
            val rules = model.prompts.last().rules
            testScheduler.advanceTimeBy(2001)
            runCurrent()
            narrator.finish()
            runCurrent()
            assertTrue("says that you look it up on the internet" in rules)
            Moment.entries.single { moment -> moment.text in rules }
        }
        assertTrue(moments.zipWithNext().none { (one, next) -> one == next }, "$moments")
    }

    @Test
    fun `an AI that only wants more and more never leaves the user in silence`() = runTest {
        start(moneo)
        model.answer("One moment.\nWIKIPEDIA: Rafael Moneo")
        model.answer("WIKIPEDIA: Tudela")
        model.answer("SEARCH: Tudela")
        questions.ask("How large is the town of the architect?")
        testScheduler.advanceTimeBy(7001)
        runCurrent()
        assertEquals(listOf("Rafael Moneo", "Tudela") to listOf("Tudela How large is the town of the architect?"), moneo.asked to search.asked)
        assertEquals(AiProblem.NoAnswer, questions.state.value.problem)
        narrator.finish()
        runCurrent()
        assertEquals("Where were we?", questions.state.value.says)
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
    }

    @Test
    fun `the internet is asked when the other articles don't say it either`() = runTest {
        start(moneo)
        model.answer("I will look it up.\nWIKIPEDIA: Rafael Moneo")
        model.answer("Now I look on the internet.\nSEARCH: Moneo favourite food")
        model.answer("parking.example says fish.")
        questions.ask("What does the architect like to eat?")
        testScheduler.advanceTimeBy(5001)
        runCurrent()
        assertEquals(listOf("Moneo favourite food"), search.asked)
        val said = questions.state.value.talk.single()
        assertEquals("I will look it up.\n\nparking.example says fish.", said.answer, "one sentence is enough to bridge the wait")
        val articles = listOf(ReadArticle("Rafael Moneo", "https://x/moneo", architect))
        assertEquals(articles to listOf("https://parking.example/kursaal"), said.articles to said.pages, "what was found stays and can be tapped")
        assertEquals(listOf("Rafael Moneo"), search.about, "the name of the place would find something else")
        assertEquals(4, model.prompts.size)
    }

    @Test
    fun `a second article of Wikipedia comes before the internet, and both can be tapped`() = runTest {
        start(moneo)
        model.answer("WIKIPEDIA: Rafael Moneo\nOne moment.")
        model.answer("WIKIPEDIA: Tudela\nLet me think.")
        model.answer("Tudela has 37,000 people.\nFITTING: 1, 2, 9")
        questions.ask("How large is the town of the architect?")
        testScheduler.advanceTimeBy(2001)
        runCurrent()
        val tudela = Article(8, "en", "Tudela", 0.0, 0.0, "https://x/tudela", 1)
        moneo.found = FoundArticles(listOf(FoundArticle("Tudela", tudela.url, "A town.", tudela)), others = listOf(architect))
        testScheduler.advanceTimeBy(2001)
        runCurrent()
        assertEquals(emptyList(), search.asked)
        val prompt = model.prompts.last()
        assertTrue("He was born in Tudela." in prompt.material && "A town." in prompt.material)
        assertTrue("WIKIPEDIA:" !in prompt.rules && "SEARCH:" in prompt.rules, "twice is enough")
        val said = questions.state.value.talk.single()
        assertEquals("One moment.\n\nTudela has 37,000 people.", said.answer.trim())
        assertEquals(listOf("Rafael Moneo", "Tudela"), said.articles.map { it.title })
    }

    @Test
    fun `only articles that the AI calls fitting are offered, and without a word from it those with a fitting name`() = runTest {
        start(moneo)
        val berlin = Article(9, "en", "List of cinemas in Example", 0.0, 0.0, "https://x/list", 1)
        moneo.found = moneo.found.copy(others = listOf(berlin))
        suspend fun offered(answer: String): List<String> {
            model.answer("WIKIPEDIA: Rafael Moneo")
            model.answer(answer)
            questions.ask("Where was the architect born?")
            testScheduler.advanceTimeBy(2001)
            runCurrent()
            val said = questions.state.value.talk.last()
            assertEquals("In Tudela.", said.answer.trim())
            narrator.finish()
            runCurrent()
            return said.articles.map { it.title }
        }
        assertEquals(listOf("List of cinemas in Example", "Rafael Moneo"), offered("In Tudela.\nFITTING: 2, 1"))
        val prompt = model.prompts.last()
        assertTrue("1. Rafael Moneo\n2. List of cinemas in Example" in prompt.material && "FITTING:" in prompt.rules)
        assertEquals(emptyList(), offered("In Tudela.\nFITTING: 0"))
        assertEquals(listOf("Rafael Moneo"), offered("FITTING: 1\nIn Tudela."))
        assertEquals(listOf("Rafael Moneo"), offered("In Tudela."))
    }

    @Test
    fun `without another article, the internet is asked at once`() = runTest {
        start(moneo)
        moneo.found = FoundArticles(emptyList())
        model.answer("WIKIPEDIA: Rafael Moneo")
        model.answer("parking.example says Tudela.")
        questions.ask("Where was the architect born?")
        testScheduler.advanceTimeBy(5001)
        runCurrent()
        assertEquals(listOf("Rafael Moneo Where was the architect born?"), search.asked)
        assertEquals(3, model.prompts.size)
        assertEquals(false, questions.state.value.isWikipediaFailed)
    }

    @Test
    fun `when Wikipedia fails and there is no internet search, a line says so and the AI still answers`() = runTest {
        start(moneo)
        search.isReady = false
        moneo.found = FoundArticles(emptyList(), isFailed = true)
        model.answer("I will look it up.\nWIKIPEDIA: Rafael Moneo")
        model.answer("I could not find it.\nSEARCH:")
        questions.ask("Where was the architect born?")
        testScheduler.advanceTimeBy(2001)
        runCurrent()
        assertTrue("(No other article was found.)" in model.prompts.last().material)
        assertEquals("I could not find it.", questions.state.value.talk.single().answer.trim())
        assertEquals(true to false, questions.state.value.let { it.isWikipediaFailed to it.isSearchMissing })
        assertEquals(emptyList(), search.asked)
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
    }

    @Test
    fun `without a key, other articles are still read, and then comes the hint`() = runTest {
        start(moneo)
        search.isReady = false
        model.answer("I will look it up.\nWIKIPEDIA: Rafael Moneo")
        model.answer("Wikipedia does not say it.\nSEARCH:")
        questions.ask("What does the architect like to eat?")
        testScheduler.advanceTimeBy(2001)
        runCurrent()
        assertTrue(questions.state.value.isSearchMissing)
        assertEquals(listOf(ReadArticle("Rafael Moneo", "https://x/moneo", architect)), questions.state.value.talk.single().articles)
    }

    @Test
    fun `what is current goes straight to the internet`() = runTest {
        start(moneo)
        model.answer("I will look it up.\nSEARCH: Kursaal parking price")
        model.answer("parking.example says 2 euros.")
        questions.ask("What does parking cost?")
        testScheduler.advanceTimeBy(3001)
        runCurrent()
        assertEquals(emptyList<String>() to listOf("Kursaal parking price"), moneo.asked to search.asked)
        assertTrue(model.prompts.takeLast(2).all { "Today is 2026-12-30." in it.rules }, "it must know which events are over")
        assertTrue("Always try to put an answer together" in model.prompts.last().rules)
    }

    @Test
    fun `stopping while other articles are read ends everything`() = runTest {
        start(moneo)
        model.answer("WIKIPEDIA: Rafael Moneo")
        questions.ask("Where was the architect born?")
        runCurrent()
        questions.cancel()
        testScheduler.advanceTimeBy(5000)
        runCurrent()
        assertEquals(false to false, questions.state.value.let { it.isSearching to it.isInWikipedia })
        assertEquals(2, model.prompts.size)
        assertEquals("Where were we?", questions.state.value.says)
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
        assertEquals("Where were we?", questions.state.value.says)
        narrator.finish()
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
        assertEquals("Where were we?", questions.state.value.says)
        narrator.finish()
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
        assertEquals("Where were we?", questions.state.value.says)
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

    /** The answer is over, the story of the Kursaal goes on, and the article of its architect can be told. */
    private fun TestScope.offer(scope: CoroutineScope = backgroundScope): ReadArticle {
        start(moneo, scope)
        model.answer("A moment.\nWIKIPEDIA: Rafael Moneo")
        model.answer("He was born in Tudela.")
        questions.ask("Where was the architect born?")
        testScheduler.advanceTimeBy(2001)
        runCurrent()
        assertTrue("can choose one there to hear more" in model.prompts.last().rules)
        narrator.finish()
        runCurrent()
        return questions.state.value.talk.single().articles.single()
    }

    @Test
    fun `an article from an answer is told like a place, with the length and the words of the profile, and then the story goes on`() = runTest {
        val read = offer()
        settings.change { copy(profiles = profiles.map { it.copy(storySeconds = 180) }) }
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        model.answer("Moneo drew the two cubes. He was born in 1937.")
        questions.tell(read)
        runCurrent()
        assertIs<StoryState.Paused>(teller.state.value)
        val state = questions.state.value
        assertEquals(AnswerPhase.Telling to TopicPhase.Speaking, state.phase to state.topicPhase)
        assertEquals("Moneo drew the two cubes. He was born in 1937.", state.talk.last().answer)
        assertEquals(setOf(architect.key), state.heard)
        val rules = model.prompts.last().rules
        for (rule in listOf("no longer than 180 seconds", "I am at \"Kursaal\"", "Write in English", settings.user.value.chosen.words)) assertTrue(rule in rules, rule)
        topicNarrator.finish()
        runCurrent()
        assertEquals("Where were we?", questions.state.value.says)
        assertIs<StoryState.Paused>(teller.state.value)
        narrator.finish()
        runCurrent()
        assertEquals(AnswerPhase.None to null, questions.state.value.let { it.phase to it.says })
        assertIs<StoryState.Speaking>(teller.state.value)
        // Nothing is paid for twice.
        val asked = model.prompts.size
        questions.tell(read)
        runCurrent()
        assertEquals(asked, model.prompts.size)
        assertEquals(TopicPhase.Speaking, questions.state.value.topicPhase)
    }

    @Test
    fun `a question interrupts the article, is about it, and then it goes on before the story does`() = runTest {
        val read = offer()
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        model.answer("Moneo drew the two cubes. He was born in 1937. He likes stones.")
        questions.tell(read)
        runCurrent()
        questions.listen()
        runCurrent()
        assertEquals(TopicPhase.Paused, questions.state.value.topicPhase)
        model.answer("Yes, he is.")
        questions.ask("Is he alive?")
        runCurrent()
        val prompt = model.prompts.last()
        assertTrue("told me about the article \"Rafael Moneo\"" in prompt.rules)
        assertTrue("He likes stones." in prompt.material)
        assertEquals(1, Regex("He likes stones").findAll(prompt.material).count(), "the long story is sent once")
        assertEquals(AnswerPhase.Speaking, questions.state.value.phase)
        narrator.finish()
        runCurrent()
        assertEquals(AnswerPhase.Telling to TopicPhase.Speaking, questions.state.value.let { it.phase to it.topicPhase })
        assertIs<StoryState.Paused>(teller.state.value)
        for (rule in listOf("30 words at most", "up to 100 words")) assertTrue(rule in prompt.rules, rule)
        tour = TourPhase.Running
        topicNarrator.finish()
        runCurrent()
        assertEquals("Back to the tour.", questions.state.value.says)
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
        assertEquals(null, questions.state.value.topic, "the story goes on, so questions are about it again")
        model.answer("In 1937.")
        questions.ask("When was he born?")
        runCurrent()
        val later = model.prompts.last()
        assertTrue("I asked: Tell me more about \"Rafael Moneo\".\nYou answered: Moneo drew" in later.material, "the guide still knows who he is")
        assertTrue("60 words at most" in later.rules)
    }

    @Test
    fun `the article can be paused, repeated and stopped, and a pause stays one after a question`() = runTest {
        val read = offer()
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        model.answer("Moneo drew the two cubes.")
        questions.tell(read)
        runCurrent()
        questions.pauseTopic()
        runCurrent()
        assertEquals(TopicPhase.Paused, questions.state.value.topicPhase)
        model.answer("Yes.")
        questions.ask("Is he alive?")
        runCurrent()
        narrator.finish()
        runCurrent()
        assertEquals(AnswerPhase.Telling to TopicPhase.Paused, questions.state.value.let { it.phase to it.topicPhase })
        assertIs<StoryState.Paused>(teller.state.value)
        questions.repeatTopic()
        runCurrent()
        assertEquals(TopicPhase.Speaking, questions.state.value.topicPhase)
        questions.stopTopic()
        runCurrent()
        assertEquals("Where were we?", questions.state.value.says)
        narrator.finish()
        runCurrent()
        assertEquals(AnswerPhase.None to null, questions.state.value.let { it.phase to it.topicPhase })
        assertIs<StoryState.Speaking>(teller.state.value)
    }

    @Test
    fun `without the AI the plain article is read, and leaving the talk ends it`() = runTest {
        val read = offer()
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        model.fail(AiProblem.Unpaid)
        questions.tell(read)
        runCurrent()
        assertEquals(AiProblem.Unpaid to true, questions.topics!!.ai.value.let { it.problem to it.isNews })
        assertTrue(questions.state.value.talk.last().answer.isNotEmpty())
        questions.close()
        runCurrent()
        assertEquals("Where were we?", questions.state.value.says)
        narrator.finish()
        runCurrent()
        assertEquals(AnswerPhase.None, questions.state.value.phase)
        assertEquals(NarratorState.Idle, topicNarrator.state.value)
        assertIs<StoryState.Speaking>(teller.state.value)
    }

    @Test
    fun `when the article doesn't answer a question about it, others are read, and all of it is still there`() = runTest {
        val read = offer()
        val long = "He was born in Tudela. " + "He drew a house. ".repeat(400) + "He likes stones."
        http.add(HttpAnswer(200, """{"query":{"pages":[{"pageid":7,"extract":"$long"}]}}"""))
        model.answer("Moneo drew the two cubes.")
        questions.tell(read)
        runCurrent()
        model.answer("A moment.\nWIKIPEDIA: Pritzker Prize")
        model.answer("In 1996.")
        questions.ask("Which prize did he win?")
        testScheduler.advanceTimeBy(2001)
        runCurrent()
        assertTrue("He likes stones." in model.prompts.last().material)
        assertEquals("In 1996.", questions.state.value.talk.last().answer.substringAfterLast("\n"))
        assertEquals(null, questions.state.value.problem)
    }

    @Test
    fun `leaving the talk, the guide says that the story goes on, but only when one was heard`() = runTest {
        start()
        questions.open(kursaal)
        questions.close()
        runCurrent()
        assertEquals("Where were we?", questions.state.value.says)
        assertIs<StoryState.Paused>(teller.state.value)
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
        teller.pause()
        runCurrent()
        questions.open(kursaal)
        questions.close()
        runCurrent()
        assertEquals(null, questions.state.value.says, "the user has paused it")
        assertIs<StoryState.Paused>(teller.state.value)
    }

    @Test
    fun `when the tour goes on with the next place, the articles are still there and can be told`() = runTest {
        val read = offer()
        val mill = Article(2, "en", "Mill", 0.0, 0.0, "https://x/2", 1)
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        model.answer("This is a mill.")
        tour = TourPhase.Running
        teller.tell(mill)
        runCurrent()
        assertEquals(mill, assertIs<StoryState.Speaking>(teller.state.value).article)
        assertEquals(listOf(read), questions.state.value.talk.single().articles)
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        model.answer("Moneo drew the two cubes.")
        questions.tell(read)
        runCurrent()
        assertEquals(TopicPhase.Speaking, questions.state.value.topicPhase)
        assertIs<StoryState.Paused>(teller.state.value)
        topicNarrator.finish()
        runCurrent()
        narrator.finish()
        runCurrent()
        assertEquals(mill, assertIs<StoryState.Speaking>(teller.state.value).article)
        questions.open(mill)
        assertEquals(emptyList(), questions.state.value.talk, "the new place has its own talk")
    }

    /** In the app, every change is seen at once. Here it usually waits until the code around it is over. */
    @Test
    fun `the text of an article stays after it was stopped, and the next question knows it`() = runTest {
        val read = offer(CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)))
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        model.answer("Moneo drew the two cubes.")
        questions.tell(read)
        runCurrent()
        questions.stopTopic()
        runCurrent()
        assertEquals("Moneo drew the two cubes.", questions.state.value.talk.last().answer)
        model.answer("In 1937.")
        questions.ask("When was he born?")
        runCurrent()
        assertTrue("Moneo drew the two cubes." in model.prompts.last().material)
    }

    @Test
    fun `after an article, the guide goes back to the tour, but not to one that the user has paused`() = runTest {
        val read = offer()
        teller.pause()
        runCurrent()
        for ((phase, says) in listOf(TourPhase.Running to "Back to the tour.", TourPhase.Paused to null)) {
            tour = phase
            http.add(FakeHttpClient.saved("text-kursaal-en"))
            model.answer("Moneo drew the two cubes.")
            questions.tell(read)
            runCurrent()
            topicNarrator.finish()
            runCurrent()
            assertEquals(says, questions.state.value.says, "$phase")
            narrator.finish()
            runCurrent()
            assertIs<StoryState.Paused>(teller.state.value)
        }
    }

    @Test
    fun `a tour that waits only for the question goes on after an article`() = runTest {
        val read = offer()
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        model.answer("Moneo drew the two cubes.")
        questions.tell(read)
        runCurrent()
        // The story of the tour waits, and its clock with it.
        tour = TourPhase.Paused
        topicNarrator.finish()
        runCurrent()
        assertEquals("Back to the tour.", questions.state.value.says)
    }

    @Test
    fun `without a key for the search, an AI that wants the same article again has to answer`() = runTest {
        start(FakeArticles(FoundArticles(emptyList())))
        search.isReady = false
        model.answer("WIKIPEDIA: Rafael Moneo\nOne moment.")
        model.answer("WIKIPEDIA: Rafael Moneo\nLet me look again.")
        model.answer("I could not find it in Wikipedia.\nSEARCH:")
        questions.ask("What does the architect like to eat?")
        testScheduler.advanceTimeBy(3000)
        runCurrent()
        val state = questions.state.value
        assertEquals("I could not find it in Wikipedia.", state.talk.single().answer.trim())
        assertTrue(state.isSearchMissing)
        assertEquals(null, state.problem)
        assertTrue("say honestly that you could not find it" in model.prompts.last().rules)
    }

    @Test
    fun `without a key for the search, an AI that never answers is a problem, and not a promise to look`() = runTest {
        start(FakeArticles(FoundArticles(emptyList())))
        search.isReady = false
        repeat(3) { model.answer("WIKIPEDIA: Rafael Moneo\nLet me look again.") }
        questions.ask("What does the architect like to eat?")
        testScheduler.advanceTimeBy(3000)
        runCurrent()
        assertEquals("" to AiProblem.NoAnswer, questions.state.value.let { it.talk.single().answer to it.problem })
        assertEquals(1 + 3, model.prompts.size, "the story, and then it isn't asked for ever")
    }

    /** What the guide says, and how it goes on, when nothing is asked. */
    private fun TestScope.openWithoutQuestion() {
        questions.open(kursaal)
        runCurrent()
        assertEquals(Quiet.Waiting, questions.quiet.value)
        questions.onSilence()
        runCurrent()
        assertEquals("Take your time.", questions.state.value.says)
        assertFalse(questions.state.value.isGoingBack)
        // The next silence counts only when it was said.
        questions.onSilence()
        assertEquals("Take your time.", questions.state.value.says)
        narrator.finish()
        runCurrent()
        assertNull(questions.state.value.says)
        assertIs<StoryState.Paused>(teller.state.value)
    }

    @Test
    fun `without a question the guide gives more time once, and then the story goes on where it was cut`() = runTest {
        start()
        link = "Back to the two cubes."
        openWithoutQuestion()
        assertEquals(listOf("Kursaal" to "Two cubes of glass stand here."), linked)
        questions.onSilence()
        runCurrent()
        assertEquals("Back to the two cubes.", questions.state.value.says)
        assertTrue(questions.state.value.isGoingBack)
        assertIs<StoryState.Paused>(teller.state.value)
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
        assertTrue(storyNarrator.isAtCut)
        assertEquals(Quiet.No, questions.quiet.value)
        assertEquals(1, model.prompts.size)
    }

    @Test
    fun `without the AI the way back is a sentence that is there already`() = runTest {
        start()
        openWithoutQuestion()
        questions.onSilence()
        assertEquals("Where were we?", questions.state.value.says)
    }

    @Test
    fun `a question after the reminder is answered, and then the cut sentence comes again`() = runTest {
        start()
        openWithoutQuestion()
        model.answer("A miller.")
        questions.ask("Who lived here?")
        runCurrent()
        assertEquals(Quiet.No, questions.quiet.value)
        questions.onSilence()
        assertEquals("A miller.", questions.state.value.talk.last().answer.trim())
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
        assertFalse(storyNarrator.isAtCut)
    }

    @Test
    fun `whoever begins another question and gives up hears the story again after some silence`() = runTest {
        start()
        questions.open(kursaal)
        model.answer("A miller.")
        questions.ask("Who lived here?")
        runCurrent()
        questions.begin()
        runCurrent()
        assertEquals(Quiet.Reminded, questions.quiet.value)
        assertIs<StoryState.Paused>(teller.state.value)
        questions.onSilence()
        assertEquals("Where were we?", questions.state.value.says)
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
        assertFalse(storyNarrator.isAtCut, "a question came in between")
    }

    /** With the answer spoken to its end. */
    private fun TestScope.answerWhileOpen() {
        isOpen.value = true
        questions.open(kursaal)
        model.answer("A miller.")
        questions.ask("Who lived here?")
        runCurrent()
        narrator.finish()
        runCurrent()
        assertEquals(Quiet.Answered, questions.quiet.value)
        assertEquals(AnswerPhase.None, questions.state.value.phase)
        assertIs<StoryState.Paused>(teller.state.value)
    }

    @Test
    fun `after an answer the story waits a moment, and then it goes on without more words`() = runTest {
        start()
        answerWhileOpen()
        questions.onSilence()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
        assertFalse(storyNarrator.isAtCut)
        assertNull(questions.state.value.says)
        assertEquals(Quiet.No, questions.quiet.value)
    }

    @Test
    fun `when the story doesn't go on by itself, the guide only answers and waits for Back`() = runTest {
        waits = AskWaits(goesOn = false)
        start()
        answerWhileOpen()
        assertNull(waits.millis(questions.quiet.value))
        // Stopping an answer isn't "Back" either.
        model.answer("In 1900.")
        questions.ask("And when?")
        runCurrent()
        questions.cancel()
        runCurrent()
        assertIs<StoryState.Paused>(teller.state.value)
        assertNull(questions.state.value.says)
        questions.close()
        assertEquals("Where were we?", questions.state.value.says)
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
    }

    @Test
    fun `between two stories of a tour it waits for Back too`() = runTest {
        waits = AskWaits(goesOn = false)
        start()
        storyNarrator.finish()
        runCurrent()
        tour = TourPhase.Running
        answerWhileOpenWithoutStory()
        assertEquals(Quiet.Answered, questions.quiet.value)
        questions.close()
        assertEquals(true, questions.state.value.isGoingBack)
    }

    private fun TestScope.answerWhileOpenWithoutStory() {
        isOpen.value = true
        questions.open(kursaal)
        model.answer("A miller.")
        questions.ask("Who lived here?")
        runCurrent()
        narrator.finish()
        runCurrent()
    }

    @Test
    fun `each moment has its own time, and a problem can be read for at least 10 seconds`() {
        val times = AskWaits(afterAnswerSeconds = 3, noHurrySeconds = 20, moreSeconds = 30)
        assertEquals(listOf(3_000L, 20_000L, 20_000L, 30_000L), listOf(Quiet.Answered, Quiet.Waiting, Quiet.NoStory, Quiet.Reminded).map { times.millis(it) })
        assertEquals(10_000L, times.millis(Quiet.Answered, hasNews = true))
        assertEquals(15_000L, times.copy(afterAnswerSeconds = 15).millis(Quiet.Answered, hasNews = true))
    }

    @Test
    fun `a problem can be read too before the guide goes back`() = runTest {
        start()
        isOpen.value = true
        questions.open(kursaal)
        model.fail(AiProblem.LimitReached)
        questions.ask("Who lived here?")
        runCurrent()
        assertEquals(AiProblem.LimitReached, questions.state.value.problem)
        assertEquals(Quiet.Answered, questions.quiet.value)
        assertNull(questions.state.value.says)
        questions.onSilence()
        assertEquals("Where were we?", questions.state.value.says)
        narrator.finish()
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
    }

    @Test
    fun `another article that is told waits too, after an answer and after a question that was given up`() = runTest {
        val read = offer()
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        model.answer("Moneo drew the two cubes. He was born in 1937.")
        isOpen.value = true
        questions.tell(read)
        runCurrent()
        questions.begin()
        runCurrent()
        assertEquals(TopicPhase.Paused, questions.state.value.topicPhase)
        questions.onSilence()
        runCurrent()
        assertEquals(TopicPhase.Speaking, questions.state.value.topicPhase)
        model.answer("Yes, he is.")
        questions.ask("Is he alive?")
        runCurrent()
        narrator.finish()
        runCurrent()
        assertEquals(TopicPhase.Paused to Quiet.Answered, questions.state.value.topicPhase to questions.quiet.value)
        questions.onSilence()
        runCurrent()
        assertEquals(TopicPhase.Speaking, questions.state.value.topicPhase)
        // At its end there is time to read as well.
        topicNarrator.finish()
        runCurrent()
        assertNull(questions.state.value.says)
        questions.onSilence()
        assertEquals("Where were we?", questions.state.value.says)
    }

    @Test
    fun `an object without an article has the button Listen, and news about a place reach the talk`() = runTest {
        start()
        teller.stop()
        runCurrent()
        val chair = Article(-7, "en", "Chair", 0.0, 0.0, "", 1, facts = listOf("A chair."), isObject = true)
        questions.open(chair)
        questions.onSilence()
        assertEquals("Tap Listen.", questions.state.value.says)
        questions.show(chair.copy(facts = listOf("A chair.", "It is old.")))
        assertEquals(2, questions.state.value.article?.facts?.size)
    }

    @Test
    fun `after another profile is chosen, its guide reads nothing in the tone of the one before`() = runTest {
        start()
        settings.change { copy(profiles = profiles.map { if (it.id == 1L) it.copy(words = "Talk like a surfer.") else it.copy(words = "") }).choose(1) }
        model.answer("Yo dude, two cubes of glass. Gnarly waves behind them. Sick view.")
        teller.tell(kursaal)
        runCurrent()
        questions.open(kursaal)
        model.answer("Dude, a miller.")
        questions.ask("Who lived here?")
        runCurrent()
        model.answer("Dude, in 1900.")
        questions.ask("And when?")
        runCurrent()
        assertTrue(model.prompts.last().material.let { "Gnarly waves" in it && "Dude, a miller." in it })
        settings.change { choose(2) }
        model.answer("With a boat.")
        questions.ask("How did the miller come here?")
        runCurrent()
        val prompt = model.prompts.last()
        for (tone in listOf("dude", "Gnarly", "Sick view", "surfer", "my own words")) assertFalse(tone.lowercase() in (prompt.rules + prompt.material).lowercase(), tone)
        assertTrue("I asked: Who lived here?" in prompt.material)
        assertEquals(3, questions.state.value.talk.size, "the screen keeps all of it")
        // The same goes for the sentence that leads back.
        narrator.finish()
        runCurrent()
        questions.open(kursaal)
        questions.onSilence()
        runCurrent()
        assertEquals(emptyList(), linked)
    }

    @Test
    fun `the story doesn't wait for a talk that nobody sees any more`() = runTest {
        start()
        answerWhileOpen()
        isOpen.value = false
        runCurrent()
        assertIs<StoryState.Speaking>(teller.state.value)
        assertEquals(Quiet.No, questions.quiet.value)
    }

    @Test
    fun `a new question in that moment keeps the story waiting`() = runTest {
        start()
        answerWhileOpen()
        questions.begin()
        runCurrent()
        assertEquals(Quiet.Reminded, questions.quiet.value)
        model.answer("In 1900.")
        questions.ask("And when?")
        runCurrent()
        assertIs<StoryState.Paused>(teller.state.value)
        assertEquals("In 1900.", questions.state.value.talk.last().answer.trim())
    }

    @Test
    fun `a story that another app has silenced waits for the question too`() = runTest {
        start()
        storyNarrator.hold()
        runCurrent()
        questions.open(kursaal)
        assertTrue(questions.isInterrupted.value)
        assertEquals(Quiet.Waiting, questions.quiet.value)
        assertFalse(storyNarrator.isHeldByPhone, "It would go on by itself")
    }

    @Test
    fun `an answer that the voice could not speak is marked`() = runTest {
        start()
        model.answer("A miller.")
        questions.ask("Who lived here?")
        runCurrent()
        narrator.fail(VoiceResult.Failed)
        runCurrent()
        assertTrue(questions.state.value.isUnheard)
        questions.ask("And when?")
        assertFalse(questions.state.value.isUnheard)
    }

    @Test
    fun `a story that the user has paused stays paused and nobody speaks`() = runTest {
        start()
        teller.pause()
        runCurrent()
        questions.open(kursaal)
        assertEquals(Quiet.No, questions.quiet.value)
        repeat(2) { questions.onSilence() }
        runCurrent()
        assertNull(questions.state.value.says)
        assertIs<StoryState.Paused>(teller.state.value)
    }

    @Test
    fun `between two stories of a tour the guide goes back to the tour`() = runTest {
        start()
        storyNarrator.finish()
        runCurrent()
        tour = TourPhase.Running
        questions.open(kursaal)
        questions.onSilence()
        narrator.finish()
        runCurrent()
        questions.onSilence()
        assertEquals("Back to the tour.", questions.state.value.says)
        assertTrue(questions.state.value.isGoingBack)
    }

    @Test
    fun `where nothing was told the guide says once how a story begins, and then it is silent`() = runTest {
        start()
        teller.stop()
        runCurrent()
        questions.open(kursaal)
        assertEquals(Quiet.NoStory, questions.quiet.value)
        questions.onSilence()
        assertEquals("Tap Listen.", questions.state.value.says)
        assertFalse(questions.state.value.isGoingBack)
        narrator.finish()
        runCurrent()
        questions.onSilence()
        runCurrent()
        assertNull(questions.state.value.says)
        assertEquals(1, narrator.played.size)
        // In a pause of the tour nobody speaks.
        tour = TourPhase.Paused
        questions.open(kursaal)
        assertEquals(Quiet.No, questions.quiet.value)
    }

    @Test
    fun `a story that was still being prepared begins with a word about it`() = runTest {
        start()
        storyNarrator.isBlocked = false
        teller.stop()
        runCurrent()
        teller.tell(kursaal)
        assertIs<StoryState.Preparing>(teller.state.value)
        questions.open(kursaal)
        questions.close()
        assertEquals("Then let's begin.", questions.state.value.says)
    }

    @Test
    fun `an answer between two stories leads back to the tour`() = runTest {
        start()
        storyNarrator.finish()
        runCurrent()
        tour = TourPhase.Running
        model.answer("A miller.")
        questions.ask("Who lived here?")
        runCurrent()
        assertTrue("we go on with our tour" in model.prompts.last().rules)
    }

    @Test
    fun `a question is about the place on the screen, also when the story has changed in the meantime`() = runTest {
        start()
        isOpen.value = true
        questions.open(kursaal)
        val mill = Article(2, "en", "Mill", 0.0, 0.0, "https://x/2", 1)
        // The phone was in the pocket, and the tour went on.
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        model.answer("This is a mill.")
        teller.tell(mill)
        runCurrent()
        assertEquals(kursaal, questions.state.value.article)
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        model.answer("Moneo.")
        questions.ask("Who built it?", kursaal)
        runCurrent()
        assertEquals(kursaal to "Moneo.", questions.state.value.run { article to talk.single().answer })
        assertFalse("This is a mill." in model.prompts.last().material)
        // Whatever the talk was about before, the place on the screen counts.
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        model.answer("A miller.")
        questions.ask("Who lived here?", mill)
        runCurrent()
        assertEquals(mill to "A miller.", questions.state.value.run { article to talk.single().answer })
        assertTrue("This is a mill." in model.prompts.last().material)
    }

    @Test
    fun `when the story is skipped or stopped while the user reads an answer, the answer stays, and a tour doesn't wait for ever`() = runTest {
        start()
        answerWhileOpen()
        teller.stop()
        runCurrent()
        assertEquals(kursaal to "A miller.", questions.state.value.run { article to talk.single().answer })
        assertEquals(Quiet.No, questions.quiet.value)
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        model.answer("Two cubes.")
        tour = TourPhase.Running
        teller.tell(kursaal)
        runCurrent()
        questions.open(kursaal)
        teller.stop()
        runCurrent()
        assertEquals(Quiet.Reminded, questions.quiet.value)
        questions.onSilence()
        assertEquals("Back to the tour.", questions.state.value.says)
        // Nobody sees them any more.
        questions.stop()
        isOpen.value = false
        teller.tell(kursaal)
        runCurrent()
        teller.stop()
        runCurrent()
        assertNull(questions.state.value.article)
    }
}
