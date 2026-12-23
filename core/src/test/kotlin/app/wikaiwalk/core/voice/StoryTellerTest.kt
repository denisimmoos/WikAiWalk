@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.voice

import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.ArticleTexts
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.WikipediaClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class StoryTellerTest {
    private val http = FakeHttpClient()
    private val narrator = FakeNarrator()
    private val kursaal = Article(1, "en", "Kursaal", 0.0, 0.0, 1, 1, "https://x/1", 1)
    private val other = Article(2, "en", "Other", 0.0, 0.0, 1, 1, "https://x/2", 1)

    private fun TestScope.teller() =
        StoryTeller(ArticleTexts(WikipediaClient(http), MemoryTextStore()) { Settings() }, narrator, backgroundScope)

    @Test
    fun `tells the introduction or the whole article`() = runTest {
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        val teller = teller()
        teller.tell(kursaal, StoryLength.Introduction)
        assertEquals(StoryState.Preparing(kursaal), teller.state.value)
        runCurrent()
        assertEquals(StoryState.Speaking(kursaal), teller.state.value)
        teller.tell(kursaal, StoryLength.WholeArticle)
        runCurrent()
        val (short, long) = narrator.played.map { it.parts.sumOf(String::length) }
        assertTrue(short in 300..700, "$short")
        assertTrue(long > 3000, "$long")
        narrator.finish()
        runCurrent()
        assertEquals(StoryState.Finished(kursaal), teller.state.value)
    }

    @Test
    fun `changing the story is never idle in between`() = runTest {
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        val teller = teller()
        val seen = mutableListOf<StoryState>()
        teller.tell(kursaal, StoryLength.Introduction)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { teller.state.collect { seen += it } }
        runCurrent()
        teller.tell(kursaal, StoryLength.WholeArticle)
        runCurrent()
        assertTrue(StoryState.Idle !in seen, "$seen")
    }

    @Test
    fun `no internet and no text`() = runTest {
        repeat(3) { http.add(null) }
        val teller = teller()
        teller.tell(kursaal, StoryLength.WholeArticle)
        advanceTimeBy(10_000)
        assertEquals(StoryState.Failed(kursaal, StoryProblem.NoText, emptyList()), teller.state.value)
        assertTrue(narrator.played.isEmpty())
    }

    @Test
    fun `without a voice the text can be read on the screen`() = runTest {
        http.add(FakeHttpClient.saved("text-kursaal-en"))
        val teller = teller()
        teller.tell(kursaal, StoryLength.Introduction)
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
        teller.tell(kursaal, StoryLength.Introduction)
        advanceTimeBy(1000)
        teller.stop()
        advanceTimeBy(60_000)
        assertEquals(StoryState.Idle, teller.state.value)
        assertTrue(narrator.played.isEmpty())

        http.add(FakeHttpClient.saved("text-kursaal-en")) // not reached, two answers are still prepared
        teller.tell(kursaal, StoryLength.Introduction)
        teller.tell(other, StoryLength.Introduction)
        advanceTimeBy(10_000)
        assertEquals(listOf(other), narrator.played.map { it.article })
    }
}
