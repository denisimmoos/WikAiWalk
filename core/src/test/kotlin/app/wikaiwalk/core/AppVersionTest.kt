package app.wikaiwalk.core

import kotlin.test.Test
import kotlin.test.assertEquals

class AppVersionTest {
    @Test
    fun `label names the version and the build`() {
        assertEquals("broken on purpose", AppVersion(name = "0.1.0", code = 7).label)
    }
}
