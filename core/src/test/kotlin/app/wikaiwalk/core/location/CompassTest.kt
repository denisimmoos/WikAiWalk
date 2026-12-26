package app.wikaiwalk.core.location

import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

class CompassTest {
    /** The phone of a user who looks to [degrees]. [tilt] 0 lies flat, 90 stands upright, more leans over the user. */
    private fun phone(degrees: Double, tilt: Double): FloatArray {
        val a = Math.toRadians(degrees)
        val t = Math.toRadians(tilt)
        val right = listOf(cos(a), -sin(a), 0.0)
        val top = listOf(sin(a) * cos(t), cos(a) * cos(t), sin(t))
        val front = listOf(-sin(a) * sin(t), -cos(a) * sin(t), cos(t))
        return FloatArray(9) { listOf(right, top, front)[it % 3][it / 3].toFloat() }
    }

    @Test
    fun `the direction is the same however the phone is held`() {
        for (degrees in listOf(0.0, 75.0, 180.0, 290.0)) for (tilt in listOf(0.0, 40.0, 90.0, 110.0)) {
            val seen = assertNotNull(lookingDirection(phone(degrees, tilt), 0))
            assertEquals(0.0, turn(degrees, seen), 0.01, "$degrees at $tilt")
        }
    }

    @Test
    fun `a turned screen counts from its own top`() {
        // Flat on the table: the phone's right side is the top of the screen after one quarter turn.
        assertEquals(90.0, assertNotNull(lookingDirection(phone(0.0, 0.0), 1)), 0.01)
        assertEquals(180.0, assertNotNull(lookingDirection(phone(0.0, 0.0), 2)), 0.01)
        assertEquals(270.0, assertNotNull(lookingDirection(phone(0.0, 0.0), 3)), 0.01)
    }

    @Test
    fun `without a level part there is no direction`() {
        assertNull(lookingDirection(phone(30.0, 135.0 + 180.0), 0))
    }

    @Test
    fun `a trembling compass stays calm, also around north`() = runTest {
        val told = List(200) { if (it % 2 == 0) 357.0 else 3.0 }.asFlow().calm().toList()
        assertTrue(told.size <= 3, "$told")
    }

    @Test
    fun `it follows a turn quickly and the short way`() = runTest {
        val told = (List(5) { 350.0 } + List(20) { 80.0 }).asFlow().calm().toList()
        assertEquals(80.0, told.last(), 6.0)
        assertTrue(told.none { it in 100.0..340.0 }, "$told")
    }
}
