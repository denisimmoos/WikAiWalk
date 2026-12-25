package app.wikaiwalk.core.voice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VoiceOptionTest {
    @Test
    fun `the own country comes first, then the best quality`() {
        val sorted = bestFirst(
            listOf(
                VoiceOption("d", "DE", 500, needsInternet = true),
                VoiceOption("c", "DE", 500, needsInternet = false),
                VoiceOption("b", "AT", 300, needsInternet = false),
                VoiceOption("a", "AT", 400, needsInternet = true),
            ),
            "AT",
        )
        assertEquals("abcd", sorted.joinToString("") { it.name })
    }

    @Test
    fun `every language has a sample`() {
        assertTrue("Turm" in sampleText("de"))
        assertTrue("1, 2, 3" in sampleText("ka"))
    }
}
