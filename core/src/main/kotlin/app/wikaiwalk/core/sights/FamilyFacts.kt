package app.wikaiwalk.core.sights

/** What mothers and fathers want to know about a country, in the order of the page (Denis). [key] is the word for the AI. */
enum class FamilyFact(val key: String) { Breastfeeding("feed"), CarSeat("seat"), TaxiSeat("taxi"), Trains("train") }

/** Whether a mother may breastfeed in public. [Owner]: yes, but a café or a shop can say no. */
enum class Breastfeeding { Law, Allowed, Owner }

/** For a child up to this age or height, whichever comes first. Both are null where a seat is needed, and the age differs. */
data class CarSeat(val years: Int?, val centimetres: Int?)

/**
 * What official pages say, from a file in the app, so it is there without internet and never guessed. Where it comes from is in
 * `docs/COUNTRY_INFO.md`. What is null here is asked of the AI together with the rest of the page (Denis).
 */
data class FamilyFacts(
    val breastfeeding: Breastfeeding? = null,
    val carSeat: CarSeat? = null,
    val isTaxiWithoutSeatAllowed: Boolean = false,
    /** Children below this age travel free with an adult. */
    val freeTrainsBelow: Int? = null,
    val halfPriceBelow: Int? = null,
) {
    /** How people do it is never in the file, and a custom matters as much as the law. So the AI is always asked about breastfeeding. */
    val unknown: List<FamilyFact> get() = listOfNotNull(
        FamilyFact.Breastfeeding, FamilyFact.CarSeat.takeIf { carSeat == null }, FamilyFact.TaxiSeat.takeIf { !isTaxiWithoutSeatAllowed }, FamilyFact.Trains.takeIf { freeTrainsBelow == null },
    )

    companion object {
        private val all: Map<String, FamilyFacts> by lazy {
            FamilyFacts::class.java.getResourceAsStream("/family-facts.txt")?.bufferedReader()?.use { it.readLines() }.orEmpty().filter { !it.startsWith("#") }
                .map { it.split(" ") }.filter { it.size == 6 }.associate { line ->
                    val (country, feeding, seat, taxi, free) = line
                    country to FamilyFacts(Breastfeeding.entries.firstOrNull { it.name.lowercase() == feeding }, seat(seat), taxi == "none", free.toIntOrNull(), line[5].toIntOrNull())
                }
        }
        val countries: Set<String> get() = all.keys

        fun of(country: String): FamilyFacts = all[country] ?: FamilyFacts()

        private fun seat(text: String): CarSeat? = if (text == "-") null else CarSeat(text.substringBefore('/').toIntOrNull(), text.substringAfter('/').toIntOrNull())

        private val EUROPE = (
            "AD AL AT AX BA BE BG BY CH CY CZ DE DK EE ES FI FO FR GB GG GI GR HR HU IE IM IS IT JE LI LT LU LV MC MD ME MK MT NL NO PL PT RO RS RU SE SI SJ SK SM UA VA XK"
            ).split(" ").toSet()

        /** Big supermarkets there often have a changing table (Denis). */
        fun isInEurope(country: String): Boolean = country in EUROPE
    }
}
