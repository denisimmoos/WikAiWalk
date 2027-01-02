package app.wikaiwalk.core

import kotlin.test.Test
import kotlin.test.assertEquals

class PanelDropTest {
    private fun drop(from: Int, at: Int, velocity: Int = 0, edges: List<Float> = listOf(700f, 400f, 200f)) =
        stepAfterDrop(from, edges, at.toFloat(), velocity.toFloat(), far = 40f, thrown = 600f)

    @Test
    fun `a short pull goes back, a longer one to the next step`() {
        assertEquals(1, drop(1, 430))
        assertEquals(0, drop(1, 450))
        assertEquals(1, drop(1, 370))
        assertEquals(2, drop(1, 350))
        assertEquals(1, drop(2, 250))
        assertEquals(1, drop(2, 430))
    }

    @Test
    fun `a long pull passes a step`() {
        assertEquals(0, drop(2, 500))
        assertEquals(2, drop(0, 300))
    }

    @Test
    fun `a throw counts, however short it is, and ends at the last step`() {
        assertEquals(0, drop(1, 405, 900))
        assertEquals(2, drop(1, 395, -900))
        assertEquals(0, drop(0, 700, 900))
        assertEquals(1, drop(1, 395, -900, listOf(700f, 400f)))
    }
}
