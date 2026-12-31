package app.wikaiwalk.core.voice

import kotlin.test.Test
import kotlin.test.assertEquals

class ReadAloudTest {
    private fun check(language: String, vararg pairs: Pair<String, String>) =
        pairs.forEach { (written, spoken) -> assertEquals(spoken, ReadAloud.text(written, language), written) }

    @Test
    fun `two years are no division`() = check(
        "de",
        "Im Winter 1888/89 wurde gebaut." to "Im Winter 1888 und 1889 wurde gebaut.",
        "1888/1889" to "1888 und 1889",
        "Die Saison 1899/00." to "Die Saison 1899 und 1900.",
        "1914–1918 und 1939-45" to "1914 bis 1918 und 1939 bis 1945",
        "Zu 3/4 fertig, 24/7 offen, Akte 1888/12, Nr. 1888-05" to "Zu 3/4 fertig, 24/7 offen, Akte 1888/12, Nr. 1888-05",
        "Am 12/1888/89, Zug D1018/1019" to "Am 12/1888/89, Zug D1018/1019",
    )

    @Test
    fun `large numbers and decimals in German`() = check(
        "de",
        "Mit 1,9 Millionen Gästen" to "Mit 1 Komma 9 Millionen Gästen",
        "Mit 1.9 Millionen Gästen" to "Mit 1 Komma 9 Millionen Gästen",
        "3,14 Prozent und 2,05 Meter" to "3 Komma 1 4 Prozent und 2 Komma 0 5 Meter",
        "12.500 Menschen, 1.234.567,8 Liter" to "12500 Menschen, 1234567 Komma 8 Liter",
        "Es kostet 12,50 Euro, um 10.30 Uhr, am 1.9.1888 und am 1.9. auch." to "Es kostet 12,50 Euro, um 10.30 Uhr, am 1.9.1888 und am 1.9. auch.",
        "10–12 Meter, 1,5–2,5 km" to "10 bis 12 Meter, 1 Komma 5 bis 2 Komma 5 km",
        "In 1888, 1889 und 1890." to "In 1888, 1889 und 1890.",
    )

    @Test
    fun `large numbers and decimals in English`() = check(
        "en-US",
        "About 1.9 million people" to "About 1 point 9 million people",
        "About 1,9 million people" to "About 1 point 9 million people",
        "In 1888/89, 12,500 people" to "In 1888 and 1889, 12500 people",
        "It costs $3.50 or 3.50 euros at 10.30 am." to "It costs $3.50 or 3.50 euros at 10.30 am.",
        "Version 1.2.3" to "Version 1.2.3",
        "Built c. 1405, 10 × 12 m, 5 km²" to "Built around 1405, 10 by 12 m, 5 square kilometres",
        "It ended in 1999. 5 people came." to "It ended in 1999. 5 people came.",
    )

    @Test
    fun `short forms in German`() = check(
        "de",
        "800 v. Chr. und 450 n. Chr." to "800 vor Christus und 450 nach Christus",
        "Im 19. Jh. kamen ca. 5 Mio. Gäste, z. B. Maler." to "Im 19. Jahrhundert kamen circa 5 Millionen Gäste, zum Beispiel Maler.",
        "5 m³ und 2 Millionen m³" to "5 Kubikmeter und 2 Millionen Kubikmeter",
        "Auf 1200 m ü. M. gelegen" to "Auf 1200 Meter über Meer gelegen",
        "Er (* 12. Mai 1820; † 3. Juni 1888) malte." to "Er (geboren 12. Mai 1820; gestorben 3. Juni 1888) malte.",
        "Das war im 19. Jh." to "Das war im 19. Jh.",
        "Der Usaca. Und" to "Der Usaca. Und",
    )

    @Test
    fun `other languages`() {
        check("fr", "En 1888/89, 1,25 million, 12 500 personnes et 12\u202f500" to "En 1888 et 1889, 1 virgule 25 million, 12500 personnes et 12500")
        check("it", "1,9 milioni nel 1888/89" to "1 virgola 9 milioni nel 1888 e 1889")
        check("es", "1,9 millones" to "1 coma 9 millones")
        // Nobody has written down the words of this one. The years still are no division.
        check("ja", "1888/89 1,9 10–12" to "1888, 1889 1,9 10–12")
    }

    @Test
    fun `a text without numbers stays as it is`() {
        val text = "Look at the two cubes. They shine at night, don't they?"
        listOf("en", "de", "fr", "xx", "").forEach { assertEquals(text, ReadAloud.text(text, it)) }
    }
}
