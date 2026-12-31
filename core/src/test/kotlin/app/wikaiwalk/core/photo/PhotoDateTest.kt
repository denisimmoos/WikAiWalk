package app.wikaiwalk.core.photo

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PhotoDateTest {
    private val zone = ZoneId.of("Europe/Zurich")
    private val now = 1_800_000_000_000

    @Test
    fun `the date in the photo comes first, then that of the gallery, then that of the file`() {
        assertEquals(3L, PhotoDate(3, 2, 1).best(now))
        assertEquals(2L, PhotoDate(null, 2, 1).best(now))
        assertEquals(1L, PhotoDate(null, null, 1).best(now))
        assertNull(PhotoDate().best(now))
    }

    @Test
    fun `what can't be right is passed over`() {
        assertEquals(1L, PhotoDate(now + 90_000_000, 0, 1).best(now))
        assertNull(PhotoDate(null, 0, -1).best(now))
        // A scanned photo of the grandparents.
        assertEquals(-5L, PhotoDate(-5, 2, 1).best(now))
    }

    @Test
    fun `the words of a camera count in its own time zone, or else in that of the phone`() {
        fun read(text: String?, offset: String? = null) = PhotoDate.written(text, offset, zone)?.let { Instant.ofEpochMilli(it).toString() }
        assertEquals("2024-05-06T08:20:30Z", read("2024:05:06 10:20:30"))
        assertEquals("2024-05-06T01:20:30Z", read("2024:05:06 10:20:30", "+09:00"))
        assertEquals("2024-05-06T08:20:30Z", read("2024:05:06 10:20:30", "   :  "))
        assertNull(read("0000:00:00 00:00:00"))
        assertNull(read("yesterday"))
        assertNull(read(null))
    }

    @Test
    fun `nobody has taken a photo later than now`() {
        val day = LocalDate.of(2024, 5, 6)
        assertEquals(Instant.parse("2024-05-06T08:20:00Z").toEpochMilli(), PhotoDate.chosen(day, LocalTime.of(10, 20), zone, now))
        assertNull(PhotoDate.chosen(day, LocalTime.of(10, 20), zone, Instant.parse("2024-05-06T08:19:59Z").toEpochMilli()))
    }
}
