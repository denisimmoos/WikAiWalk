package app.wikaiwalk.map

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.toSize
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.map.LanguageMap
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.map.Download
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Where the makers of the map stand, and that they cover none of the buttons. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class, qualifiers = "w390dp-h844dp-xhdpi")
class CreditsInAppTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private lateinit var scenario: ActivityScenario<MainActivity>

    @After
    fun close() = scenario.close()

    private val info = hasContentDescription("Who made this map")
    private val profile = hasContentDescription("Profile: ", substring = true)
    private val above = listOf("Global settings", "Profiles", "Your places", "Search a place or a town", "Zoom in", "Zoom out")

    private fun has(what: SemanticsMatcher) = screen.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(what: SemanticsMatcher) = screen.waitUntil(15_000) {
        shadowOf(app.mainLooper).idle()
        has(what)
    }

    /** Also right for the card, which is a window of its own. */
    private fun SemanticsNodeInteraction.place() = fetchSemanticsNode().let { Rect(it.positionOnScreen, it.size.toSize()) }

    private fun start() {
        app.settings.change { copy(global = global.copy(mapLanguage = "de")) }
        app.languageMaps.isPossible = true
        app.files.answerFor = { url -> if (url == LanguageMap.STYLE_ADDRESS) Download(200, """{"sources":{},"layers":[]}""".encodeToByteArray()) else null }
        app.http.otherwise = { url ->
            if ("gscoord" in url) HttpAnswer(200, """{"query":{"pages":[{"pageid":9,"title":"Old mill","fullurl":"https://x/9","coordinates":[{"lat":43.3174,"lon":-1.9821}]}]}}""")
            else HttpAnswer(404, "")
        }
        val locations = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(locations).setLocationEnabled(true)
        shadowOf(locations).setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor(hasText("Looking for your position…"))
        shadowOf(locations).simulateLocation(
            Location(LocationManager.FUSED_PROVIDER).apply {
                latitude = 43.3172
                longitude = -1.9821
                accuracy = 5f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
        waitFor(hasText("Old mill"))
        waitFor(info)
    }

    private fun fold() = screen.mainClock.advanceTimeBy(5_500)

    private fun assertCoversNoButton(actions: List<SemanticsMatcher>) {
        screen.onNode(info).performClick()
        val card = screen.onNode(hasText("Data from OpenStreetMap")).place().let { last -> Rect(screen.onNode(hasText("OpenFreeMap")).place().topLeft, last.bottomRight) }
        for (button in above.map { hasContentDescription(it) } + actions + info + profile) {
            val other = screen.onNode(button).place()
            assertTrue(!card.overlaps(other), "${button.description}: $other under $card")
        }
    }

    @Test
    fun `the line at the start covers nothing, then the name of the profile takes its place`() {
        start()
        val line = hasText("OpenFreeMap", substring = true)
        val start = screen.onNode(line).place()
        for (button in above.map { hasContentDescription(it) } + hasContentDescription("Take a photo")) {
            val other = screen.onNode(button).place()
            assertTrue(!start.overlaps(other), "${button.description}: $other under $start")
        }
        assertTrue(!has(profile))
        fold()
        assertTrue(!has(line))
        // Its text begins behind a small space.
        assertEquals(start.left, screen.onNode(profile).place().left, 14f)
        assertCoversNoButton(listOf(hasContentDescription("Take a photo")))
    }

    @Test
    fun `with an open place the card stays above its buttons`() {
        start()
        fold()
        screen.onNode(hasText("Old mill")).performScrollTo().performClick()
        waitFor(hasText("Listen"))
        val actions = listOf(hasContentDescription("Take a photo"), hasText("Listen"), hasText("Ask"))
        val name = screen.onNode(profile).place()
        for (button in actions) assertTrue(!name.overlaps(screen.onNode(button).place()), button.description)
        assertCoversNoButton(actions)
    }

    @Test
    @Config(sdk = [37], qualifiers = "w844dp-h390dp-xhdpi")
    fun `with the phone turned the card covers no button either`() {
        start()
        fold()
        screen.onNode(hasText("Old mill")).performScrollTo().performClick()
        waitFor(hasText("Listen"))
        assertCoversNoButton(listOf(hasContentDescription("Take a photo"), hasText("Listen"), hasText("Ask")))
    }
}
