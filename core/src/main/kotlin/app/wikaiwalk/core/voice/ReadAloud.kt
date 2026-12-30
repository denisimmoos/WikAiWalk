package app.wikaiwalk.core.voice

/**
 * Writes numbers and signs the way they are spoken, because voices take "1888/89" for a division and stumble over
 * "1,9 million". Only the voice gets this. The screen keeps the text as it was written.
 */
object ReadAloud {
    fun text(written: String, language: String): String {
        val words = WORDS[language.lowercase().split('-', '_').first()]
        var text = written.replace(THIN_SPACE, "")
        text = YEARS_WITH_SLASH.replace(text) { found ->
            val (from, to) = found.destructured
            val last = laterYear(from, to)?.takeIf { it - from.toInt() <= LONGEST_SLASH }
            if (last == null) found.value else "$from${words?.let { " ${it.and} " } ?: ", "}$last"
        }
        if (words == null) return text
        text = YEARS_WITH_HYPHEN.replace(text) { found ->
            val (from, to) = found.destructured
            laterYear(from, to)?.let { "$from ${words.to} $it" } ?: found.value
        }
        text = RANGE.replace(text) { found ->
            val (from, to) = found.destructured
            val last = if (from.length == 4 && to.length == 2) laterYear(from, to)?.toString() else to
            val isRising = last != null && (from.toIntOrNull() ?: 0) <= (last.toIntOrNull() ?: Int.MAX_VALUE)
            if (isRising) "$from ${words.to} $last" else found.value
        }
        text = TIMES.replace(text, " ${words.by} ")
        text = SQUARE_KILOMETERS.replace(text, "$1 ${words.squareKilometers}")
        text = SQUARE_METERS.replace(text, "$1 ${words.squareMeters}")
        // Without the signs between the thousands, nobody can take them for a decimal.
        text = words.thousands.replace(text) { it.value.filter(Char::isDigit) }
        text = words.decimal.replace(text) { decimal(it, words) }
        text = words.foreignDecimal.replace(text) { decimal(it, words) }
        for ((short, long) in ABBREVIATIONS[words].orEmpty()) text = short.replace(text, long)
        return text
    }

    private fun decimal(found: MatchResult, words: Words): String {
        val (whole, part) = found.destructured
        // "2,14" is "two point one four" in some languages, and "two comma fourteen" in others.
        return "$whole ${words.point} ${if (words.saysEachDigit || part.startsWith('0')) part.toList().joinToString(" ") else part}"
    }

    /** "89" after 1888 is 1889, and "00" after 1899 is 1900. Null when it is no later year, like the month in "1888-05". */
    private fun laterYear(from: String, to: String): Int? {
        val first = from.toInt()
        val last = if (to.length == 4) to.toInt() else first / 100 * 100 + to.toInt()
        return when {
            last > first -> last.takeIf { it <= LAST_YEAR }
            to.length == 2 && last + 100 == first + 1 -> last + 100
            else -> null
        }
    }

    private class Words(
        val and: String,
        val to: String,
        val point: String,
        val by: String,
        val squareKilometers: String,
        val squareMeters: String,
        val saysEachDigit: Boolean = false,
        hasDecimalPoint: Boolean = false,
        hasSpaces: Boolean = false,
    ) {
        private val own = if (hasDecimalPoint) "\\." else ","
        private val other = if (hasDecimalPoint) "," else "\\."
        val thousands = Regex("(?<![\\d.,/])\\d{1,3}(?:$other\\d{3})+(?!\\d|\\.\\d|$other\\d)" + if (hasSpaces) "|(?<![\\d.,/])(?<!\\d )\\d{1,3}(?: \\d{3})+(?! ?\\d)" else "")

        /** No price like "3,50 Euro" and no time like "10.30 am": the voices know how to say those. */
        val decimal = Regex("(?<![\\d.,/\\$€£¥]|[\\$€£¥] )(\\d{1,9})$own(\\d{1,6})(?!\\d|[.,/]\\d|\\d* ?(?:[\\$€£¥]|(?:euros?|eur|francs?|franken|chf|usd|dollars?|pounds?|am|pm|a\\.m|p\\.m|uhr|h)(?!\\p{L})))", RegexOption.IGNORE_CASE)

        /** Written as in another country, and only where it can be nothing else. */
        val foreignDecimal = Regex("(?<![\\d.,/])(\\d{1,3})$other(\\d{1,2})(?=\\s?(?:%|\\p{L}{1,4}ll?i[oóõ]n|mili[oóõ]|mio|mrd|mld|proz|perc|per cent|pour cent|por c|procent|km|ha|kg|m(?!\\p{L})))", RegexOption.IGNORE_CASE)
    }

