package app.wikaiwalk.core.wiki

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CountriesTest {
    private val countries = Countries()

    @Test
    fun `knows the country of places all over the world`() {
        for ((point, code) in mapOf(
            (48.8584 to 2.2945) to "FR", (46.948 to 7.447) to "CH", (52.52 to 13.405) to "DE", (40.4168 to -3.7038) to "ES",
            (41.9 to 12.5) to "IT", (55.676 to 12.568) to "DK", (64.147 to -21.94) to "IS", (38.7223 to -9.1393) to "PT",
            (40.7128 to -74.006) to "US", (21.307 to -157.858) to "US", (61.218 to -149.9) to "US", (45.4215 to -75.6972) to "CA",
            (19.4326 to -99.1332) to "MX", (-22.9519 to -43.2105) to "BR", (-54.8 to -68.3) to "AR", (-13.1631 to -72.545) to "PE",
            (35.6586 to 139.7454) to "JP", (39.9163 to 116.3972) to "CN", (28.6129 to 77.2295) to "IN", (1.2834 to 103.8607) to "SG",
            (-33.8568 to 151.2153) to "AU", (-36.8485 to 174.7633) to "NZ", (-18.1416 to 178.4419) to "FJ", (30.0444 to 31.2357) to "EG",
            (-33.9249 to 18.4241) to "ZA", (-1.2921 to 36.8219) to "KE", (14.6937 to -17.4441) to "SN", (25.1972 to 55.2744) to "AE",
            (41.0086 to 28.9802) to "TR", (28.2916 to -16.6291) to "ES", (-21.1151 to 55.5364) to "FR", (4.1755 to 73.5093) to "MV",
            (64.1814 to -51.6941) to "GL", (22.2783 to 114.1747) to "HK", (42.6629 to 21.1655) to "XK", (35.8989 to 14.5146) to "MT",
        )) {
            assertEquals(code, countries.at(point.first, point.second).firstOrNull(), "$point")
        }
    }

    @Test
    fun `next to a border it names both sides, and far from it only one`() {
        assertEquals(setOf("DE", "FR"), countries.at(48.573, 7.801).toSet())
        assertEquals(setOf("CH", "DE", "FR"), countries.at(47.59, 7.589).toSet())
        assertEquals(setOf("IT", "VA"), countries.at(41.9022, 12.4539).toSet())
        assertEquals(listOf("CH"), countries.at(46.8, 8.2))
    }

    @Test
    fun `a pier belongs to its country, and the open sea to none`() {
        assertEquals(listOf("GB"), countries.at(51.51, 0.75).take(1))
        assertEquals(listOf("FJ"), countries.at(-16.8, 179.99).take(1))
        for ((north, east) in listOf(45.0 to -40.0, 0.0 to 0.0, -40.0 to -120.0, 89.9 to 10.0)) {
            assertTrue(countries.at(north, east).isEmpty(), "$north $east")
        }
    }
}
