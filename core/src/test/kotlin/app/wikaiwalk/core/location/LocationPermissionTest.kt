package app.wikaiwalk.core.location

import kotlin.test.Test
import kotlin.test.assertEquals

class LocationPermissionTest {
    private fun permission(precise: Boolean = false, approximate: Boolean = false, explain: Boolean = false, asked: Boolean = false) =
        locationPermission(precise, approximate, explain, asked)

    @Test
    fun `every answer has its own result`() {
        assertEquals(LocationPermission.NotAsked, permission())
        assertEquals(LocationPermission.Denied, permission(explain = true, asked = true))
        assertEquals(LocationPermission.Blocked, permission(asked = true))
        assertEquals(LocationPermission.ApproximateOnly, permission(approximate = true, explain = true, asked = true))
        assertEquals(LocationPermission.Precise, permission(precise = true, approximate = true))
    }

    @Test
    fun `an earlier denial is known after a restart`() {
        assertEquals(LocationPermission.Denied, permission(explain = true, asked = false))
    }
}
