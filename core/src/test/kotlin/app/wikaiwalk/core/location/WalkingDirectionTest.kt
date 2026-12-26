package app.wikaiwalk.core.location

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WalkingDirectionTest {
    private val direction = WalkingDirection()
    private var time = 0L
    private var east = 0.0
    private var north = 0.0

    /** Two seconds of walking. Some phones know the [course] and others don't. */
    private fun walk(towards: Double, meters: Double = 2.6, accuracy: Double = 5.0, noise: Double = 0.0, course: Course? = null) {
        val angle = Math.toRadians(towards)
        east += sin(angle) * meters
        north += cos(angle) * meters
        time += 2000
        direction.on(
            Position(
                43.3172 + (north + Random(time).nextDouble(-1.0, 1.0) * noise) / 111_195,
                -1.9821 + (east + Random(time + 1).nextDouble(-1.0, 1.0) * noise) / 111_195 / cos(Math.toRadians(43.3172)),
                accuracy, time, course,
            ),
        )
    }

    private fun assertNear(wanted: Double, tolerance: Double = 12.0) {
        val now = direction.degrees
        assertTrue(now != null && abs(turn(now, wanted)) <= tolerance, "$now instead of $wanted")
    }

    @Test
    fun `whoever has not walked yet has no direction`() {
        repeat(20) { walk(0.0, meters = 0.0, noise = 3.0) }
        assertNull(direction.degrees)
    }

    @Test
    fun `it comes from the phone, or else from the way`() {
        walk(90.0, course = Course(90.0, 1.3))
        assertNear(90.0, 0.1)
        repeat(20) { walk(180.0) }
        assertNear(180.0)
    }

    @Test
    fun `whoever stands still keeps the last direction`() {
        repeat(3) { walk(200.0, course = Course(200.0, 1.3)) }
        repeat(30) { walk(0.0, meters = 0.0, noise = 10.0, course = Course(it * 12.0, 0.1)) }
        assertNear(200.0, 0.1)
    }

    @Test
    fun `after standing for a minute, the direction no longer counts for left and right`() {
        repeat(3) { walk(200.0, course = Course(200.0, 1.3)) }
        assertNear(200.0, 0.1)
        assertEquals(direction.degrees, direction.fresh(time))
        repeat(29) { walk(0.0, meters = 0.0, course = Course(null, 0.0)) }
        assertEquals(direction.degrees, direction.fresh(time))
        repeat(3) { walk(0.0, meters = 0.0, course = Course(null, 0.0)) }
        assertNull(direction.fresh(time))
        walk(20.0, course = Course(200.0, 1.3))
        assertNear(200.0, 0.1)
        assertEquals(direction.degrees, direction.fresh(time))
    }

    @Test
    fun `small changes and one wrong direction don't turn the map`() {
        repeat(3) { walk(90.0, course = Course(90.0, 1.3)) }
        val seen = mutableSetOf(direction.degrees)
        for (wrong in listOf(97.0, 84.0, 270.0, 95.0, 88.0, 0.0, 92.0)) {
            walk(90.0, course = Course(wrong, 1.3))
            seen += direction.degrees
        }
        assertEquals(setOf<Double?>(90.0), seen)
    }

    @Test
    fun `at a corner it follows within a few seconds, also over north`() {
        repeat(3) { walk(350.0, course = Course(350.0, 1.3)) }
        repeat(2) { walk(80.0, course = Course(80.0, 1.3)) }
        assertNear(80.0, 1.0)
        repeat(3) { walk(350.0, course = Course(350.0, 1.3)) }
        repeat(4) { walk(20.0, course = Course(20.0, 1.3)) }
        assertNear(20.0, 10.0)
    }

    @Test
    fun `a rough position says nothing`() {
        repeat(20) { walk(90.0, accuracy = 50.0, course = Course(90.0, 1.3)) }
        assertNull(direction.degrees)
    }

    @Test
    fun `without the phone's help, slow walkers and a noisy position work too`() {
        repeat(60) { walk(45.0, meters = 1.6, noise = 3.0) }
        assertNear(45.0, 30.0)
    }

    @Test
    fun `a phone that always reports no speed works too`() {
        repeat(40) { walk(120.0, course = Course(null, 0.0)) }
        assertNear(120.0)
    }

    @Test
    fun `it turns the short way round`() {
        assertEquals(20.0, turn(350.0, 10.0), 0.001)
        assertEquals(-20.0, turn(10.0, 350.0), 0.001)
        assertEquals(-90.0, turn(720.0, 270.0), 0.001)
    }
}
