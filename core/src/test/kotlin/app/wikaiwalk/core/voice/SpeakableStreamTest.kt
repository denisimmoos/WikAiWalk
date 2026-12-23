package app.wikaiwalk.core.voice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpeakableStreamTest {
    private val text = "Look up! In 1999 Mr. Moneo built two cubes of glass here.\n\n" +
        "They shine at night. ".repeat(40) + "\n\nThe sea is close."

    private fun cut(text: String, size: Int): List<String> {
        val stream = SpeakableStream()
        return text.chunked(size).flatMap(stream::add) + stream.end(isCut = false)
    }

    @Test
    fun `no word is lost or joined, however the text arrives`() {
        val expected = text.replace(Regex("\\s+"), " ").trim()
        for (size in listOf(1, 2, 3, 7, 50, 5000)) {
            val parts = cut(text, size)
            assertEquals(expected, parts.joinToString(" "), "in pieces of $size")
            assertTrue(parts.all { it.length <= 500 }, "in pieces of $size")
        }
    }

    @Test
    fun `the first sentence goes out at once, the others in longer parts`() {
        val stream = SpeakableStream()
        assertEquals(emptyList(), stream.add("Look up!"))
        assertEquals(listOf("Look up!"), stream.add(" Two"))
        assertEquals(emptyList(), stream.add(" cubes. They shine. "))
        assertEquals(listOf("Two cubes. They shine."), stream.add("\n"))
    }

    @Test
    fun `formatting is not spoken`() {
        assertEquals(listOf("The Kursaal", "Two big cubes."), cut("# The Kursaal\n- Two **big** cubes.", 4))
    }

    @Test
    fun `a cut text ends with a whole sentence`() {
        fun cut(text: String) = SpeakableStream().run { add(text) + end(isCut = true) }
        assertEquals(listOf("First one here. Second there."), cut("First one here. Second there. Thr"))
        assertEquals(listOf("First here.", "Second there."), cut("First here. Second there."))
        assertEquals(emptyList(), cut("Nothing whole"))
    }

    @Test
    fun `Japanese works without spaces`() {
        assertEquals("これは城です。海も近いです。", cut("これは城です。海も近いです。", 3).joinToString(""))
    }
}
