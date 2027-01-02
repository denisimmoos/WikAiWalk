package app.wikaiwalk.map

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.R
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.sights.AmenityKind
import app.wikaiwalk.core.sights.FakeCountries
import app.wikaiwalk.core.sights.NearbyAmenities
import app.wikaiwalk.core.sights.CountryRenewal
import app.wikaiwalk.core.sights.OwnCountry
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.FoundPlace
import app.wikaiwalk.core.wiki.HttpAnswer
import java.io.File
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The button for toilets, drinking water, pharmacies and so on, with made-up ones north and south of the user. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31, 37], application = AmenitiesInAppTest.Evening::class, qualifiers = "w390dp-h844dp-xhdpi")
class AmenitiesInAppTest {
    /** A Monday, 18:00, wherever the computer is. */
    class Evening : TestApplication() {
        override val wallClock = WallClock { LocalDateTime.of(2027, 1, 4, 18, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
    }

    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private lateinit var scenario: ActivityScenario<MainActivity>
    private val button = "The country, toilets, pharmacies and more"
    private var answer: (String) -> HttpAnswer = FakeHttpClient::amenities
    private val asked = mutableListOf<String>()
    private var isCountryKnown = true
    private var isOffline = false

    private fun start() {
        app.keys.save(AiService.Geoapify.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-5678")!!)
        app.storyModel.otherwise = FakeCountries::page
        app.http.otherwise = { url ->
            when {
                isOffline -> null
                FakeCountries.site(url) != null -> FakeCountries.site(url)
                "/v2/places" in url -> answer(url).also { asked += url }
                "geocode/reverse" in url -> if (isCountryKnown) FakeHttpClient.amenities(url) else HttpAnswer(503, "")
                "gscoord" in url -> HttpAnswer(200, """{"query":{"pages":[{"pageid":9,"title":"Old mill","fullurl":"https://x/9","coordinates":[{"lat":43.3174,"lon":-1.9821}]}]}}""")
                else -> HttpAnswer(404, "")
            }
        }
        val locations = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(locations).setLocationEnabled(true)
        shadowOf(locations).setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor("Looking for your position…")
        shadowOf(locations).simulateLocation(
            Location(LocationManager.FUSED_PROVIDER).apply {
                latitude = 43.3172
                longitude = -1.9821
                accuracy = 7.2f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
        waitFor("Old mill")
    }

    @After
    fun close() = scenario.close()

    private fun waitUntil(what: String, isTrue: () -> Boolean) = screen.waitUntil(what, 15_000) {
        shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
        isTrue()
    }

    private fun has(text: String) = screen.onAllNodes(hasText(text, substring = true) or hasContentDescription(text)).fetchSemanticsNodes().isNotEmpty()

    private fun textOf(part: String) = screen.onAllNodes(hasText(part, substring = true)).onFirst().fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ")

    private fun waitFor(text: String) = waitUntil(text) { has(text) }

    private fun tap(text: String) = screen.onAllNodes(hasText(text)).onFirst().performScrollTo().performClick()

    /** They are symbols. */
    private fun choose(kind: String) = screen.onNodeWithContentDescription(kind).performScrollTo().performClick()

    private fun open() {
        screen.onNodeWithContentDescription(button).performClick()
        waitFor("About the country")
    }

    private fun opened() = shadowOf(app).nextStartedActivity?.dataString

    /** For a look at the screen, with `-PreadmePictures=folder`. */
    private fun draw(name: String) {
        val folder = System.getProperty("readmePictures") ?: return
        screen.waitForIdle()
        scenario.onActivity {
            val view = it.window.decorView
            val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(picture))
            File(folder).mkdirs()
            File(folder, "$name.png").outputStream().use { file -> picture.compress(Bitmap.CompressFormat.PNG, 100, file) }
        }
    }

    @Test
    fun `without a key there is no button, and with one nothing is asked before a tap`() {
        fun hasButton() = screen.onAllNodes(hasContentDescription(button)).fetchSemanticsNodes().isNotEmpty()
        start()
        waitUntil("the button", ::hasButton)
        assertEquals(emptyList(), asked)
        scenario.onActivity { it.keysOf(AiService.Geoapify).remove(null) }
        waitUntil("no button") { !hasButton() }
    }

    @Test
    fun `it opens with the country and all signs on the map, and one on a line leads there on foot`() {
        start()
        draw("closed")
        open()
        draw("open")
        waitFor("United States")
        // The AI writes it a moment later.
        waitFor("Locals like it when you")
        assertTrue(has("Better not") && has("Not sure? Ask the locals") && has("Friendly everywhere"))
        screen.onNodeWithText("Old mill").assertDoesNotExist()
        // Seven kinds, one credit each.
        waitUntil("all signs") { scenario.run { var n = 0; onActivity { n = it.map.amenitiesOnMap().map { one -> one.kind }.distinct().size }; n == 7 } }
        waitFor("Written by AI, so it can be wrong.")
        assertTrue(has("Clothes and religion") && has("Traffic"))
        draw("all-signs")
        choose("Toilets")
        waitFor("150 m, south")
        draw("toilets")
        assertEquals(7, asked.size)
        waitFor("Free, with wheelchair access")
        assertTrue(has("Costs money, no wheelchair access") && has("Only for customers"))
        screen.onNodeWithText("Better not").assertDoesNotExist()
        tap("Toilet")
        assertEquals("google.navigation:q=43.31819,-1.98210&mode=w", opened())
        // The same again costs nothing.
        choose(info)
        waitFor("Better not")
        choose("Toilets")
        waitFor("150 m, south")
        assertEquals(7, asked.size)
        screen.onNodeWithContentDescription("Close").performClick()
        waitFor("Old mill")
    }

    private val info = "About the country"

    private fun speaks(language: String) = app.settings.change { save(chosen.copy(language = language)) }

    @Test
    fun `everything about the country is in the language of the profile`() {
        country("ES")
        speaks("de")
        start()
        open()
        waitFor("Spanien")
        // San Sebastián.
        waitFor("Begrüsse die Leute mit „Kaixo“")
        draw("german")
        assertTrue(has("Besser nicht") && has("Nicht sicher? Frag die Einheimischen") && has("Von einer KI geschrieben") && !has("Better not") && !has("Google Translate"))
        speaks("es")
        waitFor("saludes con «Kaixo»")
        draw("spanish")
        assertEquals(0, app.translator.loads)
        speaks("en")
        waitFor("Better not")
    }

    @Test
    fun `a language without texts is written by the translator, and the page is English until then`() {
        country("TR")
        speaks("pl")
        app.network.isMobile = true
        start()
        open()
        waitFor("the app needs 35 MB once")
        waitFor("Women cover their hair with a scarf")
        assertTrue(has("Better not") && has("Turcja"))
        draw("needs-loading")
        tap("Load now")
        waitFor("[pl] Better not")
        draw("translated")
        assertTrue(has("by Google Translate") && !has("Load now") && screen.onAllNodes(hasText("Better not")).fetchSemanticsNodes().isEmpty())
        // The translator doesn't know this one.
        speaks("eu")
        waitFor("The app can't translate from English into your language.")
        waitFor("In a mosque")
    }

    @Test
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    fun `the panel stays pulled up from the country to every list, and the way back makes it small first`() {
        country("CH")
        start()
        open()
        fun isLarge() = has("Smaller text, more map")
        waitUntil("the grip") { has("Fold down, more map") }
        assertTrue(!isLarge())
        screen.onNodeWithContentDescription("Fold down, more map").performCustomAccessibilityActionWithLabel("Larger panel, for reading")
        waitUntil("the large panel", ::isLarge)
        draw("high")
        for (kind in listOf("Toilets", "Emergency numbers", "Pharmacies", info)) {
            choose(kind)
            screen.waitForIdle()
            assertTrue(isLarge(), kind)
            draw("high-$kind")
        }
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitUntil("the small panel") { !isLarge() }
        waitFor("Better not")
    }

    @Test
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    fun `every list can be pulled up by itself, and the next opening begins small`() {
        start()
        open()
        fun isLarge() = has("Smaller text, more map")
        for (kind in listOf("Emergency numbers", "Toilets", app.getString(R.string.amenities_accessible), "Water", "Benches", "Cash machines", "Pharmacies", "Police", "Hospitals")) {
            choose(kind)
            screen.waitForIdle()
            assertTrue(!isLarge(), kind)
            screen.onNodeWithContentDescription("Fold down, more map").performCustomAccessibilityActionWithLabel("Larger panel, for reading")
            waitUntil("large: $kind", ::isLarge)
            screen.onNodeWithContentDescription("Smaller text, more map").performClick()
            waitUntil("small: $kind") { !isLarge() }
        }
        screen.onNodeWithContentDescription("Fold down, more map").performCustomAccessibilityActionWithLabel("Larger panel, for reading")
        waitUntil("the large panel", ::isLarge)
        screen.onNodeWithContentDescription("Close").performClick()
        waitFor("Old mill")
        assertTrue(!isLarge())
        open()
        screen.waitForIdle()
        assertTrue(!isLarge())
    }

    @Test
    fun `the guide tells about the town from Wikivoyage in the style of the profile, and the way back leads to the country`() {
        country("CH")
        start()
        val site = app.http.otherwise!!
        fun page(id: Int, title: String) = """{"query":{"pages":[{"pageid":$id,"title":"$title","fullurl":"https://en.wikivoyage.org/wiki/$title","lastrevid":1,"coordinates":[{"lat":43.3175,"lon":-1.9822}],"extract":"$title is old. It has a tower."}]}}"""
        app.http.otherwise = { url ->
            when {
                "wikivoyage.org" !in url || "rvprop" in url -> site(url)
                "geosearch" in url || "pageids=5" in url -> HttpAnswer(200, page(5, "Milltown"))
                "titles=Switzerland" in url -> HttpAnswer(200, page(6, "Switzerland"))
                else -> HttpAnswer(200, "{}")
            }
        }
        app.storyModel.otherwise = { if ("<article title=" in it.material) "Dude, this town has a tower. It is very old." else FakeCountries.page(it) }
        open()
        waitFor("Listen in your style")
        waitFor("Written by AI, so it can be wrong.")
        assertTrue(has("Listen: Milltown") && has("Listen: Switzerland"))
        draw("listen")
        fun told() = app.storyModel.prompts.count { "<article title=\"Milltown\">" in it.material }
        assertEquals(0, told())
        screen.onNodeWithContentDescription("Listen: Milltown").performScrollTo().performClick()
        waitFor("Dude, this town has a tower.")
        draw("listening")
        waitFor("From Wikivoyage (CC BY-SA).")
        tap("Open in Wikivoyage")
        assertEquals("https://en.wikivoyage.org/wiki/Milltown", opened())
        assertEquals(1, told())
        // Nothing of it is a place on the map.
        assertTrue(app.heard.keys.value.isEmpty() && app.yourPlaces.places.value.isEmpty())
        // First the small panel, then the country again.
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitFor("Retold by AI for")
        draw("listening-small")
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitFor("Better not")
        assertEquals(1, told())
    }

    @Test
    fun `the national day comes first with its date, and then the next holidays`() {
        country("CH")
        speaks("de")
        start()
        open()
        waitFor("Nationalfeiertag: ")
        assertTrue(has("1. August") && has("Auffahrt: ") && has("Kleide dich angemessen.") && has("Offen, sonntags meist geschlossen") && has("Trinkbar") && !has("National Day") && !has("Ascension"))
        screen.onNode(hasText("Trinkbar")).performScrollTo()
        draw("holidays")
    }

    @Test
    fun `near a border both countries can be chosen, and the customs follow`() {
        country("ES", "FR")
        start()
        open()
        waitFor("“Kaixo”")
        tap("France")
        waitFor("“Bonjour”")
        draw("border")
        assertTrue(!has("“Kaixo”"))
    }

    @Test
    fun `money opens the converter and the plug its pictures, and what nobody knows is a line`() {
        country("CH")
        start()
        open()
        waitFor("Safe to drink")
        assertTrue(has("Type C, J · 230 V") && has("German, French, Italian, Romansh") && has("Swiss Franc") && has("On the right"))
        tap("Money")
        assertEquals("https://www.google.com/search?q=1+USD+in+CHF", opened())
        // A profile can have its own (Denis).
        app.settings.change { save(chosen.copy(currency = "COP")) }
        screen.waitForIdle()
        tap("Money")
        assertEquals("https://www.google.com/search?q=1+COP+in+CHF", opened())
        tap("Plug")
        assertEquals("https://www.google.com/search?q=Plug+Switzerland+Type+C%2C+J&tbm=isch", opened())
        draw("facts")
        // Laws.
        assertTrue(has("Dress appropriately."))
        assertEquals(1, screen.onAllNodes(hasText("-")).fetchSemanticsNodes().size)
        tap("GOV.UK")
        assertEquals("https://www.gov.uk/foreign-travel-advice/switzerland", opened())
    }

    private fun show(text: String) = screen.onAllNodes(hasText(text, substring = true)).onFirst().performScrollTo()

    @Test
    fun `mothers and fathers see what official pages say, what the AI knows, and what nobody knows`() {
        country("CH")
        start()
        open()
        waitFor("Safe to drink")
        assertTrue(has("Dos and don’ts") && has("For mothers and fathers"))
        draw("dos")
        assertTrue(has("Up to 150 cm") && has("0–5 years") && has("Half price: 6–15 years"))
        assertEquals(1, screen.onAllNodes(hasText("Most mothers do it openly", substring = true) and hasText("From your AI, not checked")).fetchSemanticsNodes().size)
        assertEquals(1, screen.onAllNodes(hasText("Child seat in a taxi") and hasText("Unknown, ask the locals")).fetchSemanticsNodes().size)
        show("Lines without a note")
        draw("family")
        assertTrue(has("Big supermarkets often have a changing table."))
        tap("Changing tables and nursing rooms")
        waitFor("Nursing rooms in Google Maps")
        // On top, above what was found, and in view although the button was far below.
        screen.onNode(hasText("Big supermarkets", substring = true)).assertIsDisplayed()
        val tip = screen.onNode(hasText("Big supermarkets", substring = true)).fetchSemanticsNode().positionInRoot.y
        assertTrue(tip < screen.onNode(hasText("Nursing rooms in Google Maps")).fetchSemanticsNode().positionInRoot.y)
        draw("family-baby")
    }

    @Test
    fun `outside Europe there is no word about supermarkets, and the page is in the user's language`() {
        country("EG")
        speaks("de")
        start()
        open()
        waitFor("Was man tut und was nicht")
        waitFor("Für Mütter und Väter")
        waitFor("Unbekannt, frag die Einheimischen")
        show("Wickeltische und Stillräume")
        draw("family-de")
        assertTrue(!has("Supermärkte") && !has("offiziellen Seiten") && !has("Breastfeeding"))
    }

    @Test
    fun `an old text that can't be renewed is still there, with its date`() {
        country("CH")
        start()
        open()
        waitFor("Safe to drink")
        app.settings.change { copy(global = global.copy(countryRenewal = CountryRenewal(sinceMillis = Long.MAX_VALUE))) }
        app.keys.remove(AiService.Claude.name, null)
        screen.onAllNodes(hasContentDescription("Close")).onFirst().performClick()
        open()
        waitFor("I can’t write about this country right now")
        assertTrue(has("Safe to drink") && screen.onAllNodes(hasText("Written on: ", substring = true)).fetchSemanticsNodes().size == 1)
        draw("old-text")
    }

    @Test
    fun `without a key for the AI, there is general advice and the money, and the way to the key`() {
        country("PL")
        start()
        app.keys.remove(AiService.Claude.name, null)
        open()
        waitFor("I can’t write about this country right now")
        draw("no-texts")
        assertTrue(has("National day: ") && has("Friendly everywhere") && has("Polish Zloty") && has("Type C, E · 230 V") && !has("Safe to drink"))
    }

    @Test
    fun `without internet the page says why, and another try brings it`() {
        country("PL")
        start()
        isOffline = true
        open()
        waitFor("Your AI doesn’t write without them")
        draw("no-sources")
        isOffline = false
        tap("Try again")
        waitFor("Safe to drink")
    }

    private fun goTo(title: String, latitude: Double, longitude: Double) = scenario.onActivity {
        it.map.goTo(FoundPlace(Article(77, "en", title, latitude, longitude, "https://x/77", 1, placeType = "city", isBroad = true)))
    }

    @Test
    fun `the panel follows the town that was searched for, and comes back`() {
        app.country.find = { latitude, _ -> if (latitude > 45) "CH" else "ES" }
        start()
        open()
        waitFor("“Kaixo”")
        goTo("Geneva", 46.204, 6.143)
        waitFor("This is about Geneva.")
        waitFor("“Bonjour”")
        draw("away")
        assertTrue(has("Switzerland") && !has("“Kaixo”"))
        choose(red)
        waitFor("These numbers are for Geneva, not for where you are.")
        draw("away-emergency")
        assertTrue(has("117"))
        choose("Toilets")
        waitUntil("the question") { asked.any { "6.143" in it } }
        tap("Back to me")
        waitUntil("the toilets here") { has("150 m, south") }
        assertTrue(!has("Geneva"))
        choose(info)
        waitFor("“Kaixo”")
        // Opened only after the search, it is about the town too.
        screen.onNodeWithContentDescription("Close").performClick()
        goTo("Lugano", 46.004, 8.951)
        open()
        waitFor("“Buongiorno”")
        scenario.onActivity { it.map.follow() }
        waitFor("“Kaixo”")
        // Also when a travel guide was open above it.
        screen.onNodeWithContentDescription("Close").performClick()
        goTo("Lugano", 46.004, 8.951)
        open()
        waitFor("“Buongiorno”")
        scenario.onActivity {
            it.map.openGuide(Article(7, "en", "Lugano", 46.004, 8.951, "https://en.wikivoyage.org/wiki/Lugano", revision = 1, isVoyage = true))
            it.map.follow()
            it.map.closeGuide()
        }
        waitFor("“Kaixo”")
        assertTrue(!has("This is about Lugano."))
    }

    private val red = "Emergency numbers"

    private fun dialled() = shadowOf(app).nextStartedActivity?.let { it.action to it.dataString }

    private fun country(vararg codes: String) {
        app.country.more = codes.drop(1)
        app.country.code = codes.firstOrNull()
    }

    @Test
    fun `the red button shows the emergency numbers of the country, and a tap fills one in on the phone`() {
        country("FR")
        start()
        open()
        // The country is chosen at the start.
        screen.onNodeWithContentDescription(info).assertIsSelected()
        choose(red)
        waitFor("France. A tap opens the phone app.")
        draw("emergency-france")
        screen.onNodeWithText("Better not").assertDoesNotExist()
        screen.onNodeWithContentDescription(info).assertIsNotSelected()
        tap("Ambulance")
        assertEquals(Intent.ACTION_DIAL to "tel:15", dialled())
        tap("Emergency")
        assertEquals(Intent.ACTION_DIAL to "tel:112", dialled())
        choose(info)
        waitFor("Better not")
    }

    @Test
    fun `the red button and the country stay in place while the others move`() {
        start()
        open()
        fun left(what: SemanticsMatcher) = screen.onNode(what).fetchSemanticsNode().positionInRoot.x
        val (before, all) = left(hasContentDescription(red)) to left(hasContentDescription(info))
        val toilets = left(hasContentDescription("Toilets"))
        assertTrue(before < all && all < toilets)
        choose("Hospitals")
        waitFor("Sample Hospital")
        draw("emergency-swiped")
        assertEquals(before to all, left(hasContentDescription(red)) to left(hasContentDescription(info)))
        assertTrue(left(hasContentDescription("Toilets")) < toilets)
    }

    @Test
    fun `near a border both countries are there, and what isn't confirmed is said`() {
        country("ES", "FR")
        start()
        open()
        choose(red)
        waitFor("You are close to a border: Spain and France")
        draw("emergency-border")
        assertTrue(has("Only in France") && !has("Only in Spain"))
    }

    @Test
    fun `where no number is confirmed, the app says so`() {
        country("LY")
        start()
        open()
        choose(red)
        waitFor("I have no confirmed number here for: Police, Ambulance, Fire brigade")
        draw("emergency-none")
    }

    @Test
    fun `where one is missing, the others are there`() {
        country("MY")
        start()
        open()
        choose(red)
        waitFor("I have no confirmed number here for: Fire brigade")
        assertTrue(has("999"))
    }

    private fun startWithoutPosition() {
        app.emergencyCountries.save(listOf("ES"), app.wallClock.epochMillis() - 3_600_000)
        // Wikivoyage has nothing about the country.
        app.http.otherwise = { HttpAnswer(404, "") }
        app.keys.save(AiService.Geoapify.name, null, ApiKey.of("not-a-real-key-1234")!!)
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        screen.onNodeWithContentDescription(button).performClick()
        waitFor("About the country")
        choose(red)
    }

    @Test
    fun `without a position, the last country is named with its time`() {
        startWithoutPosition()
        waitFor("You were last in Spain")
        draw("emergency-no-position")
        assertTrue(has("112") && has("Choose the country"))
    }

    /** Not on the simulated Android 12: there, a dialog with any text field keeps the test busy for ever, also one without anything of this app. */
    @Test
    @Config(sdk = [37])
    fun `without a position, another country can be chosen`() {
        startWithoutPosition()
        tap("Choose the country")
        waitFor("Albania")
        screen.onNodeWithText("Andorra").performClick()
        waitFor("Andorra. A tap opens the phone app.")
        assertTrue(has("110") && has("116") && has("118") && has("Choose the country"))
    }

    @Test
    fun `the wheelchair shows only accessible toilets, asked for then, and the others have no sign`() {
        start()
        open()
        choose("Accessible toilets")
        waitFor("700 m, south")
        draw("accessible")
        assertEquals(8, asked.size)
        assertTrue(!has("300 m"))
        choose("Benches")
        waitFor("43 m, north")
        choose("Accessible toilets")
        waitFor("700 m, south")
        assertEquals(8, asked.size)
        // Without internet, the failure belongs to this choice alone.
        screen.onNodeWithContentDescription("Close").performClick()
        answer = { if ("conditions" in it) HttpAnswer(503, "") else FakeHttpClient.amenities(it) }
        app.safeStore.write(NearbyAmenities.FILE, "[]")
        open()
        choose("Accessible toilets")
        waitFor("Not everything could be looked up")
        assertTrue(has("Accessible toilets in Google Maps"))
        choose("Water")
        waitFor("100 m, north")
        assertTrue(!has("Not everything could be looked up"))
    }

    @Test
    fun `the baby shows changing tables, asked for then, and where to nurse is looked up in Google Maps`() {
        start()
        open()
        val before = asked.size
        choose("Baby changing")
        waitFor("900 m, south")
        draw("baby")
        assertEquals(before + 1, asked.size)
        assertTrue(has("Free, with wheelchair access, for women and men") && has("In the women’s toilet"))
        tap("Nursing rooms in Google Maps")
        assertEquals("geo:0,0?q=breastfeeding+room", opened())
        choose("Toilets")
        waitFor("Free, with wheelchair access, with changing table")
        draw("toilets-with-table")
        assertEquals(before + 1, asked.size)
        // One for both is behind all three symbols.
        choose("Accessible toilets")
        waitFor("700 m, south")
        assertTrue(has("Free, with wheelchair access, with changing table"))
        draw("wheelchair-with-table")
    }

    @Test
    fun `without a changing table nearby, both ways to Google Maps are there`() {
        answer = { HttpAnswer(200, """{"type":"FeatureCollection","features":[]}""") }
        start()
        open()
        choose("Baby changing")
        waitFor("Nothing found nearby")
        draw("no-baby")
        assertTrue(has("Look within 3.0 km") && has("Nursing rooms in Google Maps"))
        tap("Baby changing in Google Maps")
        assertEquals("geo:0,0?q=baby+changing+room", opened())
    }

    @Test
    fun `the wheelchair tapped while the others are on their way pays for nothing twice`() {
        val isReady = CountDownLatch(1)
        answer = { isReady.await(10, TimeUnit.SECONDS); FakeHttpClient.amenities(it) }
        start()
        screen.onNodeWithContentDescription(button).performClick()
        choose("Toilets")
        waitFor("Looking around you…")
        choose("Accessible toilets")
        isReady.countDown()
        waitFor("700 m, south")
        assertEquals(8, asked.size)
    }

    @Test
    fun `cash machines and the others are further along the line, cost one credit each, and say if they are open`() {
        start()
        open()
        choose("Pharmacies")
        waitFor("Sample Pharmacy")
        draw("pharmacies")
        assertEquals(7, asked.size)
        screen.onNodeWithContentDescription("Map with 4 places", substring = true).assertExists()
        fun top(text: String) = screen.onNodeWithText(text, substring = true).fetchSemanticsNode().positionInRoot.y
        assertTrue(top("Sample Pharmacy") < top("Blue Pharmacy") && top("Garden Pharmacy") < top("Corner Pharmacy"), "the closed one is last")
        assertTrue(Regex("Open until (20:00|8:00.PM)").containsMatchIn(textOf("Open until")), textOf("Open until"))
        assertTrue(Regex("Closed, opens tomorrow at 0?8:00").containsMatchIn(textOf("Closed, opens tomorrow")))
        assertTrue(has("Opening hours not known") && has("only in summer"))
        assertTrue(!has("Open pharmacies in Google Maps"))
        choose("Cash machines")
        waitFor("Sample Bank")
        draw("cash")
        assertTrue(has("Always open") && !has("Opening hours not known"))
        choose("Police")
        waitFor("City Police")
        draw("police")
        assertTrue(has("Police station"))
        tap("City Police")
        assertEquals("google.navigation:q=43.31450,-1.98210&mode=w", opened())
        choose("Hospitals")
        waitFor("Sample Hospital")
        draw("hospitals")
        assertTrue(has("With emergency room") && has("4.2 km") && !has("Closed"))
        assertTrue(has("Only this country is searched: Spain.") && asked.any { "countrycode%3Aes" in it })
        choose("Pharmacies")
        waitFor("Sample Pharmacy")
        assertEquals(7, asked.size)
    }

    @Test
    fun `after a hospital far away, the map is as close as before`() {
        start()
        open()
        fun zoom(): Double {
            var zoom = 0.0
            scenario.onActivity { zoom = it.map.view!!.zoom }
            return zoom
        }
        val before = zoom()
        choose("Hospitals")
        waitFor("Sample Hospital")
        assertTrue(zoom() < before)
        choose("Toilets")
        waitFor("150 m, south")
        assertEquals(before, zoom())
        choose("Hospitals")
        waitFor("Sample Hospital")
        screen.onNodeWithContentDescription("Close").performClick()
        waitFor("Old mill")
        assertEquals(before, zoom())
        // What the user has chosen with two fingers or a button stays.
        open()
        choose("Hospitals")
        waitFor("Sample Hospital")
        val far = zoom()
        screen.onNodeWithContentDescription("Zoom in").performClick()
        waitUntil("the closer map") { zoom() > far }
        val own = zoom()
        screen.onNodeWithContentDescription("Close").performClick()
        waitFor("Old mill")
        assertEquals(own, zoom())
    }

    @Test
    fun `when every pharmacy is closed, Google Maps looks for an open one`() {
        answer = { if ("pharmacy" in it) HttpAnswer(200, """{"features":[{"properties":{"name":"Old Pharmacy","lat":43.318,"lon":-1.9821,"opening_hours":"Mo-Fr 09:00-17:30"}}]}""") else FakeHttpClient.amenities(it) }
        start()
        open()
        choose("Pharmacies")
        waitFor("Old Pharmacy")
        draw("all-closed")
        tap("Open pharmacies in Google Maps")
        assertEquals("geo:0,0?q=pharmacy+open+now", opened())
    }

    @Test
    fun `none in the own country says so, and without knowing it, each has its country`() {
        answer = { if ("countrycode" in it) HttpAnswer(200, """{"features":[]}""") else if ("hospital" in it) HttpAnswer(200, """{"features":[{"properties":{"name":"Hendaye Hospital","lat":43.318,"lon":-1.9821,"country_code":"fr"}}]}""") else FakeHttpClient.amenities(it) }
        start()
        open()
        choose("Police")
        waitFor("Nothing found nearby")
        assertTrue(has("no police station within 10 km") && has("Only this country is searched: Spain."))
        draw("none-in-country")
        isCountryKnown = false
        app.safeStore.write(OwnCountry.FILE, "[]")
        // Opened again, because all were asked for together.
        app.safeStore.write(NearbyAmenities.FILE, "[]")
        screen.onNodeWithContentDescription("Close").performClick()
        open()
        choose("Hospitals")
        waitFor("Hendaye Hospital")
        assertTrue(has("France") && !has("Only this country"))
        draw("country")
    }

    @Test
    fun `a failure of one kind isn't shown with the next one`() {
        answer = { if ("pharmacy" in it) HttpAnswer(503, "") else FakeHttpClient.amenities(it) }
        start()
        open()
        choose("Pharmacies")
        waitFor("Not everything could be looked up")
        assertTrue(has("Pharmacies in Google Maps"))
        choose("Police")
        waitFor("City Police")
        assertTrue(!has("Not everything could be looked up"))
    }

    @Test
    @Config(sdk = [37], qualifiers = "w844dp-h390dp-xhdpi")
    fun `with the phone turned everything is there`() {
        start()
        open()
        draw("turned")
        choose("Benches")
        waitFor("60 m, south")
    }

    @Test
    @Config(sdk = [31], qualifiers = "w320dp-h568dp-xhdpi")
    fun `on a small phone with the largest font the choices stay in one line`() {
        app.resources.configuration.fontScale = 2f
        start()
        // In the first seconds, the large note about the map lies over the buttons.
        waitUntil("the note is gone") {
            screen.mainClock.advanceTimeBy(1_000)
            !has("OpenStreetMap contributors")
        }
        open()
        draw("small")
        choose("Benches")
        waitFor("60 m, south")
    }

    @Test
    fun `a tap on a sign puts it at the top, and one beside the signs does nothing`() {
        start()
        open()
        choose("Toilets")
        waitFor("150 m, south")
        var at = Offset.Zero
        scenario.onActivity {
            val now = it.map.screen!!
            val far = it.map.amenitiesOnMap().last { one -> one.kind == AmenityKind.Toilet && one.latitude < 43.3172 }
            at = it.map.view!!.onScreen(far.latitude, far.longitude, now).let { spot -> Offset(spot.x.toFloat(), spot.y.toFloat()) }
        }
        val map = screen.onNodeWithContentDescription("They are also in the list below", substring = true)
        map.performTouchInput { click(at) }
        waitUntil("the chosen one") {
            var isChosen = false
            scenario.onActivity { isChosen = it.map.amenities?.chosen != null }
            isChosen
        }
        draw("chosen")
        map.performTouchInput { click(at + Offset(200f, 0f)) }
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(1))
        scenario.onActivity { assertNotNull(it.map.amenities?.chosen) }
    }

    @Test
    fun `the way back closes them, and the open place is there again`() {
        start()
        tap("Old mill")
        waitFor("There is no introduction right now.")
        open()
        screen.onNodeWithText("Listen").assertDoesNotExist()
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitFor("Listen")
        scenario.onActivity { assertNull(it.map.amenities) }
        // So does a second tap on the button.
        open()
        screen.onNodeWithContentDescription(button).performClick()
        waitFor("Listen")
    }

    @Test
    fun `nothing nearby offers a wider look, and then Google Maps`() {
        answer = { HttpAnswer(200, """{"type":"FeatureCollection","features":[]}""") }
        start()
        open()
        choose("Toilets")
        waitFor("Nothing found nearby")
        draw("nothing")
        val nothing = answer
        answer = { HttpAnswer(503, "") }
        tap("Look within 3.0 km")
        waitFor("Not everything could be looked up")
        answer = nothing
        asked.clear()
        tap("Try again")
        waitUntil("the wider look") { asked.size == 1 && !has("Looking around you…") }
        assertTrue(asked.all { "3000" in it })
        assertTrue(!has("Look within"))
        tap("Toilets in Google Maps")
        assertEquals("geo:0,0?q=public+toilet", opened())
    }

    @Test
    fun `a failure is explained, can be tried again, and Google Maps still helps`() {
        answer = { HttpAnswer(503, "") }
        start()
        open()
        choose("Toilets")
        waitFor("Not everything could be looked up")
        draw("failed")
        assertTrue(has("Toilets in Google Maps"))
        answer = FakeHttpClient::amenities
        tap("Try again")
        waitFor("150 m, south")
        assertTrue(!has("Not everything could be looked up"))
    }

    @Test
    @Config(sdk = [37])
    fun `with the largest font everything can be reached`() {
        app.resources.configuration.fontScale = 2f
        start()
        open()
        draw("large")
        waitFor("For mothers and fathers")
        show("Child seat in a taxi")
        draw("large-family")
        show("Customs and good to know")
        val rows = listOf("Toilets", "Accessible toilets", "Water", "Benches").map { screen.onNodeWithContentDescription(it).fetchSemanticsNode().positionInRoot.y }
        assertEquals(1, rows.distinct().size, "all in one line")
        choose("Benches")
        waitFor("60 m, south")
        draw("large-benches")
        choose("Baby changing")
        waitFor("900 m, south")
        draw("large-baby")
        tap("Nursing rooms in Google Maps")
        assertEquals("geo:0,0?q=breastfeeding+room", opened())
        choose(red)
        waitFor("United States")
        draw("large-emergency")
        choose("Benches")
        tap("Bench")
        assertEquals("google.navigation:q=43.31759,-1.98210&mode=w", opened())
    }
}
