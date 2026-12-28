package app.wikaiwalk.core.settings

import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.storage.MemoryTextStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GuidedStartTest {
    private val store = MemoryTextStore()
    private val step get() = GuidedStart(store).state.value.step

    @Test
    fun `a new phone goes on with the same step after every restart, until it is over`() {
        assertEquals(StartStep.Welcome, step)
        // Choosing a language saves the settings, but the start isn't over.
        store.write(SettingsKeeper.FILE, "{}")
        for (next in StartStep.entries.drop(1)) {
            GuidedStart(store).next()
            assertEquals(next, step)
        }
        GuidedStart(store).back()
        assertEquals(StartStep.Weather, step)
        repeat(2) { GuidedStart(store).next() }
        assertNull(step)
    }

    @Test
    fun `whoever has settings or keys from an older version doesn't see it`() {
        for (file in listOf(SettingsKeeper.FILE, KeyKeeper.FILE)) {
            assertNull(GuidedStart(MemoryTextStore().apply { write(file, "{}") }).state.value.step)
        }
        store.write(GuidedStart.FILE, "broken")
        assertNull(step)
    }

    @Test
    fun `it can be started again and closed at any step`() {
        val start = GuidedStart(MemoryTextStore().apply { write(GuidedStart.FILE, "{}") })
        start.next()
        assertNull(start.state.value.step, "what is over stays over")
        start.startAgain()
        start.back()
        assertEquals(GuidedStart.State(StartStep.Welcome, isAgain = true), start.state.value)
        start.finish()
        assertEquals(StartStep.Done, start.state.value.step)
        start.close()
        assertNull(start.state.value.step)
    }

    @Test
    fun `the AI changes only when the chosen one has no key and another has`() {
        fun chosen(vararg keys: AiService) = GlobalSettings(aiService = AiService.Gemini).withServiceThatHasKey { it in keys }.aiService
        assertEquals(AiService.Gemini, chosen(AiService.Gemini, AiService.Claude))
        assertEquals(AiService.DeepSeek, chosen(AiService.DeepSeek, AiService.Tavily))
        assertEquals(AiService.Gemini, chosen(AiService.Tavily))
    }
}
