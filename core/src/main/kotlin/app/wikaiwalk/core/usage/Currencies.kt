package app.wikaiwalk.core.usage

import app.wikaiwalk.core.sights.CountryFacts
import java.util.Currency
import java.util.Locale

/** The currencies that a user can choose: those with an exchange rate, as far as the phone knows them. */
object Currencies {
    /** From the answer of Frankfurter on 2 January 2027, without metals, funds and coins of the internet. */
    private const val KNOWN = "AED AFN ALL AMD ANG AOA ARS AUD AWG AZN BAM BBD BDT BHD BIF BMD BND BOB BRL BSD BTN BWP BYN BZD CAD CDF CHF CLP CNY COP CRC CUP CVE CZK " +
        "DJF DKK DOP DZD EGP ERN ETB EUR FJD FKP GBP GEL GHS GIP GMD GNF GTQ GYD HKD HNL HTG HUF IDR ILS INR IQD IRR ISK JMD JOD JPY KES KGS KHR KMF KPW KRW KWD KYD KZT " +
        "LAK LBP LKR LRD LSL LYD MAD MDL MGA MKD MMK MNT MOP MRU MUR MVR MWK MXN MYR MZN NAD NGN NIO NOK NPR NZD OMR PAB PEN PGK PHP PKR PLN PYG QAR RON RSD RUB RWF " +
        "SAR SBD SCR SDG SEK SGD SHP SLE SOS SRD SSP STN SYP SZL THB TJS TMT TND TOP TRY TTD TWD TZS UAH UGX USD UYU UZS VES VND VUV WST XAF XCD XCG XOF XPF YER ZAR ZMW ZWG"

    /** An older Android may not have the newest ones yet. */
    val all: List<String> by lazy { KNOWN.split(' ').filter { find(it) != null } }

    private val countries: Map<String, List<String>> by lazy { Locale.getISOCountries().groupBy { ofCountry(it)?.currencyCode.orEmpty() } }

    private fun find(code: String): Currency? = try {
        Currency.getInstance(code)
    } catch (_: IllegalArgumentException) {
        null
    }

    /** What people pay with there. Null without money of its own, or when nobody knows it. */
    fun ofCountry(country: String): Currency? = NEWER[country]?.let(::find) ?: try {
        Currency.getInstance(Locale.Builder().setRegion(country).build())
    } catch (_: RuntimeException) {
        null // Not a country, or Java doesn't know it.
    }

    /** Changed after the lists in older phones were made. Bulgaria has had the euro since 2026. */
    private val NEWER = mapOf("BG" to "EUR", "HR" to "EUR", "CW" to "XCG", "SX" to "XCG", "SL" to "SLE", "ZW" to "ZWG", "VE" to "VES", "MR" to "MRU", "ST" to "STN")

    /** Where people pay with it, as codes. */
    fun countriesOf(currency: String): List<String> = countries[currency].orEmpty()

    /** Such as "CHF, Swiss Franc". */
    fun title(code: String): String = listOfNotNull(code, find(code)?.getDisplayName(Locale.ENGLISH)).joinToString(", ")

    /**
     * For a user who has chosen none (Denis: from the language). One language is spoken in many countries, so that of the phone counts when
     * people speak it there: German on a Swiss phone means francs. Otherwise the country where the language comes from.
     */
    fun usual(language: String, phoneCountry: String = Locale.getDefault().country): String {
        val plain = language.substringBefore('-').lowercase()
        fun isSpokenIn(country: String) = CountryFacts.of(country)?.languages.orEmpty().any { it.substringBefore('-') == plain }
        val country = when {
            isSpokenIn(phoneCountry.uppercase()) -> phoneCountry.uppercase()
            plain in HOMES -> HOMES.getValue(plain)
            else -> plain.uppercase().takeIf(::isSpokenIn) ?: return Rates.DOLLAR
        }
        return ofCountry(country)?.currencyCode?.takeIf { it in all } ?: Rates.DOLLAR
    }

    /** Only where the code of the language isn't that of its country. */
    private val HOMES = ("en:US ja:JP zh:CN ko:KR sv:SE da:DK cs:CZ el:GR hi:IN he:IL uk:UA vi:VN fa:IR et:EE sl:SI sq:AL sr:RS ka:GE hy:AM ms:MY bn:BD ur:PK ta:IN te:IN " +
        "ca:ES eu:ES gl:ES no:NO ga:IE cy:GB rm:CH gsw:CH af:ZA sw:KE be:BY kk:KZ km:KH lo:LA my:MM ne:NP si:LK bs:BA lb:LU ar:EG am:ET tl:PH dv:MV dz:BT ky:KG tg:TJ tk:TM").split(' ')
        .associate { it.substringBefore(':') to it.substringAfter(':') }
}
