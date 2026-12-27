package app.wikaiwalk.photo

import android.content.Context
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.photo.Guess
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.HttpAnswer
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class)
class PhotoViewModelTest {
    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private val place = YourPlace(Article(9, "en", "Old mill", 43.3172, -1.9821, "https://x/9", 1))
    private var now = 1_000_000_000L

    /** What Android keeps when it ends the app. */
    private val memory = SavedStateHandle()
    private fun started() = PhotoViewModel(app.photos, app.photoFiles, app.photoFinder, WallClock { now }, Dispatchers.Unconfined, memory)

    private fun waitUntil(isTrue: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (!isTrue()) {
            check(System.nanoTime() < end) { "Too slow" }
            shadowOf(app.mainLooper).idle()
            Thread.sleep(5)
        }
    }

    @Test
    fun `a photo finds its place although Android has ended the app behind the camera`() {
        assertNotNull(started().forCamera(place))
        val again = started()
        again.onCamera(isTaken = true)
        waitUntil { again.news != null }
        assertEquals("Old mill", Photos(app.store).all.value.single().place?.article?.title)
        // The same for a question that was open.
        assertNotNull(again.forCamera(null))
        started().run {
            onCamera(isTaken = true)
            waitUntil { page != null }
        }
        assertTrue(started().page!!.isAsking)
    }

    @Test
    fun `a cancelled camera doesn't take away the photo before`() {
        val model = started()
        model.forCamera(null)
        model.onCamera(isTaken = true)
        waitUntil { app.photos.all.value.isNotEmpty() }
        model.takeAnother(app.photos.all.value.single())
        model.forCamera(null)
        model.onCamera(isTaken = false)
        // Later, a photo for something else.
        model.openSheet(PhotoSheet.Add(null))
        model.forCamera(null)
        model.onCamera(isTaken = true)
        waitUntil { app.photos.all.value.size == 2 }
    }

    @Test
    fun `only a photo of just now stands where the user is`() {
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.http.otherwise = { HttpAnswer(200, """{"query":{"pages":[]}}""") }
        app.photoFiles.now = { now }
        val here = Position(43.3172, -1.9821, 5.0, 0)
        val model = started()
        fun ask(): Guess {
            app.storyModel.answer("""{"number": 0, "name": "Golden Fork"}""")
            model.askAi(app.photos.all.value.first(), emptyList(), here)
            waitUntil { model.look !is Look.Looking }
            return assertIs<Look.Done>(model.look).guess
        }
        model.forCamera(null)
        model.onCamera(isTaken = true)
        waitUntil { model.page != null }
        assertEquals(43.3172, assertIs<Guess.Found>(ask()).place.article.latitude)
        now += 11 * 60_000
        assertIs<Guess.OnlyName>(ask())
        app.photos.remove(app.photos.all.value.single().id)
        model.expect(null)
        model.onChosen(listOf("content://phone/1".toUri()))
        waitUntil { app.photos.all.value.isNotEmpty() }
        assertIs<Guess.OnlyName>(ask())
    }

    @Test
    fun `a camera that writes nothing, and a photo that can't be opened, are no photos`() {
        val context: Context = app
        val files = AndroidPhotoFiles(context) { now }
        assertNull(files.keep())
        File(context.cacheDir, "camera/photo.jpg").run {
            parentFile!!.mkdirs()
            createNewFile()
        }
        assertNull(files.keep())
        assertNull(files.load("content://nobody/1", 100))
        assertNull(files.load("", 100))
    }
}
