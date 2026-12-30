package app.wikaiwalk.core.location

import kotlin.test.Test
import kotlin.test.assertEquals

class LengthTest {
    private fun text(length: Length) = "${if (length.hasDecimal) length.amount else length.amount.toInt()} ${length.unit}"

    @Test
    fun `short ways are in metres or feet, long ones in kilometres or miles`() {
        val expected = mapOf(
            0.0 to ("0 Metres" to "0 Feet"),
            228.4 to ("228 Metres" to "750 Feet"),
            303.0 to ("303 Metres" to "990 Feet"),
            304.0 to ("304 Metres" to "0.2 Miles"),
            999.4 to ("999 Metres" to "0.6 Miles"),
            999.6 to ("1.0 Kilometres" to "0.6 Miles"),
            1_170.0 to ("1.2 Kilometres" to "0.7 Miles"),
            9_960.0 to ("10 Kilometres" to "6.2 Miles"),
            25_400.0 to ("25 Kilometres" to "16 Miles"),
        )
        for ((meters, texts) in expected) {
            assertEquals(texts.first, text(lengthOf(meters, Distances.Kilometres)))
            assertEquals(texts.second, text(lengthOf(meters, Distances.Miles)))
        }
    }

    @Test
    fun `what was walked is always in kilometres or miles`() {
        assertEquals("0.2 Kilometres", text(walkedLength(230.0, Distances.Kilometres)))
        assertEquals("0.1 Miles", text(walkedLength(230.0, Distances.Miles)))
        assertEquals("12 Kilometres", text(walkedLength(12_300.0, Distances.Kilometres)))
    }
}
