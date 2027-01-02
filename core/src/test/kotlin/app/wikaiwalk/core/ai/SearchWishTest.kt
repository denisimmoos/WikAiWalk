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
    fun `the numbers of fitting articles are taken out, wherever they stand`() {
        for ((answer, left) in listOf("In Tudela.\nFITTING: 1, 3\n" to "In Tudela.\n", "FITTING: 1, 3\nIn Tudela.\nYes." to "In Tudela.\nYes.", "No.\nSEARCH:\nFITTING: 1, 3" to "No.\n")) {
            for (size in 1..answer.length) {
                val wish = SearchWish()
                assertEquals(left, answer.chunked(size).joinToString("") { wish.add(it) } + wish.end())
                assertEquals(listOf(1, 3), wish.fitting)
                assertEquals("SEARCH" in answer, wish.isWish)
                assertEquals(if (wish.isWish) "" else null, wish.words)
            }
        }
        assertNull(SearchWish().fitting)
        assertEquals(emptyList(), SearchWish().apply { add("No.\nFITTING: none") }.fitting)
    }

    @Test
    fun `a wish without words is still a wish`() {
        assertEquals("" to "", read("SEARCH:"))
        assertNull(SearchWish().words)
    }

    @Test
    fun `quotes and more lines are no search words`() {
        assertEquals("" to "old mill", read("SEARCH:\n\"old mill\"\n"))
        assertEquals("One moment.\n" to "old mill", read("One moment.\nSEARCH: old mill\nand more"))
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
    fun `a wish can come first, and only the sentence after it is for the user`() {
        for (first in listOf("WIKIPEDIA: Rafael Moneo", "**WIKIPEDIA:** Rafael Moneo", "\nWIKIPEDIA:\nRafael Moneo")) {
            val answer = "$first\n\nGive me a moment. SEA.\nHe was born"
            for (size in 1..answer.length) {
                val wish = SearchWish()
                assertEquals("Give me a moment. SEA.", answer.chunked(size).joinToString("") { wish.add(it) } + wish.end(), "$first, $size")
                assertEquals("Rafael Moneo" to true, wish.article to wish.hasText)
            }
        }
        val silent = SearchWish()
        assertEquals("", silent.add("WIKIPEDIA: Rafael Moneo") + silent.end())
        assertEquals(false, silent.hasText)
        assertEquals("Bye!" to null, read("THE-END:\nBye!"))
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

    @Test
    fun `signs for bold letters around a mark are taken out too, and others stay`() {
        for ((answer, left) in listOf("In Tudela.\n**FITTING: 1**" to "In Tudela.\n", "In **Tudela**." to "In **Tudela**.")) {
            for (size in 1..answer.length) assertEquals(left, read(*answer.chunked(size).toTypedArray()).first, "$size")
        }
    }
}
