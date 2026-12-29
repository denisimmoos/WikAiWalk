package app.wikaiwalk.core.places

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.search.KnownNames
import app.wikaiwalk.core.search.PlaceNames
import app.wikaiwalk.core.sights.CreditMeter
import app.wikaiwalk.core.sights.GeoapifyClient
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** A made-up hall in San Sebastián that has a new name. */
class NewNamesTest {
    private val http = FakeHttpClient()
    private val store = MemoryTextStore()
    private var now = 1_800_000_000_000
    private var key: ApiKey? = ApiKey.of("not-a-real-key-1234")
    private val clock = WallClock { now }
    private val hall = Article(9, "es", "Sala Vieja", 43.3172, -1.9821, "https://x/9", 1, wikidataId = "Q9")
    private val known = KnownNames(usual = setOf("Gran Teatro"), others = setOf("Sala Vieja", "Muelle 12", "Circo"))

    private fun names() = NewNames(PlaceNames(http), GeoapifyClient(http, CreditMeter(store, clock), FakeAllowance(CreditMeter.LIMIT), clock), store, clock) { key }

    private fun wikidata(aliases: String = """{"ca":[{"language":"ca","value":"Muelle 12"}],"es":[{"language":"es","value":"Circo"}]}""") =
        HttpAnswer(200, """{"entities":{"Q9":{"id":"Q9","labels":{"es":{"language":"es","value":"Gran Teatro"}},"aliases":$aliases}},"success":1}""")

    private fun nearby(vararg names: Pair<String?, Double>) = HttpAnswer(
        200,
        names.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}") { (name, meters) ->
            """{"type":"Feature","properties":{${name?.let { "\"name\":\"$it\"," }.orEmpty()}"lat":${43.3172 + meters / 111_195},"lon":-1.9821,"result_type":"amenity"}}"""
        },
    )

    @Test
    fun `finds the new name, asks once a month, and gives it again after a restart`() = runTest {
        http.add(wikidata())
        http.add(nearby("Blue Bar" to 5.0, null to 6.0, "Muelle 12" to 20.0))
        assertEquals("Muelle 12", names().of(hall))
        assertTrue("type=amenity" in http.requests[1] && "lat=43.3172" in http.requests[1], http.requests[1])
        now += 29 * 24 * 3_600_000L
        assertEquals("Muelle 12", names().of(hall))
        assertEquals(2, http.requests.size)
        now += 2 * 24 * 3_600_000L
        http.add(wikidata())
        http.add(nearby())
        assertNull(names().of(hall))
        assertNull(names().of(hall))
        assertEquals(4, http.requests.size)
    }

    @Test
    fun `a name far away doesn't count, and without other names no credit is spent`() = runTest {
        http.add(wikidata())
        http.add(nearby("Muelle 12" to 150.0))
        assertNull(names().of(hall))
        http.add(wikidata(aliases = "[]"))
        assertNull(names().of(hall.copy(id = 10)))
        assertEquals(3, http.requests.size)
    }

    @Test
    fun `without a key, a Wikidata number or an article nobody is asked`() = runTest {
        assertNull(names().of(hall.copy(wikidataId = null)))
        assertNull(names().of(hall.copy(facts = listOf("A hall."))))
        assertNull(names().of(hall.copy(isBroad = true)))
        key = null
        assertNull(names().of(hall))
        assertTrue(http.requests.isEmpty())
    }

    @Test
    fun `after a failure it asks again the next time`() = runTest {
        http.add(null)
        assertNull(names().of(hall))
        http.add(wikidata())
        http.add(HttpAnswer(500, ""))
        assertNull(names().of(hall))
        http.add(wikidata())
        http.add(nearby("Muelle 12" to 20.0))
        assertEquals("Muelle 12", names().of(hall))
    }

    @Test
    fun `only another name of the same place is new`() {
        assertEquals("MUELLE-12", newName("Sala Vieja", known, listOf("Blue Bar", "MUELLE-12")))
        assertNull(newName("Sala Vieja", known, listOf("Blue Bar")), "the bar next door")
        assertNull(newName("Sala Vieja", known, listOf("Muelle 12", "Sala Vieja")), "the old one is still there")
        assertNull(newName("Sala Vieja", known, listOf("Circo", "Gran Teatro")), "a translation")
        assertNull(newName("Muelle 12 (San Sebastián)", known, listOf("Muelle 12")))
        assertNull(newName("Kursaal", KnownNames(emptySet(), setOf("Kursaal Centre")), listOf("Kursaal Centre")), "a longer form")
    }
}
