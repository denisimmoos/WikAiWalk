package app.wikaiwalk.core.walk

import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NearSightsTest {
    private var now = 1_000_000_000_000L
    private val store = MemoryTextStore()
    private val near = NearSights(store) { now }

    private fun article(id: Long, metersNorth: Double, isBroad: Boolean = false) =
        Article(id, "en", "Place $id", metersNorth / METERS, 8.0, "https://x", 1, isBroad = isBroad)

    private fun at(metersNorth: Double, accuracy: Double = 8.0) = Position(metersNorth / METERS, 8.0, accuracy, 0)

    @Test
    fun `a sight counts when the user comes near, and only once a day`() {
        val tower = listOf(article(1, 200.0))
        assertNull(near.at(at(0.0), tower))
        assertNull(near.at(at(145.0), tower))
        assertEquals(1, near.at(at(155.0), tower)?.id)
        now += 2 * 3_600_000
        assertNull(near.at(at(200.0), tower))
        // Also after the app was closed.
        assertNull(NearSights(store) { now }.at(at(200.0), tower))
        now += 23 * 3_600_000
        assertEquals(1, near.at(at(200.0), tower)?.id)
    }

    @Test
    fun `sights that stand together are one signal, and the next one waits a minute`() {
        val square = listOf(article(1, 20.0), article(2, 10.0), article(3, 90.0))
        assertEquals(2, near.at(at(0.0), square)?.id)
        now += 30_000
        assertNull(near.at(at(60.0), square))
        now += 30_000
        assertEquals(3, near.at(at(60.0), square)?.id)
        now += 60_000
        assertNull(near.at(at(15.0), square))
    }

    @Test
    fun `towns and a vague position are no news`() {
        assertNull(near.at(at(0.0), listOf(article(1, 0.0, isBroad = true))))
        assertNull(near.at(at(0.0, accuracy = 80.0), listOf(article(2, 0.0))))
        assertEquals(2, near.at(at(0.0), listOf(article(1, 0.0, isBroad = true), article(2, 10.0)))?.id)
    }

    @Test
    fun `a broken file and a clock that was set back silence nothing`() {
        store.write("near.txt", "nonsense\nen:1 ${now + 5 * 3_600_000}\n")
        assertEquals(1, NearSights(store) { now }.at(at(0.0), listOf(article(1, 0.0)))?.id)
    }

    @Test
    fun `a rest is long after half an hour in one place`() {
        val rest = Rest { now }
        rest.onPosition(at(0.0))
        now += 29 * 60_000
        rest.onPosition(at(90.0))
        assertFalse(rest.isLong)
        now += 60_000
        assertTrue(rest.isLong)
        rest.onPosition(at(150.0))
        assertFalse(rest.isLong)
        now += 30 * 60_000
        assertTrue(rest.isLong)
        rest.onUsed()
        assertFalse(rest.isLong)
    }

    private companion object {
        const val METERS = 111_195.0
    }
}
