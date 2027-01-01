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
    /** The phone of a user who looks to [degrees]. [tilt] 0 lies flat, 90 stands upright, more leans over the user. [roll] tips it to a side. */
    private fun phone(degrees: Double, tilt: Double, roll: Double = 0.0): FloatArray {
        val a = Math.toRadians(degrees)
        val t = Math.toRadians(tilt)
        val r = Math.toRadians(roll)
        val levelRight = listOf(cos(a), -sin(a), 0.0)
        val levelTop = listOf(sin(a) * cos(t), cos(a) * cos(t), sin(t))
        val right = List(3) { levelRight[it] * cos(r) + levelTop[it] * sin(r) }
        val top = List(3) { levelTop[it] * cos(r) - levelRight[it] * sin(r) }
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
    fun `an upright phone that is tipped to a side still looks the same way`() {
        for (degrees in listOf(10.0, 200.0)) for (roll in listOf(-40.0, -15.0, 25.0, 60.0)) {
            val seen = assertNotNull(lookingDirection(phone(degrees, 90.0, roll), 0))
            assertEquals(0.0, turn(degrees, seen), 0.01, "$degrees tipped by $roll")
        }
    }

    @Test
    fun `on its side there is no direction, until the screen turns too`() {
        assertNull(lookingDirection(phone(30.0, 90.0, 90.0), 0))
        assertEquals(30.0, assertNotNull(lookingDirection(phone(30.0, 90.0, 90.0), 1)), 0.01)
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

    /** Readings of a minute while the phone swings with every step. It shows what the map does then. */
    @Test
    fun `the swinging hand of someone who walks doesn't turn the map`() = runTest {
        for (swing in listOf(4.0, 8.0)) {
            val readings = List(1000) { (90 + swing * kotlin.math.sin(2 * Math.PI * 0.9 * it * 0.06)).mod(360.0) }
            var turn = 90.0
            var turns = 0
            readings.asFlow().calm().toList().forEach { looksTo ->
                val next = steadyTurn(turn, looksTo)
                if (next != turn) turns++
                turn = next
            }
            assertEquals(0, turns, "with a swing of $swing degrees")
        }
    }

    @Test
    fun `the map follows a real turn, also over north`() {
        assertEquals(357.0, steadyTurn(357.0, 3.0))
        assertEquals(10.0, steadyTurn(357.0, 10.0))
    }
}
