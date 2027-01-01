package app.wikaiwalk.photo

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.media.ExifInterface
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.photo.Guess
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.photo.Sound
import app.wikaiwalk.core.photo.SoundFiles
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.HttpAnswer
import java.io.File
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class)
class PhotoViewModelTest {
    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private val place = YourPlace(Article(9, "en", "Old mill", 43.3172, -1.9821, "https://x/9", 1))
    private var now = 1_000_000_000L

    /** What Android keeps when it ends the app. */
    private val memory = SavedStateHandle()
    private fun started() = PhotoViewModel(app.photos, app.photoFiles, app.photoFinder, app.lookAround, WallClock { now }, Dispatchers.Unconfined, memory, PostcardTexts(app.wikipedia, app.settings, app.translations) { null }, app.sounds, app.soundFiles, app.soundWorkshop, app.ownNames, app.newNames, app.nameHelper)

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
        assertEquals(PhotoPart.Question, started().page?.part)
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
    fun `another photo instead of one with a sound leaves no recording behind`() {
        val model = started()
        model.forCamera(null)
        model.onCamera(isTaken = true)
        waitUntil { app.photos.all.value.isNotEmpty() }
        val first = app.photos.all.value.single()
        val recorded = app.soundFiles.new(SoundFiles.RECORDED)!!.apply { writeText("waves") }
        app.photos.giveSound(first.address, Sound(recorded.name, 3, now))
        model.takeAnother(app.photos.all.value.single())
        model.forCamera(null)
        now += 60_000
        model.onCamera(isTaken = true)
        waitUntil { app.photos.all.value.singleOrNull()?.let { it.id != first.id } == true }
        waitUntil { !recorded.exists() }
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
    fun `the answer is compared with where the photo was taken, not with where the user is now`() {
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.photoFiles.now = { now }
        val mill = Place(place.article, 0.0)
        val model = started()
        model.forCamera(null)
        model.onCamera(isTaken = true, Position(43.3172, -1.9821, 5.0, 0))
        waitUntil { model.page != null }
        fun ask(): Guess.Found {
            app.storyModel.answer("""{"name": "Old mill", "how": "known"}""")
            // The user has walked on for about 800 m.
            model.askAi(app.photos.all.value.first(), listOf(mill), Position(43.3244, -1.9821, 5.0, 0))
            waitUntil { model.look !is Look.Looking }
            return assertIs<Guess.Found>(assertIs<Look.Done>(model.look).guess)
        }
        assertEquals(false, ask().isFar)
        now += 11 * 60_000
        assertEquals(false, ask().isFar)
    }

    @Test
    fun `the app notes where a photo was taken with it, if the phone knows it well`() {
        for ((accuracy, spot) in listOf(5.0 to Spot(43.3172, -1.9821), 900.0 to null)) {
            val model = started()
            model.forCamera(place)
            model.onCamera(isTaken = true, Position(43.3172, -1.9821, accuracy, 0))
            waitUntil { model.news != null }
            // It isn't the position of the file, which would be asked for at Wikipedia.
            app.photos.all.value.maxBy { it.id }.let { assertEquals(spot to null, it.takenAt to it.spot) }
        }
    }

    @Test
    fun `a swipe stays in the group that was opened`() {
        app.photos.add(listOf(NewPhoto("content://a", 3, true)), place)
        app.photos.add(listOf(NewPhoto("content://b", 2, true), NewPhoto("content://c", 1, true)), null)
        val (mill, near, far) = app.photos.all.value
        val model = started()
        model.sort(isCloseTogether = true)
        model.open(near, listOf(mill, near))
        assertEquals(listOf(mill, near), model.besides(near))
        // Also after Android has ended the app.
        assertEquals(listOf(mill, near), started().besides(near))
        model.remove(listOf(near), isDeletedFromPhone = false)
        waitUntil { app.photos.all.value.size == 2 }
        assertEquals(mill.id, model.page?.id)
        model.close()
        assertEquals(listOf(far), model.besides(far))
        model.sort(isCloseTogether = false)
        model.open(mill, listOf(mill))
        assertEquals(listOf(mill), model.besides(mill))
    }

    @Test
    fun `the position is read from the file, also when only the original has it`() {
        val files = AndroidPhotoFiles(app) { now }
        val photo = checkNotNull(javaClass.getResourceAsStream("/photo-with-position.jpg")).readBytes()
        val resolver = shadowOf(app.contentResolver)
        val chosen = "content://phone/1".toUri()
        resolver.registerInputStreamSupplier(chosen) { photo.inputStream() }
        val spot = assertNotNull(files.hold(listOf(chosen)).single().spot)
        assertEquals(43.3172, spot.latitude, 0.0001)
        assertEquals(-1.9821, spot.longitude, 0.0001)
        val hidden = "content://phone/2".toUri()
        resolver.registerInputStreamSupplier(hidden) { byteArrayOf(1, 2, 3).inputStream() }
        assertNull(files.hold(listOf(hidden)).single().spot)
        resolver.registerInputStreamSupplier(MediaStore.setRequireOriginal(hidden)) { photo.inputStream() }
        assertNotNull(files.hold(listOf(hidden)).single().spot)
    }

    /** Answers only for the columns it knows, and refuses all others, as some lists of photos do. */
    private class ListOfPhotos(private val known: Map<String, Long>) : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
            val column = projection!!.single()
            return MatrixCursor(arrayOf(column)).apply { addRow(arrayOf(requireNotNull(known[column]) { "No column $column" })) }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }

    @Test
    fun `a photo has the date written in it, or that of the gallery, or that of its file`() {
        val files = AndroidPhotoFiles(app) { 1_800_000_000_000 }
        val written = File(app.cacheDir, "written.jpg")
        createBitmap(8, 8).let { picture -> written.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        ExifInterface(written).apply {
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2024:05:06 10:20:30")
            setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, "+09:00")
            saveAttributes()
        }
        fun dateOf(name: String, photo: ByteArray, vararg known: Pair<String, Long>): NewPhoto {
            ShadowContentResolver.registerProviderInternal(name, ListOfPhotos(known.toMap()))
            val address = "content://$name/1".toUri()
            shadowOf(app.contentResolver).registerInputStreamSupplier(address) { photo.inputStream() }
            return files.hold(listOf(address)).single()
        }
        val empty = byteArrayOf(1, 2, 3)
        val gallery = MediaStore.MediaColumns.DATE_TAKEN to 1_600_000_000_000
        val document = DocumentsContract.Document.COLUMN_LAST_MODIFIED to 1_500_000_000_000
        val seconds = MediaStore.MediaColumns.DATE_MODIFIED to 1_400_000_000L
        assertEquals(Instant.parse("2024-05-06T01:20:30Z").toEpochMilli(), dateOf("a", written.readBytes(), gallery, document).takenAtMillis)
        assertEquals(1_600_000_000_000, dateOf("b", empty, gallery, document).takenAtMillis)
        assertEquals(1_500_000_000_000, dateOf("c", empty, document).takenAtMillis)
        assertEquals(1_400_000_000_000, dateOf("d", empty, seconds).takenAtMillis)
        val unknown = dateOf("e", empty)
        assertEquals(1_800_000_000_000 to true, unknown.takenAtMillis to unknown.isUndated)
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
