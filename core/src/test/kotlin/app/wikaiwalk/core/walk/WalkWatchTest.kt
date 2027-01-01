package app.wikaiwalk.core.walk

import app.wikaiwalk.core.location.Course
import app.wikaiwalk.core.location.Position
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WalkWatchTest {
    private var now = 0L
    private var meters = 0.0
    private val watch = WalkWatch { now }

    /** With a position every [step] seconds. */
    private fun move(metersPerSecond: Double, seconds: Int, step: Int = 10, hasSpeed: Boolean = true) = repeat(seconds / step) {
        now += step * 1_000L
        meters += metersPerSecond * step
        watch.onPosition(Position(47.0 + meters / 111_195, 8.0, 8.0, now, if (hasSpeed) Course(0.0, metersPerSecond) else null))
    }

    @Test
    fun `an app that was only opened at home stops after ten minutes`() {
        move(0.0, 590)
        assertFalse(watch.isOver)
        move(0.0, 20)
        assertTrue(watch.isOver)
    }

    @Test
    fun `whoever has walked can sit down for half an hour`() {
        move(1.3, 300)
        move(0.0, 28 * 60)
        assertFalse(watch.isOver)
        move(0.0, 180)
        assertTrue(watch.isOver)
    }

    @Test
    fun `a slow walk never ends it`() = repeat(180) {
        move(0.5, 60)
        assertFalse(watch.isOver)
    }

    @Test
    fun `a ride is noticed, also when the phone doesn't know its speed`() {
        move(1.3, 60)
        assertFalse(watch.isRiding)
        move(14.0, 40, hasSpeed = false)
        assertTrue(watch.isRiding)
    }

    @Test
    fun `running and cycling slowly are no ride, and a jump of the position isn't one either`() {
        move(5.5, 600)
        move(300.0, 10, hasSpeed = false)
        move(1.3, 60, hasSpeed = false)
        assertFalse(watch.isRiding)
    }

    @Test
    fun `a red light doesn't end a ride, but a walk after it does`() {
        move(14.0, 120)
        move(0.0, 60, step = 60)
        assertTrue(watch.isRiding)
        move(14.0, 60, step = 60)
        move(1.3, 120, step = 60)
        assertFalse(watch.isRiding)
        assertFalse(watch.isOver)
    }

    @Test
    fun `after half an hour on a ride it is over, unless the app is used`() {
        move(14.0, 20 * 60)
        watch.onUsed()
        move(14.0, 20 * 60)
        assertEquals(true to false, watch.isRiding to watch.isOver)
        move(14.0, 11 * 60)
        assertTrue(watch.isOver)
    }
}
