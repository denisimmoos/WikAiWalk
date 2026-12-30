package app.wikaiwalk.core.walk

import app.wikaiwalk.core.location.Course
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.photo.metersTo
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class WayTest {
    private var millis = 0L
    private val meter = 1 / 111_195.0

    /** On the equator, [north] and [east] are metres. */
    private fun WayTracker.at(north: Double, east: Double = 0.0, accuracy: Double = 5.0, seconds: Int = 10, course: Course? = null) =
        on(Position(north * meter, 10 + east * meter, accuracy, millis.also { millis += seconds * 1_000 }, course = course))

    @Test
    fun `a straight walk has a point about every ten metres and the right length`() {
        val tracker = WayTracker()
        for (i in 0..100) tracker.at(i * 13.0)
        assertEquals(1, tracker.way.lines.size)
        assertTrue(tracker.meters in 1_250.0..1_310.0, "${tracker.meters}")
        assertTrue(tracker.way.spots.size in 90..101)
    }

    @Test
    fun `positions that wander while the user stands add almost nothing`() {
        val random = Random(1)
        val tracker = WayTracker()
        repeat(600) { tracker.at(random.nextGaussian() * 6, random.nextGaussian() * 6, accuracy = 10.0, course = null) }
        assertTrue(tracker.meters < 40, "${tracker.meters}")
    }

    @Test
    fun `a noisy walk is only a little longer than the real one`() {
        val random = Random(2)
        val tracker = WayTracker()
        repeat(400) { tracker.at(it * 2.6 + random.nextGaussian() * 5, random.nextGaussian() * 5, accuracy = 8.0, seconds = 2) }
        assertTrue(tracker.meters in 950.0..1_250.0, "${tracker.meters}")
    }

    @Test
    fun `inexact positions and single jumps are left out`() {
        val tracker = WayTracker()
        tracker.at(0.0)
        tracker.at(500.0, accuracy = 80.0)
        tracker.at(5_000.0)
        tracker.at(15.0)
        assertTrue(tracker.way.spots.all { it.latitude < 20 * meter }, "${tracker.way}")
        assertTrue(tracker.meters < 20, "${tracker.meters}")
    }

    @Test
    fun `without a position for a while there is a gap that doesn't count`() {
        val tracker = WayTracker()
        tracker.at(0.0)
        tracker.at(20.0)
        millis += 5 * 60_000
        tracker.at(400.0)
        tracker.at(420.0)
        assertEquals(2, tracker.way.lines.size)
        assertTrue(tracker.meters < 45, "${tracker.meters}")
    }

    @Test
    fun `a pause is a gap, but not for somebody who stayed there`() {
        val tracker = WayTracker()
        tracker.at(0.0)
        tracker.at(40.0)
        val end = tracker.way.spots.last().latitude / meter
        tracker.rest()
        tracker.at(end + 3)
        tracker.at(end + 30)
        assertEquals(1, tracker.way.lines.size)
        tracker.rest()
        tracker.at(300.0)
        assertEquals(2, tracker.way.lines.size)
    }

    @Test
    fun `goes on with a way from a file`() {
        val before = WayTracker()
        before.at(0.0)
        before.at(50.0)
        val after = WayTracker(before.way, before.meters)
        after.at(500.0)
        after.at(520.0)
        assertEquals(2, after.way.lines.size)
        assertTrue(after.meters > before.meters)
    }

    @Test
    fun `a very long way stays small and keeps its length`() {
        val tracker = WayTracker()
        for (i in 0..12_000) tracker.at(i * 12.0)
        assertTrue(tracker.way.spots.size <= WayTracker.MOST_POINTS)
        assertTrue(tracker.meters in 143_000.0..144_100.0, "${tracker.meters}")
    }

    @Test
    fun `is saved small and exact, also in the south and the west`() {
        assertEquals("_p~iF~ps|U_ulLnnqC_mqNvxq`@", lineToText(listOf(Spot(38.5, -120.2), Spot(40.7, -120.95), Spot(43.252, -126.453))))
        val way = Way(listOf(listOf(Spot(-33.85678, 151.21530), Spot(-33.85690, 151.21544)), listOf(Spot(52.5, -13.4), Spot(-89.9, 179.99999))))
        val back = Json.decodeFromString<Way>(Json.encodeToString(way))
        assertEquals(listOf(2, 2), back.lines.map { it.size })
        for ((old, new) in way.spots.zip(back.spots)) assertTrue(old.metersTo(new) < 1.5)
    }

    @Test
    fun `a broken line gives what can be read`() {
        assertEquals(1, textToLine("_p~iF~ps|U_ulL").size)
        assertEquals(emptyList(), textToLine("\u0001 äö"))
        assertEquals(emptyList(), textToLine("~~~~~~~~~~~~~~~~~~~~"))
    }
}
