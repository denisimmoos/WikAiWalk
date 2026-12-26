package app.wikaiwalk

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.FakeNetworkSource
import app.wikaiwalk.core.ai.FakeStoryModel
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.map.Download
import app.wikaiwalk.core.location.FakeCompass
import app.wikaiwalk.core.map.FakeFileSource
import app.wikaiwalk.core.settings.GuidedStart
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.translate.FakeTranslator
import app.wikaiwalk.core.walk.FakeVibrator
import app.wikaiwalk.core.wiki.FakeCountrySource
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.voice.SilentVoice
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.time.Duration
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A new phone in San Sebastián with a key that is not real. */
class ReadmeApplication : WikAiWalkApplication() {
    override val showsOpening = false
    override val http = FakeHttpClient()
    override val files = FakeFileSource()
    override val phoneVoice = SilentVoice(SilentVoice.LONG)
    override val store = MemoryTextStore().apply { write(GuidedStart.FILE, "{}") }
    override val keySource = MemoryKeySource()
    override val storyModel = FakeStoryModel()
    override val quickModel = FakeStoryModel()
    override val compass = FakeCompass().apply { degrees.value = 30.0 }
    override val network = FakeNetworkSource()
    override val country = FakeCountrySource("US")
    override val translator = FakeTranslator()
    override val vibrator = FakeVibrator()
    override fun phoneLanguage() = "en"
}

/**
 * Draws the pictures of the README. It only runs when asked for, because it loads the map from OpenStreetMap:
 * `./gradlew :app:testDebugUnitTest --tests '*ReadmePictures*' -PreadmePictures=docs/screenshots`
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], application = ReadmeApplication::class, qualifiers = "w390dp-h844dp-xhdpi")
class ReadmePictures {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: ReadmeApplication = ApplicationProvider.getApplicationContext()
    private val folder = File(System.getProperty("readmePictures")!!).apply { mkdirs() }
    private lateinit var scenario: ActivityScenario<MainActivity>

    private class Sight(val name: String, val description: String, val lat: Double, val lon: Double, val picture: String)

    private val sights = listOf(
        Sight("Plaza de la Constitución", "square in San Sebastián, Spain", 43.3238, -1.9846, "square"),
        Sight("Kursaal Congress Centre and Auditorium", "concert hall in San Sebastián, Spain", 43.3244, -1.9785, "kursaal"),
        Sight("Beach of La Concha", "beach in San Sebastián, Spain", 43.3187, -1.9868, "concha"),
        Sight("Monte Urgull", "hill in San Sebastián, Spain", 43.3243, -1.9885, "urgull"),
        Sight("Zurriola", "beach in San Sebastián, Spain", 43.3262, -1.9745, "zurriola"),
    )

    @Test
    fun draw() {
        start()
        save("map")

        tap("Kursaal Congress Centre and Auditorium")
        icon("Star for Kursaal Congress Centre and Auditorium")
        save("place")
        tap("Listen")
        save("story")
        app.storyTeller.stop()
        back()

        for (name in listOf("Plaza de la Constitución", "Monte Urgull")) {
            tap(name)
            icon("Star for $name")
            back()
        }
        icon("Your places")
        save("your-places")
        icon("Close")

        icon("Profiles")
        save("profiles")
        icon("Edit Hoppy the Bunny")
        save("profile")
        back()
        icon("Close")

        icon("Global settings")
        save("settings")
    }

    private fun start() {
        app.files.answerFor = { url -> if ("openstreetmap" in url) tile(url) else Download(200, picture(url)) }
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.storyModel.answer(
            "Look at the two glass cubes by the sea. This is the Kursaal, opened in 1999. " +
                "The Spanish architect Rafael Moneo designed it. The large hall inside has 1,800 seats. ",
        )
        app.http.otherwise = ::wikipedia

        val locations = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(locations).setLocationEnabled(true)
        shadowOf(locations).setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        settle()
        shadowOf(locations).simulateLocation(
            Location(LocationManager.FUSED_PROVIDER).apply {
                latitude = 43.3235
                longitude = -1.9803
                accuracy = 6f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
        settle()
    }

    private fun wikipedia(url: String): HttpAnswer = when {
        "gscoord" in url -> HttpAnswer(200, sights.withIndex().joinToString(",", """{"query":{"pages":[""", "]}}") { (i, it) ->
            """{"pageid":${i + 1},"title":"${it.name}","description":"${it.description}","fullurl":"https://en.wikipedia.org/wiki/$i",""" +
                """"thumbnail":{"source":"https://upload.wikimedia.org/${it.picture}.jpg","width":250,"height":166},""" +
                """"coordinates":[{"lat":${it.lat},"lon":${it.lon}}]}"""
        })
        // The pictures are drawn for this, so no photographer may stand below them.
        "imageinfo" in url -> FakeHttpClient.licence("https://upload.wikimedia.org/kursaal.jpg")
            .let { it.copy(body = it.body.replace("generalpoteito", "WikAiWalk").replace("CC BY-SA 2.5", "drawing")) }
        "pageids=2&" !in "$url&" -> HttpAnswer(404, "")
        "exintro" in url -> FakeHttpClient.saved("card-kursaal-en")
        else -> FakeHttpClient.saved("text-kursaal-en")
    }

    private fun picture(url: String): ByteArray {
        val name = sights.firstOrNull { it.picture in url }?.picture ?: "kursaal"
        return checkNotNull(javaClass.getResourceAsStream("/readme/$name.jpg")).use { it.readBytes() }
    }

    private fun tile(url: String): Download {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", "WikAiWalk README pictures (+https://github.com/denisimmoos/WikAiWalk)")
        return connection.inputStream.use { Download(200, it.readBytes()) }
    }

    private fun save(name: String) {
        settle()
        scenario.onActivity { activity ->
            val view = activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(folder, "$name.jpg").outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        }
    }

    private fun tap(text: String) = click(screen.onAllNodes(hasText(text)).onFirst())

    private fun icon(description: String) = click(screen.onAllNodes(hasContentDescription(description)).onFirst())

    private fun click(node: SemanticsNodeInteraction) {
        val scrolls = screen.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        if (scrolls) try { node.performScrollTo() } catch (_: AssertionError) { /* It is not in the part that scrolls. */ }
        node.performClick()
        settle()
    }

    private fun back() {
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    /** Lets pictures load and movements end. */
    private fun settle() {
        repeat(15) {
            screen.mainClock.advanceTimeBy(100)
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(100))
            Thread.sleep(30)
        }
        screen.waitForIdle()
    }
}
