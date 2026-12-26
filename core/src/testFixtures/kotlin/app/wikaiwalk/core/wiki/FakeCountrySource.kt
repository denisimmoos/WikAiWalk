package app.wikaiwalk.core.wiki

/** The same country everywhere, or none. */
class FakeCountrySource(var code: String? = null) : CountrySource {
    var asked = 0

    override fun at(latitude: Double, longitude: Double): List<String> {
        asked++
        return listOfNotNull(code)
    }
}
