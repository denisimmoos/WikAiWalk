package app.wikaiwalk.core.area

import app.wikaiwalk.core.map.LanguageMap
import app.wikaiwalk.core.storage.tolerantJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/** Where the parts of a map come from. */
internal data class TileSource(val address: String, val zooms: IntRange, val hasNames: Boolean) {
    fun addresses(bounds: Bounds): List<String> = zooms.flatMap(bounds::tiles).map { it.address(address) }
}

/** What the drawing library asks for when it shows an area of [LanguageMap]. */
internal class MapParts private constructor(private val style: JsonObject) {
    /** The descriptions of sources, which say where their tiles are. */
    val descriptions: List<String> = sources { it.text("url") }.filterNotNull()

    /** Sources that say it themselves. */
    val tiles: List<TileSource> = sources(::source).filterNotNull()

    /** The small pictures on the map, for all kinds of screens. */
    val symbols: List<String> = style.text("sprite")?.let { at -> listOf("", "@2x").flatMap { listOf("$at$it.json", "$at$it.png") } }.orEmpty()

    private val fonts: List<String> = (style["layers"] as? JsonArray).orEmpty()
        .mapNotNull { ((it as? JsonObject)?.get("layout") as? JsonObject)?.get("text-font") as? JsonArray }
        .map { names -> names.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.joinToString(",") }.filter(String::isNotEmpty).distinct()

    /** The shapes of all letters in these [blocks]. */
    fun letters(blocks: Set<Int>): List<String> {
        val address = style.text("glyphs") ?: return emptyList()
        return fonts.flatMap { font ->
            blocks.sorted().map { address.replace("{fontstack}", font.replace(" ", "%20")).replace("{range}", "${it * BLOCK}-${it * BLOCK + BLOCK - 1}") }
        }
    }

    private fun <T> sources(what: (JsonObject) -> T): List<T> = (style["sources"] as? JsonObject).orEmpty().values.mapNotNull { it as? JsonObject }.map(what)

    companion object {
        /** The letters of a font come in blocks of this size. */
        const val BLOCK = 256

        /** The usual letters, those with accents, and dashes and quotes. */
        val USUAL_BLOCKS = setOf(0, 1, 0x20)

        /** Further out, nobody walks. Those parts would take more room than the whole town. */
        private const val FIRST_ZOOM = 6

        /** Chinese, Japanese and Korean signs. The phone draws them with its own font. */
        private val DRAWN_BY_PHONE = 0x2E..0x9F
        private val DRAWN_BY_PHONE_TOO = 0xAC..0xD7

        fun of(style: ByteArray): MapParts? = try {
            MapParts(tolerantJson.parseToJsonElement(style.decodeToString()).jsonObject)
        } catch (_: IllegalArgumentException) {
            null
        }

        /** From the description of a source. */
        fun source(description: ByteArray): TileSource? = try {
            source(tolerantJson.parseToJsonElement(description.decodeToString()).jsonObject, hasNames = true)
        } catch (_: IllegalArgumentException) {
            null
        }

        fun isLetters(url: String): Boolean = "tiles.openfreemap.org/fonts/" in url

        private fun source(json: JsonObject) = source(json, hasNames = json.text("type") == "vector")

        private fun source(json: JsonObject, hasNames: Boolean): TileSource? {
            val address = ((json["tiles"] as? JsonArray)?.firstOrNull() as? JsonPrimitive)?.contentOrNull ?: return null
            return TileSource(address, maxOf(json.number("minzoom") ?: 0, FIRST_ZOOM)..minOf(json.number("maxzoom") ?: LAST_ZOOM, LAST_ZOOM), hasNames)
        }

        /** Nobody makes tiles that are finer. The phone enlarges them. */
        private const val LAST_ZOOM = 14

        private fun JsonElement.text(name: String) = ((this as? JsonObject)?.get(name) as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.number(name: String) = (this[name] as? JsonPrimitive)?.intOrNull

        /** The blocks of the letters that the names in this [tile] need, in the local language and in [languages]. Empty for a broken tile. */
        fun blocks(tile: ByteArray, languages: Set<String>): Set<Int> {
            val wanted = setOf("name", "name:latin", "name:nonlatin", "name:en", "name_en", "ref") + languages.map { "name:$it" }
            val blocks = mutableSetOf<Int>()
            try {
                Fields(unpacked(tile)).forEach { field, layer -> if (field == LAYERS && layer != null) for (name in names(layer, wanted)) name.codePoints().forEach { blocks += it / BLOCK } }
            } catch (_: IndexOutOfBoundsException) {
                return emptySet()
            } catch (_: java.io.IOException) {
                return emptySet()
            }
            return blocks.filterTo(mutableSetOf()) { it !in DRAWN_BY_PHONE && it !in DRAWN_BY_PHONE_TOO && it < 0x100 }
        }

        private const val LAYERS = 3

        /** A layer lists its names of fields and its values, and a feature says which belong together. */
        private fun names(layer: Fields, wanted: Set<String>): List<String> {
            val keys = mutableListOf<String>()
            val values = mutableListOf<Fields>()
            val features = mutableListOf<Fields>()
            layer.forEach { field, part ->
                when (field) {
                    2 -> features += part ?: return@forEach
                    3 -> keys += part?.text() ?: return@forEach
                    4 -> values += part ?: return@forEach
                }
            }
            val used = mutableSetOf<Int>()
            for (feature in features) feature.forEach { field, tags ->
                if (field == 2 && tags != null) {
                    val numbers = tags.numbers()
                    for (at in 0 until numbers.size - 1 step 2) if (keys.getOrNull(numbers[at]) in wanted) used += numbers[at + 1]
                }
            }
            return used.mapNotNull { values.getOrNull(it) }.mapNotNull { value ->
                var text: String? = null
                value.forEach { field, part -> if (field == 1) text = part?.text() }
                text
            }
        }
    }
}

/** Reads the format of the tiles, which is that of Protocol Buffers: a number for the field, and then a number or a length with bytes. */
internal class Fields(private val bytes: ByteArray, private val start: Int = 0, private val end: Int = bytes.size) {
    private var at = start

    /** Gives every field, with its content if that has a length. Throws [IndexOutOfBoundsException] when the format is broken. */
    inline fun forEach(use: (field: Int, content: Fields?) -> Unit) {
        rewind()
        while (hasMore()) {
            val key = number()
            use((key ushr 3).toInt(), content((key and 7).toInt()))
        }
    }

    fun rewind() {
        at = start
    }

    fun hasMore() = at < end

    fun number(): Long {
        var number = 0L
        var shift = 0
        while (shift < 64) {
            if (at >= end) throw IndexOutOfBoundsException()
            val byte = bytes[at++].toInt()
            number = number or ((byte and 0x7f).toLong() shl shift)
            if (byte >= 0) return number
            shift += 7
        }
        throw IndexOutOfBoundsException()
    }

    fun content(kind: Int): Fields? = when (kind) {
        0 -> null.also { number() }
        1 -> null.also { skip(8) }
        5 -> null.also { skip(4) }
        2 -> {
            val length = number()
            val from = at
            if (length !in 0..(end - at).toLong()) throw IndexOutOfBoundsException()
            skip(length.toInt())
            Fields(bytes, from, at)
        }
        else -> throw IndexOutOfBoundsException()
    }

    private fun skip(length: Int) {
        at += length
        if (at > end) throw IndexOutOfBoundsException()
    }

    fun text(): String = bytes.decodeToString(start, end)

    fun numbers(): List<Int> {
        rewind()
        return buildList { while (hasMore()) add(number().toInt()) }
    }
}