    private val ENGLISH = Words("and", "to", "point", "by", "square kilometres", "square metres", saysEachDigit = true, hasDecimalPoint = true)
    private val GERMAN = Words("und", "bis", "Komma", "mal", "Quadratkilometer", "Quadratmeter", saysEachDigit = true)

    private val WORDS = mapOf(
        "en" to ENGLISH,
        "de" to GERMAN,
        "fr" to Words("et", "à", "virgule", "sur", "kilomètres carrés", "mètres carrés", hasSpaces = true),
        "it" to Words("e", "al", "virgola", "per", "chilometri quadrati", "metri quadrati"),
        "es" to Words("y", "a", "coma", "por", "kilómetros cuadrados", "metros cuadrados", hasSpaces = true),
        "nl" to Words("en", "tot", "komma", "bij", "vierkante kilometer", "vierkante meter"),
        "pt" to Words("e", "a", "vírgula", "por", "quilômetros quadrados", "metros quadrados"),
        "ca" to Words("i", "a", "coma", "per", "quilòmetres quadrats", "metres quadrats"),
        "sv" to Words("och", "till", "komma", "gånger", "kvadratkilometer", "kvadratmeter", hasSpaces = true),
        "da" to Words("og", "til", "komma", "gange", "kvadratkilometer", "kvadratmeter"),
        "no" to Words("og", "til", "komma", "ganger", "kvadratkilometer", "kvadratmeter", hasSpaces = true),
        "pl" to Words("i", "do", "przecinek", "na", "kilometrów kwadratowych", "metrów kwadratowych", hasSpaces = true),
    )

    /** At the end of the text, the full stop stays. */
    private fun short(pattern: String) = Regex("(?<![\\p{L}\\d.])$pattern\\.(?=\\s*\\S)")

    private val ABBREVIATIONS = mapOf(
        ENGLISH to listOf(Regex("(?<![\\p{L}\\d.])(?:c|ca|circa)\\. ?(?=\\d)") to "around ", Regex("(?<=\\d) ?m³") to " cubic metres"),
        GERMAN to listOf(
            Regex("(?<=\\d) ?m ü\\. ?(?:M|NHN|NN|d\\. ?M)(?!\\p{L})\\.?(?=\\s*(\\S?))") to " Meter über Meer",
            Regex("(?<=[\\d\\p{L}]) ?(?<!\\p{L})m³") to " Kubikmeter",
            Regex("(?<!\\p{L})v\\. ?Chr\\.") to "vor Christus",
            Regex("(?<!\\p{L})n\\. ?Chr\\.") to "nach Christus",
            short("z\\. ?B") to "zum Beispiel",
            short("d\\. ?h") to "das heißt",
            short("u\\. ?a") to "unter anderem",
            short("Jh") to "Jahrhundert",
            short("ca") to "circa",
            short("bzw") to "beziehungsweise",
            short("Mio") to "Millionen",
            short("Mrd") to "Milliarden",
            Regex("(?<=[(;,] ?)\\* ?(?=\\d|um |vor |in )") to "geboren ",
            Regex("† ?(?=\\d|um |vor |nach |in )") to "gestorben ",
        ),
    )

    private val THIN_SPACE = Regex("(?<=\\d)[\u202f\u2009](?=\\d{3})")
    private const val YEAR = "1\\d{3}|20\\d{2}"
    private val YEARS_WITH_SLASH = Regex("(?<![\\p{L}\\d.,/-])($YEAR)/(\\d{4}|\\d{2})(?![\\d/]|[.,-]\\d)")
    private val YEARS_WITH_HYPHEN = Regex("(?<![\\d.,/-])($YEAR)-(\\d{4}|\\d{2})(?![\\d/-]|[.,]\\d)")
    private const val NUMBER = "\\d+(?:[.,]\\d+)*"
    private val RANGE = Regex("(?<![\\d.,/–-])($NUMBER) ?– ?($NUMBER)(?![\\d/–-])")
    private val TIMES = Regex("(?<=\\d) ?[×x] ?(?=\\d)|(?<=\\d (?:m|km|cm)) × (?=\\d)")
    private val SQUARE_KILOMETERS = Regex("(\\d) ?km²")
    private val SQUARE_METERS = Regex("(\\d) ?m²")
    private const val LAST_YEAR = 2099

    /** A longer one is no winter or season, and more likely the number of a file. */
    private const val LONGEST_SLASH = 20
}
