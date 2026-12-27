package app.wikaiwalk.core.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SentenceStartTest {
    private val part = "It is ancient. The mill, which stands here, was built in 1890, and it burned down twice. Look higher. There is a bell."

    /** Sounds and pauses take turns, beginning with a pause. */
    private fun wav(vararg millis: Int, rate: Int = 24_000, length: Int? = null): ByteArray {
        val samples = millis.flatMapIndexed { index, time ->
            List(rate / 1000 * time) { if (index % 2 == 0) (it % 3) - 1 else (9000 * sin(2 * PI * 180 * it / rate)).toInt() }
        }
        return ByteBuffer.allocate(44 + 2 * samples.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()).putInt(36 + 2 * samples.size).put("WAVEfmt ".toByteArray()).putInt(16)
            putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
            put("data".toByteArray()).putInt(length ?: (2 * samples.size))
            samples.forEach { putShort(it.toShort()) }
        }.array()
    }

    // The second sentence has three commas: 1000 to 7550. Then "Look higher." from 8000, and the bell from 9050.
    private val sound = wav(100, 800, 400, 700, 200, 1000, 250, 1500, 250, 2500, 400, 650, 400, 1000, 200)

    private fun at(millis: Long, wav: ByteArray = sound) = soundOf(wav)?.let { sentenceStart(part, it, millis) }

    @Test
    fun `the cut sentence begins after the pause before it, not after a comma`() {
        assertEquals(SentenceStart(0, 0), at(500))
        for (cut in listOf(1400L, 2500L, 4000L, 7400L)) assertEquals(SentenceStart(1, 1240), at(cut), "$cut")
        assertEquals(SentenceStart(2, 8040), at(8300))
        assertEquals(SentenceStart(3, 9090), at(10_000))
    }

    @Test
    fun `between two sentences nothing is said twice`() {
        assertEquals(SentenceStart(1, 1240), at(1000))
        assertEquals(SentenceStart(4, 10_300), at(10_300), "the part is over")
    }

    @Test
    fun `a sentence without a pause before it belongs to the one before`() {
        assertEquals(SentenceStart(1, 1240), at(8300, wav(100, 800, 400, 7100, 400, 1000, 200)))
        assertEquals(SentenceStart(0, 0), at(5000, wav(100, 9000, 100)))
    }

    @Test
    fun `odd files don't break it`() {
        assertEquals(SentenceStart(1, 1240), at(4000, wav(100, 800, 400, 700, 200, 1000, 250, 1500, 250, 2500, 400, 650, 400, 1000, 200, length = -1)))
        assertEquals(SentenceStart(0, 0), at(4000, wav(9000)))
        assertNull(at(100, wav(100, 800).copyOf(30)))
        assertNull(at(100, ByteArray(0)))
        assertNull(at(100, "This is no sound at all, but a text.".toByteArray()))
        assertEquals(SentenceStart(0, 0), at(100, wav()))
    }
}
