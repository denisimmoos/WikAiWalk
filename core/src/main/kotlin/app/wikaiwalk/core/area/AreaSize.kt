package app.wikaiwalk.core.area

import app.wikaiwalk.core.translate.Translator

/** A guess in bytes, before anything is loaded. */
data class AreaSize(val map: Long, val articles: Long, val pictures: Long, val translator: Long) {
    val all: Long get() = map + articles + pictures + translator

    companion object {
        /** The phone needs some room for itself. */
        const val RESERVE = 50_000_000L

        /** Where there are many places, there are also many streets and houses. Measured in Florence and Hallstatt in December 2026. */
        fun of(bounds: Bounds, places: Int, hasMap: Boolean, languagesToLoad: Int): AreaSize {
            val tiles = (10..14).sumOf { bounds.tiles(it).size }
            return AreaSize(
                map = if (hasMap) 3_000_000L + tiles * (15_000L + (places * 1_300L).coerceAtMost(105_000)) else 0,
                articles = places * 25_000L,
                pictures = places * 190_000L,
                translator = languagesToLoad * Translator.MEGABYTES * 1_000_000L,
            )
        }
    }
}

/** Whole megabytes, and never zero for something. */
fun megabytes(bytes: Long): Int = if (bytes <= 0) 0 else ((bytes + 500_000) / 1_000_000).toInt().coerceAtLeast(1)
