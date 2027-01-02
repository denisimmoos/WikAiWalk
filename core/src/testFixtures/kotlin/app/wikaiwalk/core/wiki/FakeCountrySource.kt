package app.wikaiwalk.core.wiki

/** The same country everywhere, or none. */
class FakeCountrySource(var code: String? = null) : CountrySource {
    /** Its neighbours, when a border is close. */
    var more = emptyList<String>()
    var asked = 0

    override fun at(latitude: Double, longitude: Double): List<String> {
        asked++
        return listOfNotNull(code) + more
    }
}
