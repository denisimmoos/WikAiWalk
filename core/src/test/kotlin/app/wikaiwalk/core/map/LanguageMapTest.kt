package app.wikaiwalk.core.map

import app.wikaiwalk.core.wiki.offeredLanguages
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class LanguageMapTest {
    private val style = """{"version":8,"sources":{"a":{}},"sprite":"s","layers":[
        {"id":"water","type":"fill"},
        {"id":"houses","type":"fill-extrusion"},
        {"id":"shop","type":"symbol","minzoom":15,"layout":{"text-size":12,"text-field":["coalesce",["get","name_en"],["get","name"]]}},
        {"id":"road","type":"symbol","layout":{"text-field":["to-string",["get","ref"]]}}]}"""

    private fun layers(language: String) = Json.parseToJsonElement(LanguageMap.style(style, language)!!).jsonObject["layers"]!!.jsonArray.map { it.jsonObject }

    @Test
    fun `only the names change, and high houses are gone`() {
        val (water, shop, road) = layers("de")
        val before = Json.parseToJsonElement(style).jsonObject["layers"]!!.jsonArray
        assertEquals(listOf(before[0], before[3]), listOf<JsonElement>(water, road))
        assertEquals("12", shop["layout"]!!.jsonObject["text-size"].toString())
        assertEquals("15", shop["minzoom"].toString())
        assertTrue("name:de" in shop["layout"]!!.jsonObject["text-field"].toString())
        assertEquals(listOf("shop"), LanguageMap.nameLayers(LanguageMap.style(style, "de")!!))
    }

    @Test
    fun `a name is in the language, else in letters that its readers know`() {
        val museum = mapOf("name" to "المتحف", "name:latin" to "al-Mathaf", "name:de" to "Museum", "name:nonlatin" to "المتحف")
        assertEquals("Museum", LanguageMap.shownName(museum, "de"))
        assertEquals("al-Mathaf", LanguageMap.shownName(museum, "fr"))
        assertEquals("al-Mathaf", LanguageMap.shownName(museum, "ru"))
        assertEquals("المتحف", LanguageMap.shownName(museum, "ar"))
        assertEquals("المتحف", LanguageMap.shownName(museum, "fa"))
        assertEquals("Café", LanguageMap.shownName(mapOf("name" to "Café"), "ja"))
        assertEquals("المتحف", LanguageMap.shownName(museum, LanguageMap.LOCAL))
        assertNull(LanguageMap.shownName(emptyMap(), "de"))
    }

    @Test
    fun `the map writes the name that a tap takes`() {
        val names = listOf("Café", "المتحف", "Музей", "博物館", "ミュージアム", "박물관", "Μουσείο", "מוזיאון", "พิพิธภัณฑ์", "1. Mai")
        for (language in LanguageMap.LANGUAGES + LanguageMap.LOCAL) {
            val field = layers(language)[1]["layout"]!!.jsonObject["text-field"]!!
            for (local in names) {
                for (fields in listOf(mapOf("name" to local), mapOf("name" to local, "name:latin" to "Latin"), mapOf("name" to local, "name:$language" to "Own"))) {
                    assertEquals(LanguageMap.shownName(fields, language), (value(field, fields) as JsonPrimitive).content, "$language $fields")
                }
            }
        }
    }

    /** What the map library makes of an expression in a style. */
    private fun value(expression: JsonElement, fields: Map<String, String>): JsonElement {
        if (expression !is JsonArray) return expression
        val parts = expression.drop(1)
        fun text(at: Int) = value(parts[at], fields).jsonPrimitive.content
        return when (val name = expression.first().jsonPrimitive.content) {
            "get" -> fields[text(0)]?.let(::JsonPrimitive) ?: JsonNull
            "coalesce" -> parts.map { value(it, fields) }.firstOrNull { it != JsonNull } ?: JsonNull
            "all" -> JsonPrimitive(parts.all { value(it, fields) == JsonPrimitive(true) })
            ">=" -> JsonPrimitive(text(0) >= text(1))
            "<" -> JsonPrimitive(text(0) < text(1))
            "case" -> value(parts.dropLast(1).chunked(2).firstOrNull { value(it[0], fields) == JsonPrimitive(true) }?.get(1) ?: parts.last(), fields)
            else -> error(name)
        }
    }

    @Test
    fun `the login page of a hotel is no style`() {
        assertTrue(LanguageMap.isStyle(style.encodeToByteArray()))
        for (wrong in listOf("<html>Welcome</html>", "{}", "[]", "", """{"layers":[]}""")) {
            assertFalse(LanguageMap.isStyle(wrong.encodeToByteArray()), wrong)
            assertNull(LanguageMap.style(wrong, "de"))
        }
    }

    @Test
    fun `most languages of the profiles can be chosen for the map`() {
        assertTrue(offeredLanguages.count { it in LanguageMap.LANGUAGES } == 58)
    }

    @Test
    fun `a tap means the nearest place, and a street only when there is no place`() {
        fun spot(name: String?, at: Point?) = NamedSpot(listOfNotNull(name?.let { "name" to it }).toMap(), at)
        val street = spot("Street", null)
        val far = spot("Far", Point(30.0, 0.0))
        val near = spot("Near", Point(3.0, 4.0))
        val tap = Point(0.0, 0.0)
        assertEquals(ShownName("Near", Point(3.0, 4.0), isSymbol = true), nameAt(listOf(street, far, near), tap, "en"))
        assertEquals(ShownName("Street", tap), nameAt(listOf(street, spot(null, tap)), tap, "en"))
        assertNull(nameAt(emptyList(), tap, "en"))
        val museum = NamedSpot(mapOf("name" to "المتحف", "name:de" to "Museum", "name:en" to "The Museum"), tap)
        assertEquals(setOf("المتحف", "The Museum"), nameAt(listOf(museum), tap, "de")?.others)
    }
}
