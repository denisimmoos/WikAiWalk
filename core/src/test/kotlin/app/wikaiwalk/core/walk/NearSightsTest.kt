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
    private var again = 5
    private fun open() = NearSights(store, { now }) { again }
    private val near = open()

    private fun article(id: Long, metersNorth: Double, isBroad: Boolean = false) =
        Article(id, "en", "Place $id", metersNorth / METERS, 8.0, "https://x", 1, isBroad = isBroad)

    private fun at(metersNorth: Double, accuracy: Double = 8.0) = Position(metersNorth / METERS, 8.0, accuracy, 0)

    @Test
    fun `a sight counts when the user comes near, and again after five minutes`() {
        val tower = listOf(article(1, 200.0))
        assertNull(near.at(at(0.0), tower))
        assertNull(near.at(at(145.0), tower))
        assertEquals(1, near.at(at(155.0), tower)?.id)
        now += 4 * 60_000
        assertNull(near.at(at(0.0), tower))
        assertNull(near.at(at(200.0), tower))
        // Also after the app was closed.
        assertNull(open().at(at(200.0), tower))
        assertNull(near.at(at(0.0), tower))
        now += 60_000
        assertEquals(1, near.at(at(200.0), tower)?.id)
    }

    @Test
    fun `who stays next to a sight has peace, also when the position jumps a little`() {
        val tower = listOf(article(1, 0.0))
        assertEquals(1, near.at(at(20.0), tower)?.id)
        repeat(120) {
            now += 30_000
            assertNull(near.at(at(if (it % 2 == 0) 45.0 else 55.0), tower))
        }
        assertNull(near.at(at(70.0), tower))
        assertEquals(1, near.at(at(20.0), tower)?.id)
    }

    @Test
    fun `who stays has peace also after a while without a good position, without articles or without the app`() {
        val tower = listOf(article(1, 0.0))
        assertEquals(1, near.at(at(20.0), tower)?.id)
        // Inside a house.
        now += 10 * 60_000
        assertNull(near.at(at(90.0, accuracy = 80.0), tower))
        now += 10 * 60_000
        assertNull(near.at(at(20.0), tower))
        // Wikipedia is asked again.
        assertNull(near.at(at(20.0), emptyList()))
        now += 10 * 60_000
        assertNull(near.at(at(20.0), tower))
        // The app was closed, for example overnight in the hotel.
        now += 26 * 3_600_000
        assertNull(open().at(at(20.0), tower))
        assertNull(open().at(at(300.0), emptyList()))
        assertEquals(1, open().at(at(20.0), tower)?.id)
    }

    @Test
    fun `the same sight in another language is no news`() {
        assertEquals(1, near.at(at(20.0), listOf(article(1, 0.0).copy(wikidataId = "Q1")))?.id)
        now += 10 * 60_000
        assertNull(near.at(at(20.0), listOf(article(2, 0.0).copy(language = "de", wikidataId = "Q1"))))
    }

    @Test
    fun `the user chooses how soon it counts again`() {
        val tower = listOf(article(1, 0.0))
        for (minutes in NearSights.AGAIN_AFTER_MINUTES) {
            again = minutes
            now += 48 * 3_600_000
            assertEquals(1, near.at(at(0.0), tower)?.id)
            assertNull(near.at(at(200.0), tower))
            now += minutes * 60_000L - 1
            assertNull(near.at(at(0.0), tower), "$minutes")
            now += 1
            assertEquals(1, near.at(at(0.0), tower)?.id, "$minutes")
            assertNull(near.at(at(200.0), tower))
        }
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
        store.write("near-here.txt", "nonsense\n1 x en:1\n0.0 8.0")
        assertEquals(1, open().at(at(0.0), listOf(article(1, 0.0)))?.id)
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
