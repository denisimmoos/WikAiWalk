package app.wikaiwalk.core.map

import kotlin.math.hypot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * The map of OpenFreeMap, whose names can be written in many languages. It is no picture. The phone draws it from
 * the data of OpenStreetMap, as its style says.
 */
object LanguageMap {
    const val STYLE_ADDRESS = "https://tiles.openfreemap.org/styles/liberty"

    /** In place of a language: as on the signs. */
    const val LOCAL = "local"

    /** One zoom step here is one less there, because its parts are twice as large. */
    const val ZOOM_DIFFERENCE = 1.0

    /** Codes of the languages for which the map has a field. Where a place has no name in it, another one is shown. */
    val LANGUAGES: Set<String> = (
        "af am ar az be bg bn br bs ca co cs cy da de el en eo es et eu fa fi fr fy ga gd he hi hr hu hy id is it ja ka kk kn ko ku la " +
            "lb lt lv mk ml mt nl no oc pa pl pt rm ro ru sk sl sq sr sv ta te th tr uk ur vi zh"
        ).split(' ').toSet()

    /** Whether the server has answered with a style, and not for example with the login page of a hotel. */
    fun isStyle(bytes: ByteArray): Boolean = parse(bytes.decodeToString()) != null

    /**
     * The [style] with all names in this [language], or null when it can't be read. Houses stay flat, because high
     * ones hide the names behind them and cost battery.
     */
    fun style(style: String, language: String): String? {
        val whole = parse(style) ?: return null
        val layers = (whole["layers"] as JsonArray).filter { it.text("type") != "fill-extrusion" }.map { layer ->
            if (!layer.showsNames()) return@map layer
            val layout = (layer as JsonObject)["layout"] as JsonObject
            JsonObject(layer + ("layout" to JsonObject(layout + ("text-field" to nameField(language)))))
        }
        return JsonObject(whole + ("layers" to JsonArray(layers))).toString()
    }

    /** The ids of the layers with names in a [style]. */
    fun nameLayers(style: String): List<String> =
        (parse(style)?.get("layers") as? JsonArray).orEmpty().filter { it.showsNames() }.mapNotNull { it.text("id") }

    /** What the map shows for a place with these [fields]. It says the same as [nameField]. */
    fun shownName(fields: Map<String, String>, language: String): String? {
        val local = fields["name"]
        if (language == LOCAL) return local ?: fields["name:latin"]
        return fields["name:$language"]
            ?: local?.takeIf { name -> scriptsOf(language).any { name >= it.first && name < it.second } }
            ?: fields["name:latin"]
            ?: local
    }

    /**
     * The name in the language, or the local one when its letters are those of the language, or in Latin letters.
     * Streets often have only the local one.
     */
    private fun nameField(language: String): JsonElement {
        fun list(vararg parts: Any): JsonArray = JsonArray(parts.map { it as? JsonElement ?: JsonPrimitive(it as String) })
        fun field(name: String) = list("get", name)
        if (language == LOCAL) return list("coalesce", field("name"), field("name:latin"), "")
        val otherwise = list("coalesce", field("name:latin"), field("name"), "")
        val name = list("coalesce", field("name"), "")
        val scripts = scriptsOf(language).flatMap { (first, last) -> listOf(list("all", list(">=", name, first), list("<", name, last)), name) }
        val local = if (scripts.isEmpty()) otherwise else list("case", *scripts.toTypedArray(), otherwise)
        return list("coalesce", field("name:$language"), local)
    }

    private fun JsonElement.text(field: String) = ((this as? JsonObject)?.get(field) as? JsonPrimitive)?.contentOrNull

    /** Others show for example only the number of a road. */
    private fun JsonElement.showsNames(): Boolean {
        val text = ((this as? JsonObject)?.get("layout") as? JsonObject)?.get("text-field") ?: return false
        return "name" in text.toString()
    }

    private fun parse(text: String): JsonObject? = try {
        (Json.parseToJsonElement(text) as? JsonObject)?.takeIf { it["layers"] is JsonArray && it["sources"] is JsonObject }
    } catch (_: IllegalArgumentException) {
        null
    }

    /** The first letter of a script, and the first one after it. Empty for a language in Latin letters. */
    private fun scriptsOf(language: String): List<Pair<String, String>> = when (language) {
        "ar", "fa", "ur" -> listOf("\u0600" to "\u0780")
        "be", "bg", "kk", "mk", "ru", "sr", "uk" -> listOf("\u0400" to "\u0530")
        "el" -> listOf("\u0370" to "\u0400")
        "he" -> listOf("\u0590" to "\u0600")
        "hy" -> listOf("\u0530" to "\u0590")
        "ka" -> listOf("\u10A0" to "\u1100")
        "am" -> listOf("\u1200" to "\u13A0")
        "hi" -> listOf("\u0900" to "\u0980")
        "bn" -> listOf("\u0980" to "\u0A00")
        "pa" -> listOf("\u0A00" to "\u0A80")
        "ta" -> listOf("\u0B80" to "\u0C00")
        "te" -> listOf("\u0C00" to "\u0C80")
        "kn" -> listOf("\u0C80" to "\u0D00")
        "ml" -> listOf("\u0D00" to "\u0D80")
        "th" -> listOf("\u0E00" to "\u0E80")
        "ko" -> listOf("\uAC00" to "\uD7B0")
        "ja" -> listOf("\u3040" to "\uA000")
        "zh" -> listOf("\u3400" to "\uA000")
        else -> emptyList()
    }
}

/** Something with a name on the map. Without a [point] it is a street or river, whose name can stand anywhere on it. */
data class NamedSpot(val fields: Map<String, String>, val point: Point?)

/**
 * The name that a tap means. [others] are names of the same place as other maps may write them. [point] is in the
 * middle of the name, or [isSymbol] and it is where the place is.
 */
data class ShownName(val text: String, val point: Point, val others: Set<String> = emptySet(), val isSymbol: Boolean = false)

/** The nearest of the [spots] around the [tap], and a street only where there is nothing else. Null when none has a name. */
fun nameAt(spots: List<NamedSpot>, tap: Point, language: String): ShownName? = spots
    .sortedBy { spot -> spot.point?.let { hypot(it.x - tap.x, it.y - tap.y) } ?: Double.MAX_VALUE }
    .firstNotNullOfOrNull { spot ->
        LanguageMap.shownName(spot.fields, language)?.takeIf { it.isNotBlank() }?.let { name ->
            val others = setOfNotNull(spot.fields["name"], spot.fields["name:latin"], spot.fields["name:en"]) - name
            ShownName(name, spot.point ?: tap, others, isSymbol = spot.point != null)
        }
    }
