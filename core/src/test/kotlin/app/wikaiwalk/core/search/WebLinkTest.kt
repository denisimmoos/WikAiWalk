package app.wikaiwalk.core.search

import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.sights.Sight
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WebLinkTest {
    private val article = Article(7, "de", "Haus & Hof", 47.1, 8.6, "https://x/7", 1, wikidataId = "Q7")
    private val place = Place(article, 10.0)
    private val german = Settings(language = "de")

    @Test
    fun `the website of the place comes first, also from OpenStreetMap`() {
        assertEquals(WebLink("https://www.hof.example/", true), webLink(place, PlaceName("Dorf", "https://www.hof.example/"), german))
        val sight = Sight(1, "Haus", 47.1, 8.6, website = "http://hof.example", url = "https://x", seenAtMillis = 0)
        assertEquals(WebLink("http://hof.example", true), webLink(place.copy(sight = sight), PlaceName("Dorf", null), german))
        assertEquals(WebLink("http://hof.example", true), webLink(place.copy(sight = sight), null, german))
    }

    @Test
    fun `without a website it is a search with name, town and opening hours in the language of the profile`() {
        val google = "https://www.google.com/search?q="
        assertEquals(WebLink("${google}Haus%20%26%20Hof%20Dorf%20%C3%96ffnungszeiten", false), webLink(place, PlaceName("Dorf", null), german))
        assertEquals("${google}Haus%20%26%20Hof%20opening%20hours", webLink(place, null, Settings()).url)
        assertEquals("${google}Haus%20%26%20Hof", webLink(place, PlaceName("Hof", null), Settings(language = "fi")).url)
        val town = Place(article.copy(title = "Dorf", isBroad = true), 10.0)
        assertEquals("${google}Dorf", webLink(town, null, german).url)
    }

    @Test
    fun `something that is no web page is not opened`() {
        for (strange in listOf("", "intent://x#Intent;end", "javascript:alert(1)", "file:///etc/hosts", "www.hof.example", "https://a b")) {
            assertEquals(false, webLink(place, PlaceName(null, strange), german).isWebsite, strange)
        }
    }

    @Test
    fun `the address of the search is checked, and a missing placeholder is added where it is clear`() {
        assertEquals("https://duckduckgo.com/?q={search}", searchAddressOf(" https://duckduckgo.com/?q= "))
        assertEquals("https://a.example/{search}/now", searchAddressOf("https://a.example/{search}/now"))
        for (wrong in listOf("", "duckduckgo.com/?q={search}", "http://a.example/?q={search}", "https://a.example/", "https://{search}", "https://a b/{search}")) {
            assertNull(searchAddressOf(wrong), wrong)
        }
    }

    @Test
    fun `a profile can have its own search, and the search with Tavily is off, also after an update`() {
        val store = MemoryTextStore()
        store.write(SettingsKeeper.FILE, """{"global":{"searchesInternet":true}}""") // What 0.24 wrote by itself.
        val settings = SettingsKeeper(store) { "en" }
        assertEquals(false, settings.effective.value.searchesInternet)
        settings.change { save(chosen.copy(searchAddress = "https://a.example/{search}")) }
        assertEquals("https://a.example/{search}", SettingsKeeper(store) { "en" }.effective.value.searchAddress)
        settings.change { save(chosen.withoutOwnValues()) }
        assertEquals(Settings.DEFAULT_SEARCH_ADDRESS, settings.effective.value.searchAddress)
    }

    @Test
    fun `Wikidata names website and town, and says when it doesn't know them`() = runTest {
        val http = FakeHttpClient()
        val names = PlaceNames(http)
        assertNull(names.of("Q7", "de"), "no connection")
        http.placeName = { HttpAnswer(200, """{"claims":[]}""") }
        assertEquals(PlaceName(null, null), names.of("Q7", "de"))
        http.placeName = { url ->
            val value = if ("P856" in url) "\"https://new.example\"" else """{"id":"Q1"}"""
            val property = if ("P856" in url) "P856" else "P131"
            val old = """{"mainsnak":{"datavalue":{"value":"https://old.example"}},"rank":"deprecated"}"""
            HttpAnswer(200, """{"claims":{"$property":[$old,{"mainsnak":{"datavalue":{"value":$value}},"rank":"normal"}]}}""")
        }
        http.add(HttpAnswer(200, """{"entities":{"Q1":{"labels":{"de":{"language":"de","value":"Dorf"}}}}}"""))
        assertEquals(PlaceName("Dorf", "https://new.example"), names.of("Q7", "de"))
    }
}
