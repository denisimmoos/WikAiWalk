package app.wikaiwalk.core.voice

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StuckSpotTest {
    @Test
    fun `it goes on twice from the same spot, and again as often once the story has moved`() {
        val stuck = StuckSpot()
        assertTrue(stuck.mayGoOn(0, 300))
        assertTrue(stuck.mayGoOn(0, 300))
        assertFalse(stuck.mayGoOn(0, 300))
        assertTrue(stuck.mayGoOn(0, 400))
        assertTrue(stuck.mayGoOn(1, 400))
        assertTrue(stuck.mayGoOn(1, 400))
        assertFalse(stuck.mayGoOn(1, 400))
    }
}
