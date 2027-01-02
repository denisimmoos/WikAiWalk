package app.wikaiwalk.photo

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentDialog
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performTouchInput
import androidx.core.view.children
import org.robolectric.shadows.ShadowDialog
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.IntentCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.WorldApplication
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.photo.FakeSoundPlayer
import app.wikaiwalk.core.photo.FakeSoundWorkshop
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.places.placeWithOnlyName
import app.wikaiwalk.core.voice.StoryOrigin
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.ToldStory
import app.wikaiwalk.core.voice.VoiceResult
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import app.wikaiwalk.voice.SilentVoice
import java.time.Duration
import java.util.Collections
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

class PlacePostcardApplication : WorldApplication() {
    override val photoFiles = FakePhotoFiles()
    override val soundPlayer = FakeSoundPlayer()
    override val soundWorkshop = FakeSoundWorkshop()

    /** Where OpenWeather was asked for the weather. */
    val weatherQuestions: MutableList<String> = Collections.synchronizedList(mutableListOf())
    override val http = object : HttpClient by world {
        override suspend fun get(url: String, headers: Map<String, String>): HttpAnswer {
            if ("openweathermap" in url) weatherQuestions += url
            return world.get(url, headers)
        }
    }
}

/** From the share button on the picture of a place to the share menu of the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = PlacePostcardApplication::class, qualifiers = "w390dp-h844dp-xhdpi")
class PlacePostcardInAppTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: PlacePostcardApplication = ApplicationProvider.getApplicationContext()
    private var scenario: ActivityScenario<MainActivity>? = null
    private val title = "Sight 43301 -1902"

    @After
    fun close() {
        app.storyTeller.stop()
        scenario?.close()
    }

    private fun open() {
        val locations = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        app.settings.change { copy(global = global.copy(countsSteps = false)) }
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        shadowOf(locations).setLocationEnabled(true)
        shadowOf(locations).setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor("Looking for your position…")
        shadowOf(locations).simulateLocation(
            Location(LocationManager.FUSED_PROVIDER).apply {
                // The user stands a little next to the place.
                latitude = 43.30111
                longitude = -1.90222
                accuracy = 5f
                time = app.wallClock.epochMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
        waitFor(title)
        tap(title)
        waitUntil("the button") { has("Share $title as a postcard") }
    }

    private fun waitUntil(what: String, isTrue: () -> Boolean) {
        try {
            screen.waitUntil(10_000) {
                shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
                isTrue()
            }
        } catch (e: Throwable) {
            val texts = screen.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString() }
            throw AssertionError("Not: $what. There is $texts, ${ShadowLog.getLogsForTag("PlacePostcard").map { it.msg + it.throwable?.stackTraceToString() }}", e)
        }
    }

    private fun isThere(text: String) = screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    private fun has(label: String) = screen.onAllNodes(hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(text: String) = waitUntil(text) { isThere(text) }
    private fun tap(text: String) {
        waitFor(text)
        val nodes = screen.onAllNodes(hasText(text))
        if (screen.onAllNodes(hasText(text) and hasAnyAncestor(hasScrollAction())).fetchSemanticsNodes().isNotEmpty()) nodes.onLast().performScrollTo()
        nodes.onLast().performClick()
    }

    /** While a story is told, the text moves along with it, and the button may be above what the user sees. */
    private fun startSharing() = screen.onAllNodes(hasContentDescription("Share $title as a postcard")).onLast().performScrollTo().performClick()

    /** The button in the foot, which waits until the picture shows what the user wishes. */
    private fun share() {
        waitUntil("Share") { isThere("Share") && has("Postcard: $title") }
        screen.onAllNodes(hasText("Share")).onLast().performClick()
    }

    private fun sent(): Intent {
        var menu: Intent? = null
        waitUntil("the share menu") {
            screen.waitForIdle()
            menu = menu ?: generateSequence { shadowOf(app).nextStartedActivity }.firstOrNull { it.action == Intent.ACTION_CHOOSER }
            menu != null
        }
        return IntentCompat.getParcelableExtra(menu!!, Intent.EXTRA_INTENT, Intent::class.java)!!
    }

    private fun Intent.words() = getStringExtra(Intent.EXTRA_TEXT)!!

    private fun article(): Article {
        var found: Article? = null
        scenario!!.onActivity { found = it.map.card?.place?.article }
        return found!!
    }

    private fun wasHeard() {
        app.toldStories.keep(ToldStory.of(article(), "en", listOf("Look at this.", "It is old."), StoryOrigin.Retold, profile = app.settings.user.value.chosen.id))
        app.yourPlaces.onHeard(article())
    }

    private fun addPhoto(id: Int): Long {
        app.photoFiles.gallery += "content://own/$id"
        return app.photos.add(listOf(NewPhoto("content://own/$id", 5_000L + id, isOwn = true)), YourPlace(article())).single().id
    }

    @Test
    fun `without listening, it goes out as a picture, and the app says to listen first`() {
        app.keys.save(AiService.OpenWeather.name, null, ApiKey.of("not-a-real-key-1234")!!)
        // The map asks for the weather of the user. Here only the postcard counts.
        app.settings.change { copy(global = global.withWeather(map = false)) }
        open()
        startSharing()
        waitFor("You have no photo of this place yet. The map comes on the right.")
        tap("Without a picture")
        waitFor("Listen to the place first")
        waitFor("A picture with links to tap")
        share()
        val sent = sent()
        assertEquals("image/jpeg", sent.type)
        assertEquals("content://app/WikAiWalk-postcard", IntentCompat.getParcelableExtra(sent, Intent.EXTRA_STREAM, Uri::class.java).toString())
        val words = sent.words()
        assertTrue(words.startsWith("$title\n\nOn the map: https://www.google.com/maps/") && "43.301" in words, words)
        assertTrue("Read more: https://x/" in words && words.endsWith("Made with WikAiWalk: https://github.com/denisimmoos/WikAiWalk/blob/development/README.md"), words)
        // Nobody learns where the user is.
        assertFalse("43.3011" in words || "1.9022" in words, words)
        assertEquals(listOf("lat=43.30&lon=-1.90"), app.weatherQuestions.map { it.substringAfter('?').substringBefore("&units") })
        assertEquals(1800, app.photoFiles.shared.single().width)
        assertTrue(app.phoneVoice.spoken.isEmpty())
    }

    @Test
    fun `after listening, the guide tells the same story in a video, over the photo`() {
        open()
        tap("Listen")
        waitUntil("it is told") { app.storyTeller.state.value is StoryState.Speaking }
        waitUntil("it is kept") { app.toldStories.all.value.isNotEmpty() }
        val story = app.toldStories.all.value.single()
        // Without an AI it is the whole article, of which the postcard gets the beginning.
        assertEquals(app.storyTeller.parts.value.take(story.parts.size), story.parts)
        assertTrue(story.parts.sumOf { it.length } in 1_500..2_500)
        val photo = addPhoto(1)
        val other = addPhoto(2)
        startSharing()
        waitFor("You have 2 photos of this place. The map comes on the right.")
        tap("Use this photo")
        waitFor("The guide tells the story")
        waitFor("A video with links to tap")
        share()
        val sent = sent()
        assertEquals("video/mp4", sent.type)
        assertTrue("Read more: " in sent.words())
        assertEquals(listOf("content://app/WikAiWalk-postcard"), app.soundWorkshop.videos)
        // The words that were spoken for the postcard, or are still there from listening.
        assertTrue(app.phoneVoice.spoken.containsAll(story.parts))
        assertTrue(photo != other && app.photoFiles.copies.isEmpty())
        // The sheet is gone, and the postcard is still there.
        waitFor("The guide tells the story")
        assertFalse(isThere("Making your postcard"))
    }

    @Test
    fun `the user can hear it first, or leave the voice out`() {
        open()
        wasHeard()
        startSharing()
        tap("Without a picture")
        tap("Listen to it")
        waitUntil("it plays") { app.soundPlayer.playing != null }
        waitUntil("its length") { isThere("0:01. The same words you have heard") }
        tap("Stop")
        waitUntil("it stops") { app.soundPlayer.playing == null }
        assertEquals(2, app.phoneVoice.spoken.size)
        tap("The guide tells the story")
        waitFor("A picture with links to tap")
        share()
        assertEquals("image/jpeg", sent().type)
        // It was spoken once, and never again.
        assertEquals(2, app.phoneVoice.spoken.size)
    }

    @Test
    fun `after hearing it, the user sends it with the voice, also at the second try on a full phone`() {
        open()
        wasHeard()
        startSharing()
        tap("Without a picture")
        tap("Listen to it")
        waitUntil("its length") { isThere("0:01. The same words you have heard") }
        app.photoFiles.hasSpaceForPostcards = false
        share()
        waitFor("Try again")
        app.photoFiles.hasSpaceForPostcards = true
        tap("Try again")
        waitUntil("no message") { !isThere("Try again") }
        share()
        assertEquals("video/mp4", sent().type)
        assertEquals(2, app.phoneVoice.spoken.size)
    }

    @Test
    fun `after another profile is chosen, its own story and voice go onto the postcard`() {
        open()
        wasHeard()
        startSharing()
        tap("Without a picture")
        tap("Listen to it")
        waitUntil("its length") { isThere("0:01. The same words you have heard") }
        val other = app.settings.user.value.profiles.first { it.id != app.settings.user.value.chosen.id }
        app.settings.change { copy(chosenId = other.id) }
        waitFor("You have heard it with another profile. Listen with this one, and its guide tells the story on your postcard.")
        app.toldStories.keep(ToldStory.of(article(), "en", listOf("Hop, hop."), StoryOrigin.Retold, profile = other.id))
        waitFor("The guide tells the story")
        share()
        assertEquals("video/mp4", sent().type)
        assertEquals(listOf("Look at this.", "It is old.", "Hop, hop."), app.phoneVoice.spoken)
    }

    @Test
    fun `while it is made, only its buttons stop it, and the screen stays on`() {
        app.soundWorkshop.isSlow = true
        open()
        wasHeard()
        startSharing()
        tap("Without a picture")
        waitFor("The guide tells the story")
        share()
        waitFor("50 %")
        val sheet = ShadowDialog.getLatestDialog() as ComponentDialog
        assertTrue(sheet.window!!.decorView.staysOn())
        screen.onAllNodes(isRoot()).onLast().performTouchInput { click(Offset(20f, 60f)) }
        screen.onAllNodes(isRoot()).onLast().performTouchInput { click(Offset(20f, height - 2f)) }
        scenario!!.onActivity { sheet.onBackPressedDispatcher.onBackPressed() }
        screen.waitForIdle()
        assertTrue(isThere("50 %") && sheet.isShowing)
        tap("Cancel")
        waitUntil("it is gone") { !isThere("Making your postcard") }
        assertTrue(isThere("The guide tells the story"))
        // The voice is still there for the next time.
        assertEquals(2, app.phoneVoice.spoken.size)
    }

    private fun View.staysOn(): Boolean = keepScreenOn || this is ViewGroup && children.any { it.staysOn() }

    @Test
    fun `when the voice or the video fails, the user reads it and can send the picture`() {
        open()
        wasHeard()
        startSharing()
        tap("Without a picture")
        app.phoneVoice.result = { VoiceResult.Failed }
        waitFor("The guide tells the story")
        share()
        waitFor("The guide can't tell the story now")
        app.phoneVoice.result = { VoiceResult.Done }
        app.soundWorkshop.works = false
        tap("Try again")
        waitUntil("the video fails too") { app.phoneVoice.spoken.size >= 2 && isThere("The guide can't tell the story now") }
        tap("Without the voice")
        waitUntil("no message") { !isThere("The guide can't tell the story now") }
        share()
        assertEquals("image/jpeg", sent().type)
    }

    @Test
    fun `a photo taken for the postcard belongs to the place as always, and comes onto it`() {
        open()
        startSharing()
        tap("Take a photo")
        waitUntil("the camera") { shadowOf(app).nextStartedActivity?.action == MediaStore.ACTION_IMAGE_CAPTURE }
        // Android ends the app while the camera is open, or only turns the phone.
        scenario!!.recreate()
        scenario!!.onActivity { it.photos.onCamera(isTaken = true) }
        waitFor("Your photo, tap to change it")
        val photo = app.photos.all.value.single()
        assertEquals(title, photo.place?.article?.title)
        waitUntil("the postcard") { has("Postcard: $title") }
        // The way back to the question, which now knows the photo.
        tap("Your photo, tap to change it")
        waitFor("You have 1 photo of this place. The map comes on the right.")
        tap("Without a picture")
        waitFor("The guide waves, tap to add a photo")
    }

    @Test
    fun `Listen now goes back to the place and begins the story`() {
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        open()
        startSharing()
        tap("Without a picture")
        tap("Listen now")
        waitUntil("it is told") { (app.storyTeller.state.value as? StoryState.Speaking)?.article?.title == title }
        assertFalse(isThere("Your postcard"))
        // A place that is taken out of "Heard" has to be listened to again.
        val card = screen.onAllNodes(hasContentDescription("Share $title as a postcard")).onLast()
        waitUntil("the text has moved along") { card.fetchSemanticsNode().boundsInRoot.isEmpty }
        waitUntil("heard") { app.toldStories.all.value.isNotEmpty() && app.yourPlaces.places.value.any { it.heardAtMillis != null } }
        startSharing()
        tap("Without a picture")
        waitFor("The guide tells the story")
        app.heardList.remove(setOf(article().key))
        waitFor("Listen to the place first")
    }

    @Test
    fun `a place with only a name shows neither map nor weather, because the user may stand there`() {
        app.keys.save(AiService.OpenWeather.name, null, ApiKey.of("not-a-real-key-1234")!!)
        // The map asks for the weather of the user. Here only the postcard counts.
        app.settings.change { copy(global = global.withWeather(map = false)) }
        open()
        val street = placeWithOnlyName("Calle Mayor", 43.30111, -1.90222, "Town")
        scenario!!.onActivity { it.placeCards.open(YourPlace(street.article, street.sight, isTappedPoint = true)) }
        tap("Without a picture")
        waitFor("The name in Google Maps, and WikAiWalk.")
        waitUntil("the postcard") { has("Postcard: Calle Mayor") }
        screen.onAllNodes(hasText("Share")).onLast().performClick()
        val words = sent().words()
        assertFalse("43.3" in words || "1.90" in words || "Read more" in words, words)
        assertTrue(app.weatherQuestions.isEmpty())
        assertNull(app.photos.all.value.firstOrNull())
    }

    @Test
    fun `closing the question leaves the place as it was`() {
        open()
        startSharing()
        waitFor("A picture for the left?")
        screen.onAllNodes(hasContentDescription("Close")).onLast().performClick()
        waitUntil("closed") { !isThere("A picture for the left?") }
        assertTrue(isThere(title))
    }
}
