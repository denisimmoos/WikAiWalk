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
    val subject = subjectWords(language, description)
    val deciding = if (language in LAST_WORD_DECIDES) subject.take(1) else subject
    return deciding.any(words::knows)
}

private val BROAD_TYPES = setOf("city", "adm1st", "adm2nd", "adm3rd", "country", "state", "event")

/** For [knows]. */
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
