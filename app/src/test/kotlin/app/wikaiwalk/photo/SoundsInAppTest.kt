package app.wikaiwalk.photo

import android.Manifest.permission.RECORD_AUDIO
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.photo.RecordingEnd
import app.wikaiwalk.core.photo.Sound
import app.wikaiwalk.core.photo.recorded
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.HttpAnswer
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

/** Records the sounds of photos, plays, shares and removes them, in the real app with a made-up microphone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class)
class SoundsInAppTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private lateinit var scenario: ActivityScenario<MainActivity>
    private val mill = YourPlace(Article(9, "en", "Old mill", 43.3172, -1.9821, "https://x/9", 1), starredAtMillis = 1)

    /** Photos 1 and 2 are of the mill, and 3 has no place. */
    private fun openGallery(vararg withSound: Int, mayRecord: Boolean = true) {
        if (mayRecord) shadowOf(app).grantPermissions(RECORD_AUDIO)
        app.http.otherwise = { HttpAnswer(404, "") }
        for (number in 1..3) {
            app.photoFiles.gallery += "content://own/$number"
            app.photos.add(listOf(NewPhoto("content://own/$number", 10_000L - number, isOwn = true)), mill.takeIf { number < 3 })
        }
        withSound.forEach { number ->
            val file = app.soundFiles.putBack("a.m4a") { it.write(recorded(24.0)); true }!!
            app.photos.giveSound("content://own/$number", Sound(file, 24, 5_000))
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        press("Your places")
        waitFor("Photos")
        screen.onNodeWithText("Photos").performClick()
        waitFor("Old mill")
    }

    @After
    fun close() = scenario.close()

    private fun waitUntil(what: String, isTrue: () -> Boolean) = screen.waitUntil(what, 15_000) {
        shadowOf(app.mainLooper).idleFor(Duration.ofMillis(10))
        isTrue()
    }

    private fun waitFor(text: String) = waitUntil(text) { screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun press(label: String) {
        waitUntil(label) { screen.onAllNodes(hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty() }
        screen.onAllNodes(hasContentDescription(label)).onLast().performClick()
    }

    private fun tap(text: String) {
        waitFor(text)
        screen.onAllNodes(hasText(text)).onLast().performClick()
    }

    /** At the end of a sheet that is longer than the screen. */
    private fun share() {
        waitFor("Share")
        screen.onAllNodes(hasText("Share")).onLast().performScrollTo().performClick()
    }

    private fun tiles(place: String) = screen.onAllNodes(hasContentDescription("$place, ", substring = true))

    private fun soundOf(number: Int) = app.photos.all.value.first { it.address == "content://own/$number" }.sound

    private fun selectAll() {
        tiles("Old mill")[0].performTouchInput { longClick() }
        waitFor("Share 1 photo")
        screen.onAllNodes(hasText("Select all"))[0].performClick()
        screen.onAllNodes(hasText("Select all"))[0].performScrollTo().performClick()
        waitFor("Share 3 photos")
    }

    private fun shared(): Pair<Intent, List<Uri>> {
        lateinit var menu: Intent
        waitUntil("share menu") {
            screen.waitForIdle()
            shadowOf(app).nextStartedActivity?.let { menu = it } != null
        }
        val sent = IntentCompat.getParcelableExtra(menu, Intent.EXTRA_INTENT, Intent::class.java)!!
        return sent to (IntentCompat.getParcelableArrayListExtra(sent, Intent.EXTRA_STREAM, Uri::class.java) ?: listOf(IntentCompat.getParcelableExtra(sent, Intent.EXTRA_STREAM, Uri::class.java)!!))
    }

    @Test
    fun `a sound is recorded, made louder, played and removed, and the photo stays`() {
        openGallery()
        tiles("Old mill")[0].performClick()
        tap("Add sound")
        waitFor("Recording the place")
        repeat(20) { shadowOf(app.mainLooper).idleFor(Duration.ofMillis(100)) }
        assertTrue(app.soundRecorder.isRunning)
        tap("Stop and keep")
        waitFor("0:24")
        assertFalse(app.soundRecorder.isRunning)
        waitUntil("louder") { soundOf(1)?.file?.endsWith("m4a") == true }
        assertEquals(listOf(8f), app.soundWorkshop.gains)
        screen.onNodeWithText("Add sound").assertDoesNotExist()
        press("Play the sound")
        waitFor("0:11 / 0:24")
        assertEquals(app.soundFiles.of(soundOf(1)!!.file), app.soundPlayer.playing)
        app.soundPlayer.end(couldBeHeard = true)
        waitFor("0:24")
        press("Play the sound")
        press("Next photo")
        waitFor("Add sound")
        assertNull(app.soundPlayer.playing)
        press("Photo before")
        press("Remove sound")
        tap("Remove sound")
        waitFor("Sound removed")
        assertNull(soundOf(1))
        assertEquals(3, app.photos.all.value.size)
        waitFor("Add sound")
    }

    @Test
    fun `a call or leaving the app keeps what was heard until then`() {
        openGallery()
        tiles("Old mill")[0].performClick()
        app.soundWorkshop.works = false
        tap("Add sound")
        waitFor("Recording the place")
        app.soundRecorder.end(RecordingEnd.Interrupted)
        waitFor("Saved. Another app needs the microphone")
        assertEquals(24, soundOf(1)?.seconds)
        press("Next photo")
        tap("Add sound")
        waitFor("Recording the place")
        // Turning the phone changes nothing.
        scenario.recreate()
        waitFor("Recording the place")
        scenario.moveToState(Lifecycle.State.CREATED)
        assertFalse(app.soundRecorder.isRunning)
        assertNotNull(soundOf(2))
    }

    @Test
    fun `each way in which nothing is recorded has its message, and the photo is as before`() {
        openGallery(mayRecord = false)
        tiles("Old mill")[0].performClick()
        tap("Add sound")
        scenario.onActivity { it.onRequestPermissionsResult(shadowOf(it).lastRequestedPermission.requestCode, arrayOf(RECORD_AUDIO), intArrayOf(PackageManager.PERMISSION_DENIED)) }
        waitFor("The microphone is off")
        waitFor("Open settings")
        tap("OK")
        shadowOf(app).grantPermissions(RECORD_AUDIO)
        app.soundRecorder.isBlocked = true
        tap("Add sound")
        waitFor("There is no recording")
        tap("OK")
        app.soundRecorder.isBlocked = false
        app.soundRecorder.seconds = 0.0
        tap("Add sound")
        tap("Stop and keep")
        waitFor("Nothing was recorded")
        tap("OK")
        app.soundRecorder.seconds = 9.0
        tap("Add sound")
        tap("Throw away")
        waitFor("Add sound")
        assertNull(soundOf(1))
    }

    @Test
    fun `only the ticked sounds go along, each as a video, and photos without one are not asked about`() {
        openGallery(1, 3)
        selectAll()
        screen.onNodeWithText("Share 3 photos").performClick()
        waitFor("2 of them have a sound. Tick the sounds you want to send too.")
        waitFor("1 picture and 2 videos")
        val ticks = screen.onAllNodes(isToggleable() and hasText("0:24", substring = true))
        ticks.assertCountEquals(2)
        ticks.onLast().assertIsOn().performClick().assertIsOff()
        waitFor("2 pictures and 1 video")
        press("Play the sound")
        assertNotNull(app.soundPlayer.playing)
        share()
        val (sent, files) = shared()
        assertNull(app.soundPlayer.playing)
        assertEquals("*/*", sent.type)
        assertEquals(listOf("content://app/video-1", "content://app/2", "content://app/3"), files.map { it.toString() })
        assertEquals(listOf("content://own/1"), app.soundWorkshop.videos)
        waitFor("Select")
        tiles("Old mill")[1].performClick()
        tap("Share")
        assertEquals("image/jpeg", shared().first.type)
    }

    @Test
    fun `a phone that can't make the video sends the photo and says so`() {
        openGallery(1)
        app.soundWorkshop.works = false
        tiles("Old mill")[0].performClick()
        tap("Share")
        waitFor("It has a sound. Do you want to send it too?")
        tap("Share")
        val (sent, files) = shared()
        assertEquals("image/jpeg", sent.type)
        assertEquals("content://app/1".toUri(), files.single())
        waitFor("Shared, but a sound couldn't go along")
    }

    @Test
    fun `a single postcard plays its sound and keeps its links`() {
        openGallery(1)
        tiles("Old mill")[0].performTouchInput { longClick() }
        tap("Share postcard")
        waitFor("Send the sound too")
        // On the list behind it, and on the postcard.
        val marks = screen.onAllNodes(hasContentDescription("With sound, 0:24", substring = true), useUnmergedTree = true)
        val before = marks.fetchSemanticsNodes().size
        screen.onNode(isToggleable() and hasText("Send the sound too")).performClick().assertIsOff()
        marks.assertCountEquals(before - 1)
        screen.onNode(isToggleable() and hasText("Send the sound too")).performClick().assertIsOn()
        share()
        val (sent, files) = shared()
        assertEquals("video/mp4", sent.type)
        assertEquals("content://app/video-1".toUri(), files.single())
        assertEquals(listOf("content://app/postcard-1"), app.soundWorkshop.videos)
        assertTrue("On the map: " in sent.getCharSequenceExtra(Intent.EXTRA_TEXT).toString())
    }

    @Test
    fun `among several, the postcard plays the sound of its photo, and nobody gets it twice`() {
        openGallery(1, 2)
        selectAll()
        tap("Share postcard")
        // Three photos and a postcard. The second photo has a sound that is on no postcard.
        waitFor("2 pictures and 2 videos")
        share()
        val (sent, files) = shared()
        assertEquals("*/*", sent.type)
        assertEquals(listOf("content://app/1", "content://app/video-2", "content://app/3", "content://app/video-4"), files.map { it.toString() })
        assertEquals(listOf("content://own/2", "content://app/postcard-1"), app.soundWorkshop.videos)
        assertNull(sent.getCharSequenceExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `the sounds of several photos can be removed together, and the photos stay`() {
        openGallery(1, 3)
        selectAll()
        press("Remove 3 photos")
        waitFor("Remove 3 photos?")
        tap("Only the 2 sounds")
        tap("Remove 2 sounds")
        waitFor("Sounds removed")
        assertEquals(3, app.photos.all.value.size)
        assertEquals(3, app.photoFiles.gallery.size)
        assertTrue(app.photos.all.value.none { it.sound != null })
        assertEquals(0, app.filesDir.resolve("sounds").list()?.size)
    }

    @Test
    fun `the sound goes with its removed photo`() {
        openGallery(1, 3)
        tiles("Old mill")[0].performTouchInput { longClick() }
        press("Remove 1 photo")
        waitFor("The sound of a photo goes with it, and can't be brought back.")
        tap("Remove photo")
        waitFor("Removed")
        assertEquals(1, app.filesDir.resolve("sounds").list()?.size)
    }
}
