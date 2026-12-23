package app.wikaiwalk.core.wiki

class FakeCountrySource(var code: String? = null) : CountrySource {
    override fun country() = code
}
