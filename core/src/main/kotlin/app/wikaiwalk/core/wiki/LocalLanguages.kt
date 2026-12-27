package app.wikaiwalk.core.wiki

/**
 * The languages of the Wikipedias that can know a country best. Where people speak several languages,
 * the app compares them on the spot. In all countries that are not listed, it is English.
 */
internal fun languagesOf(country: String): List<String> = LANGUAGES[country.uppercase()] ?: listOf("en")

/** Languages the user can choose for the stories, as codes. */
val offeredLanguages: List<String> by lazy { (LANGUAGES.values.flatten() + "en").distinct() }

/** The Wikipedias the user can choose, as they are called in their addresses. */
val offeredWikis: List<String> by lazy { (offeredLanguages + SMALL_WIKIS.split(' ')).distinct() }

/** The code of a Wikipedia's language, which is not always the one in its address. */
fun languageOfWiki(wiki: String): String = if (wiki == "als") "gsw" else wiki

/** For the language of the phone. Android has other codes than Wikipedia and the translator for a few. */
fun appLanguageOf(tag: String): String = when (val code = tag.substringBefore('-')) {
    "nb", "nn" -> "no"
    "fil" -> "tl"
    "iw" -> "he"
    "in" -> "id"
    else -> code
}

/** The other way round, for the voices and the microphone of the phone. */
fun androidLanguageOf(code: String): String = when (code) {
    "no" -> "nb"
    "tl" -> "fil"
    else -> code
}

/** Of regions, so they never compete with those of a whole country. */
private const val SMALL_WIKIS = "als bar nds ksh hsb dsb br oc co frp rm fur lij lmo vec nap pms sc scn an ast ext fy li vls gd sco kw gv se " +
    "csb szl rue tt ba cv os ce ku ckb ps pa gu mr te ta kn ml as or sd jv su ceb tg tk ug bo qu ay ig yo ha zu xh wo eo la"

private val LANGUAGES: Map<String, List<String>> = buildMap {
    fun all(languages: String, vararg countries: String) = countries.forEach { put(it, languages.split(' ')) }
    all("de", "DE", "AT", "LI")
    all("de fr it", "CH")
    all("fr", "FR", "MC", "SN", "CI", "ML", "BF", "NE", "TG", "BJ", "GA", "CG", "CD", "RE", "GP", "MQ", "GF", "NC", "PF")
    all("fr de lb", "LU")
    all("nl fr de", "BE")
    all("nl", "NL", "SR")
    all("it", "IT", "SM", "VA")
    all("es ca eu gl", "ES")
    all("ca es fr", "AD")
    all("es", "MX", "AR", "CO", "CL", "PE", "VE", "EC", "BO", "PY", "UY", "CR", "PA", "GT", "HN", "SV", "NI", "CU", "DO", "GQ")
    all("es en", "PR")
    all("ar ckb ku", "IQ")
    all("pt", "PT", "BR", "AO", "MZ", "CV", "GW", "ST")
    all("en fr", "CA")
    all("en cy", "GB")
    all("en ga", "IE")
    all("da", "DK")
    all("da fo", "FO")
    all("da kl", "GL")
    all("no nn", "NO")
    all("sv", "SE")
    all("fi sv", "FI")
    all("is", "IS")
    all("et", "EE")
    all("lv", "LV")
    all("lt", "LT")
    all("pl", "PL")
    all("cs", "CZ")
    all("sk hu", "SK")
    all("hu", "HU")
    all("sl", "SI")
    all("hr", "HR")
    all("sr sh", "RS")
    all("bs sr hr", "BA")
    all("sr sh", "ME")
    all("mk", "MK")
    all("sq", "AL")
    all("sq sr", "XK")
    all("ro", "RO", "MD")
    all("bg", "BG")
    all("el", "GR")
    all("el tr", "CY")
    all("en mt", "MT")
    all("tr", "TR")
    all("uk ru", "UA")
    all("ru", "RU")
    all("be ru", "BY")
    all("ka", "GE")
    all("hy", "AM")
    all("az", "AZ")
    all("kk ru", "KZ")
    all("ky ru", "KG")
    all("uz ru", "UZ")
    all("he ar", "IL")
    all("ar he", "PS")
    all("ar", "EG", "SA", "AE", "QA", "KW", "BH", "OM", "YE", "JO", "SY", "LY", "SD")
    all("ar fr", "MA", "DZ", "TN", "MR", "LB")
    all("fa", "IR", "AF")
    all("en ur", "PK")
    all("en hi", "IN")
    all("bn en", "BD")
    all("en ne", "NP")
    all("en si ta", "LK")
    all("ja", "JP")
    all("ko", "KR")
    all("zh", "CN", "TW")
    all("en zh ms ta", "SG")
    all("zh pt", "MO")
    all("zh en", "HK")
    all("mn", "MN")
    all("th", "TH")
    all("vi", "VN")
    all("km en", "KH")
    all("lo en", "LA")
    all("my en", "MM")
    all("id", "ID")
    all("ms en", "MY", "BN")
    all("en tl", "PH")
    all("en sw", "TZ", "KE")
    all("en am", "ET")
    all("en so", "SO")
    all("mg fr", "MG")
    all("en af", "ZA", "NA")
    all("fr ar", "TD", "DJ", "KM")
    all("fr en", "CM", "VU")
    all("fr", "CF", "GN", "BI", "PM", "WF", "YT", "BL", "MF", "TF")
    all("en fr", "RW", "MU", "SC")
    all("fr ht", "HT")
    all("tg ru", "TJ")
    all("tk ru", "TM")
    all("pt en", "TL")
    all("nl en", "AW", "CW", "SX")
    all("ar es", "EH")
    all("sv fi", "AX")
}
