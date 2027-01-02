package app.wikaiwalk.core.voice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReadAlongTest {
    private val follow = ReadAlong()

    private fun place(sentence: Int, top: Int, scroll: Int, length: Int = 60, progress: Float = 0f, end: Int = 3_000) =
        SpokenPlace(sentence, top.toFloat(), (top + length).toFloat(), progress, scroll, end, height = 500)

    @Test
    fun `each sentence moves to the same height, and the beginning and the end of the text stay at the edge`() {
        assertEquals(890, follow.target(place(1, 1_000, 600), 0))
        assertNull(follow.target(place(1, 1_000, 890), 0))
        assertNull(follow.target(place(0, 40, 0), 0))
        assertEquals(700, follow.target(place(9, 1_000, 600, end = 700), 0))
    }

    @Test
    fun `a sentence longer than the panel moves on while it is spoken`() {
        assertEquals(890, follow.target(place(1, 1_000, 0, length = 800), 0))
        assertEquals(1_440, follow.target(place(1, 1_000, 890, length = 800, progress = 1f), 0))
    }

    @Test
    fun `in the half panel the text stays until the voice comes near the edge`() {
        val calm = ReadAlong(movesEachSentence = false)
        assertNull(calm.target(place(1, 1_000, 900), 0))
        assertNull(calm.target(place(2, 1_230, 900), 0))
        assertEquals(1_181, calm.target(place(3, 1_291, 900), 0))
        // Cut off at the top, for example after "Repeat".
        assertEquals(890, calm.target(place(1, 1_000, 1_020), 0))
    }

    @Test
    fun `in the half panel a long sentence moves on before its end is out of sight`() {
        val calm = ReadAlong(movesEachSentence = false)
        assertNull(calm.target(place(1, 1_000, 890, length = 800, progress = 0.3f), 0))
        // What is spoken now is at 1,400 then, and was at the edge.
        assertEquals(1_165, calm.target(place(1, 1_000, 890, length = 800, progress = 0.5f), 0))
        assertNull(calm.target(place(1, 1_000, 1_440, length = 800, progress = 1f), 0))
    }

    @Test
    fun `whoever scrolls away is left alone until they want to go back`() {
        follow.onUserScroll(0)
        val away = place(1, 1_000, 0)
        assertTrue(follow.isAway(away))
        assertNull(follow.target(away, 60_000))
        follow.goBack()
        assertFalse(follow.isAway(away))
        assertEquals(890, follow.target(away, 60_000))
    }

    @Test
    fun `a small move holds the sentence, and the next one is followed again`() {
        follow.onUserScroll(0)
        val moved = place(1, 1_000, 700)
        assertFalse(follow.isAway(moved))
        assertNull(follow.target(moved, 5_000))
        assertNull(follow.target(moved, 6_000))
        assertEquals(950, follow.target(place(2, 1_060, 700), 7_000))
    }

    @Test
    fun `nothing moves between two strokes of the finger`() {
        follow.onUserScroll(1_000)
        assertNull(follow.target(place(1, 1_000, 700), 1_200))
        assertNull(follow.target(place(2, 1_060, 700), 2_400))
        // Now it is quiet. This sentence stays, and the next one moves.
        assertNull(follow.target(place(2, 1_060, 700), 2_500))
        assertEquals(1_010, follow.target(place(3, 1_120, 700), 2_800))
    }

    @Test
    fun `when the voice comes to what the user reads, the text follows again`() {
        follow.onUserScroll(0)
        assertNull(follow.target(place(1, 1_000, 1_500), 5_000))
        assertNull(follow.target(place(5, 1_520, 1_500), 9_000))
        assertEquals(1_690, follow.target(place(6, 1_800, 1_500), 12_000))
    }
}
