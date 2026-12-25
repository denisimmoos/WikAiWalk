package app.wikaiwalk.core.voice

import kotlin.test.Test
import kotlin.test.assertEquals

class SpokenTextTest {
    private val part = "Short begin. This sentence is a good deal longer. The end."

    private fun at(progress: Float) = part.substring(spokenSentence(part, progress))

    @Test
    fun `the sentence follows the sound`() {
        assertEquals("Short begin.", at(0f))
        assertEquals("This sentence is a good deal longer.", at(0.5f))
        assertEquals("The end.", at(0.99f))
        assertEquals("The end.", at(1f))
        assertEquals("Short begin.", at(-1f))
    }

    @Test
    fun `odd texts don't break it`() {
        assertEquals(0..2, spokenSentence("One", 2f))
        assertEquals(IntRange.EMPTY, spokenSentence("", 0.5f))
    }
}
