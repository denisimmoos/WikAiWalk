package app.wikaiwalk.core.location

import kotlin.test.Test
import kotlin.test.assertEquals

class DistanceTest {
    @Test
    fun `known distances`() {
        assertEquals(0.0, distanceMeters(43.0, -2.0, 43.0, -2.0))
        // One degree of latitude is about 111.2 km everywhere, one of longitude shrinks towards the poles.
        assertEquals(111_195.0, distanceMeters(0.0, 0.0, 1.0, 0.0), 1.0)
        assertEquals(55_597.0, distanceMeters(60.0, 0.0, 60.0, 1.0), 5.0)
        assertEquals(22.2, distanceMeters(0.0, 179.9999, 0.0, -179.9999), 0.1)
    }
}
