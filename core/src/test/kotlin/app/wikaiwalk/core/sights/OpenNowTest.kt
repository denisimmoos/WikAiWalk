package app.wikaiwalk.core.sights

import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OpenNowTest {
    /** The 4th of January 2027 is a Monday. */
    private fun at(day: Int, hour: Int, minute: Int = 0): LocalDateTime = LocalDateTime.of(2027, 1, day, hour, minute)
    private fun open(day: Int, hour: Int, minute: Int = 0) = OpenNow.Open(at(day, hour, minute))
    private fun closed(day: Int, hour: Int, minute: Int = 0) = OpenNow.Closed(at(day, hour, minute))

    @Test
    fun `says until when it is open, and when it opens again`() {
        val hours = "Mo-Fr 08:00-12:00,14:00-18:30; Sa 09:00-13:00; PH off"
        assertEquals(closed(4, 8), openNow(hours, at(4, 7, 59)))
        assertEquals(open(4, 12), openNow(hours, at(4, 8)))
        assertEquals(closed(4, 14), openNow(hours, at(4, 12)))
        assertEquals(open(4, 18, 30), openNow(hours, at(4, 18, 29)))
        assertEquals(closed(5, 8), openNow(hours, at(4, 19)))
        assertEquals(closed(11, 8), openNow(hours, at(9, 13)))
    }

    @Test
    fun `goes on after midnight, also from Sunday to Monday`() {
        assertEquals(open(10, 2), openNow("Fr-Sa 18:00-02:00", at(9, 20)))
        assertEquals(open(10, 2), openNow("Fr-Sa 18:00-02:00", at(10, 1)))
        assertEquals(closed(15, 18), openNow("Fr-Sa 18:00-02:00", at(10, 2)))
        assertEquals(open(11, 3), openNow("Sa-Su 20:00-27:00", at(11, 1)))
        assertEquals(open(5, 6), openNow("Mo 08:00-24:00; Tu 00:00-06:00", at(4, 23)))
    }

    @Test
    fun `knows what never closes and what never opens`() {
        assertEquals(OpenNow.Always, openNow("24/7", at(4, 3)))
        assertEquals(OpenNow.Always, openNow("Mo-Su 00:00-24:00", at(4, 3)))
        assertEquals(OpenNow.Always, openNow("00:00-24:00", at(10, 23, 59)))
        assertEquals(OpenNow.Closed(null), openNow("off", at(4, 12)))
    }

    @Test
    fun `a later rule counts for its days, and days can be a list or go around the weekend`() {
        val hours = "Mo-Su 09:00-20:00; Su,PH 10:00-14:00; We off"
        assertEquals(open(10, 14), openNow(hours, at(10, 12)))
        assertEquals(closed(7, 9), openNow(hours, at(6, 12)))
        assertEquals(open(4, 18), openNow("Sa - Mo, We 9:00 - 18:00", at(4, 12)))
        assertEquals(closed(6, 9), openNow("Sa-Mo,We 09:00-18:00", at(5, 12)))
    }

    @Test
    fun `what it doesn't understand for sure stays open`() {
        for (hours in listOf(
            "", "PH 10:00-12:00", "Mo-Fr 09:00-18:00 \"only in summer\"", "Apr-Oct: Mo-Su 10:00-18:00", "Mo-Fr sunrise-sunset", "Mo-Fr 18:00+", "SH Mo-Fr 10:00-12:00",
            "Mo[1] 10:00-12:00", "Mo-Fr 08:00-12:00, We 14:00-18:00", "Mo-Fr 08:00-12:00 || \"call us\"", "Mo 08:00-12:00; Mo 14:00-18:00", "Mo-Fr 31:00-32:00", "Mo-Fr",
        )) assertNull(openNow(hours, at(4, 12)), hours)
    }
}
