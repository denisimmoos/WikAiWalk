package app.wikaiwalk.core.wiki

/** The same country everywhere, or none. */
class FakeCountrySource(var code: String? = null) : CountrySource {
    override fun at(latitude: Double, longitude: Double) = listOfNotNull(code)
}
