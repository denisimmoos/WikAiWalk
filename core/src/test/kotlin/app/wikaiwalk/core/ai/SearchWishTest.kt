package app.wikaiwalk.core.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchWishTest {
    private fun read(vararg pieces: String): Pair<String, String?> {
        val wish = SearchWish()
        return pieces.joinToString("") { wish.add(it) } + wish.end() to wish.words
    }

    @Test
    fun `the wish is taken out, however the answer is cut into pieces`() {
        val answer = "I will look on the internet.\nSEARCH: Kursaal San Sebastián parking\n"
        for (size in 1..answer.length) {
            assertEquals("I will look on the internet.\n" to "Kursaal San Sebastián parking", read(*answer.chunked(size).toTypedArray()), "$size")
        }
    }

    @Test
    fun `a normal answer stays whole`() {
        assertEquals("It is by S. SEA is a word" to null, read("It is by S", ". SEA", " is a word"))
        assertEquals("All in capitals: SEARCH" to null, read("All in capitals: SEARCH"))
    }

    @Test
    fun `a wish without words is still a wish`() {
        assertEquals("" to "", read("SEARCH:"))
        assertNull(SearchWish().words)
    }

    @Test
    fun `quotes and more lines are no search words`() {
        assertEquals("" to "old mill", read("SEARCH:\n\"old mill\"\nand more"))
    }

    @Test
    fun `the wish for another article is taken out too`() {
        val answer = "I will look it up.\nWIKIPEDIA: Rafael Moneo\n"
        for (size in 1..answer.length) {
            val wish = SearchWish()
            assertEquals("I will look it up.\n", answer.chunked(size).joinToString("") { wish.add(it) } + wish.end())
            assertEquals("Rafael Moneo" to null, wish.article to wish.words)
        }
        assertEquals("Wikipedia: a normal word" to null, read("Wikipedia: a normal word"))
    }

    @Test
    fun `the sign for a goodbye is taken out too`() {
        val answer = "A miller. Bye!\nTHE-END:"
        for (size in 1..answer.length) {
            val wish = SearchWish()
            assertEquals("A miller. Bye!\n", answer.chunked(size).joinToString("") { wish.add(it) } + wish.end())
            assertEquals(true to null, wish.isOver to wish.words)
        }
        assertEquals("No.\n" to "mill", read("No.\nTHE-END:\nSEARCH: mill"))
    }
}
