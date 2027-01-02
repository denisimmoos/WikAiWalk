package app.wikaiwalk.core.wiki

/** The same country everywhere, or none. */
class FakeCountrySource(var code: String? = null) : CountrySource {
    /** Its neighbours, when a border is close. */
    var more = emptyList<String>()
    /** For a test with places in more than one country. */
    var find: ((latitude: Double, longitude: Double) -> String)? = null
    var asked = 0

    override fun at(latitude: Double, longitude: Double): List<String> {
        asked++
        return find?.let { listOf(it(latitude, longitude)) } ?: (listOfNotNull(code) + more)
    }
}
