package app.wikaiwalk.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HighPanelTest {
    private val panel = HighPanel()

    private fun stays(place: String?, isTold: Boolean = false, isTour: Boolean = false) = panel.staysHigh(place, isTold, isTour)

    @Test
    fun `reading a place, then its story, until the story ends`() {
        assertTrue(stays("mill"))
        assertTrue(stays("mill"))
        assertTrue(stays("mill", isTold = true))
        assertFalse(stays("mill"))
    }

    @Test
    fun `small again when the place is closed or another one is open`() {
        stays("mill")
        assertFalse(stays(null))
        stays("mill")
        assertFalse(stays("bridge"))
        stays("mill", isTold = true)
        assertFalse(stays(null))
    }

    @Test
    fun `what the app opens high stays high while it is told`() {
        assertTrue(stays(null))
        panel.opensHigh("guide")
        assertTrue(stays("guide"))
        assertTrue(stays("guide", isTold = true))
        assertFalse(stays("guide"))
    }

    @Test
    fun `on a tour the next story goes on in the high panel`() {
        stays("mill", isTold = true, isTour = true)
        assertTrue(stays("mill", isTour = true))
        assertTrue(stays(null, isTour = true))
        assertTrue(stays("bridge", isTold = true, isTour = true))
        // The tour ends with its last story.
        assertFalse(stays(null))
    }

    @Test
    fun `on a tour a place that is only read makes the panel small when it closes`() {
        stays("mill", isTour = true)
        assertFalse(stays(null, isTour = true))
        stays("bridge", isTold = true, isTour = true)
        assertFalse(stays("mill", isTour = true))
    }
}
