package app.wikaiwalk.core.wiki

/**
 * Whether an article is about something nobody can stand in front of: a town, a district, a region or
 * a battle. Its coordinates are only a point somewhere in the middle.
 *
 * The short description decides where the app knows the language, because authors also mark churches
 * as `city`. Otherwise the type of the coordinates decides.
 */
internal fun isBroadPlace(language: String, type: String?, description: String?): Boolean {
    val words = BROAD_WORDS[language]
    if (words == null || description.isNullOrBlank()) return type in BROAD_TYPES
    // "Church in the city of Florence" is about a church, so only the words before "in" or a comma count.
    val subject = description.lowercase().split(SUBJECT_END, limit = 2).first()
    val found = WORD.findAll(subject).map { it.value }.toList()
    // A "city square" is a square: in English and German the last word says what it is.
    val deciding = if (language in LAST_WORD_DECIDES) found.takeLast(1) else found
    return deciding.any { word -> words.any { if (it.startsWith("*")) word.endsWith(it.drop(1)) else word == it } }
}

private val LAST_WORD_DECIDES = setOf("en", "de")
private val SUBJECT_END = Regex("[,;(]| (?:in|of|with|mit|at|on|near|im|am|an|bei|von|der|des|de|du|del|della|di|en|dans|à|nel|nella) ")
private val WORD = Regex("[\\p{L}-]+")

private val BROAD_TYPES = setOf("city", "adm1st", "adm2nd", "adm3rd", "country", "state", "event")

/** A word with a star also counts at the end of a longer word, as in "Marktgemeinde". */
private val BROAD_WORDS = mapOf(
    "en" to setOf(
        "city", "town", "village", "hamlet", "municipality", "commune", "comune", "capital", "settlement", "suburb",
        "neighbourhood", "neighborhood", "district", "borough", "quarter", "ward", "parish", "county", "province", "canton",
        "region", "state", "country", "prefecture", "department", "arrondissement", "comarca", "metropolis", "conurbation",
        "archdiocese", "diocese", "see", "battle", "siege", "war",
    ),
    "de" to setOf(
        "*stadt", "*gemeinde", "dorf", "pfarrdorf", "kirchdorf", "*ortschaft", "ort", "hauptort", "*ortsteil", "*stadtteil", "*stadtbezirk", "*quartier", "*viertel",
        "weiler", "siedlung", "*bezirk", "landkreis", "stadtkreis", "kanton", "*provinz", "*region", "bundesland", "staat", "bistum", "erzbistum",
        "*schlacht", "*belagerung", "krieg",
    ),
    "fr" to setOf(
        "ville", "commune", "village", "hameau", "quartier", "arrondissement", "canton", "département", "région", "province",
        "pays", "capitale", "localité", "métropole", "diocèse", "archidiocèse", "bataille",
    ),
    "it" to setOf(
        "città", "comune", "frazione", "quartiere", "rione", "provincia", "regione", "capoluogo", "paese", "stato", "capitale",
        "distretto", "circondario", "diocesi", "arcidiocesi", "battaglia", "assedio",
    ),
    "es" to setOf(
        "ciudad", "municipio", "pueblo", "aldea", "barrio", "distrito", "provincia", "región", "comarca", "localidad", "capital",
        "país", "diócesis", "archidiócesis", "batalla", "asedio", "sitio",
    ),
)
