package app.wikaiwalk.share

import android.app.Activity
import android.app.Application
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.wikaiwalk.MainActivity
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.share.FakePhotoFolder
import app.wikaiwalk.core.share.FileResult
import app.wikaiwalk.core.share.Shared
import app.wikaiwalk.core.share.SharedFile
import app.wikaiwalk.core.wiki.Article
import java.io.ByteArrayInputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** The real app with files as other apps give them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class)
class SharingScreensTest {
    @get:Rule
    val screen = createAndroidComposeRule<MainActivity>()

    private val app: TestApplication = ApplicationProvider.getApplicationContext()
    private val key = "not-a-real-key-at-all"
    private val profiles get() = app.settings.user.value.profiles

    /** It remembers the folder of the first test that shares a file, but every test has its own. */
    @Before
    fun forgetFolders() = ReflectionHelpers.getStaticField<MutableMap<*, *>>(FileProvider::class.java, "sCache").clear()

    private fun icon(name: String) = screen.onNodeWithContentDescription(name).performClick()
    private fun tap(text: String) = screen.onNodeWithText(text).performScrollTo().performClick()
    private fun password(label: String) = screen.onNodeWithContentDescription(label)

    /** The password takes its time in the background. */
    private fun await(what: String, isTrue: () -> Boolean) = screen.waitUntil(what, 20_000) {
        screen.waitForIdle() // Otherwise the main thread doesn't go on with what the background has done.
        isTrue()
    }

    private fun awaitText(text: String): SemanticsNodeInteraction {
        await(text) { screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
        return screen.onNodeWithText(text)
    }

    private fun hold(profile: String) = screen.onNodeWithText(profile).performScrollTo().performSemanticsAction(SemanticsActions.OnLongClick)

    /** What goes to the other app. */
    private fun shared(): Pair<String, String> {
        var chooser: Intent? = null
        await("the list of apps") { chooser = shadowOf(app as Application).nextStartedActivity ?: chooser; chooser?.action == Intent.ACTION_CHOOSER }
        val send = IntentCompat.getParcelableExtra(chooser!!, Intent.EXTRA_INTENT, Intent::class.java)!!
        val file = IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals("content", file.scheme)
        return file.lastPathSegment!! to app.contentResolver.openInputStream(file)!!.use { it.readBytes().decodeToString() }
    }

    private fun openFromAnotherApp(text: String) {
        val file = Uri.parse("content://another.app/123")
        shadowOf(app.contentResolver).registerInputStreamSupplier(file) { ByteArrayInputStream(text.encodeToByteArray()) }
        val intent = Intent(Intent.ACTION_VIEW, file)
        screen.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(screen.activity, intent) }
    }

    private fun saveKey(text: String = key) = assertTrue(app.keys.save(AiService.Claude.name, null, ApiKey.of(text)!!))

    @Test
    fun `a held profile is cloned, and the clone can be deleted from its menu`() {
        icon("Profiles")
        hold("Surfer dude")
        tap("Clone")
        awaitText("Surfer dude (copy)")
        assertEquals("Surfer dude", app.settings.user.value.chosen.name)
        hold("Surfer dude (copy)")
        tap("Delete")
        tap("Delete")
        await("no clone") { profiles.none { "copy" in it.name } }
    }

    @Test
    fun `profiles are shared without keys and without a password`() {
        saveKey()
        icon("Profiles")
        hold("Surfer dude")
        tap("Share")
        screen.onNodeWithText("Only the settings of this profile").assertExists()
        tap("Share")
        val (name, open) = shared()
        assertEquals("Surfer dude.json.wikaiw", name)
        assertFalse(key in open)

        tap("Share all")
        screen.onNodeWithText("Only the settings of the ${profiles.size} profiles").assertExists()
        tap("Share")
        val (nameOfAll, all) = shared()
        assertEquals("WikAiWalk profiles.json.wikaiw", nameOfAll)
        assertFalse(key in all)
        assertEquals(profiles, assertIs<Shared.Profiles>(assertIs<FileResult.Read>(SharedFile.read(all)).content).profiles)
    }

    @Test
    fun `of a file from another app only the picked profiles are added, and no key changes`() {
        saveKey()
        val before = profiles
        openFromAnotherApp(SharedFile.write(listOf(Profile(id = 1, name = "Surfer dude", words = "New words"), Profile(id = 2, name = "Night owl"), Profile(id = 3, name = "Food lover"))))
        awaitText("Add 3 of 3 profiles?")
        assertEquals(before, profiles, "nothing changes before the last tap")
        screen.onNodeWithText("You have this name. Added as “Surfer dude (copy)”").assertExists()
        screen.onNodeWithText("There are no keys in this file. Yours stay as they are.").assertExists()
        tap("Night owl")
        tap("Add 2 profiles")
        await("two more") { profiles.size == before.size + 2 }
        assertEquals(listOf("Surfer dude (copy)", "Food lover"), profiles.takeLast(2).map { it.name })
        assertEquals(key, app.keys.key(AiService.Claude.name, null)?.secret)
    }

    @Test
    fun `a single profile guides at once, and a file that is none says so`() {
        openFromAnotherApp(SharedFile.write(listOf(Profile(id = 1, name = "Night owl", words = "Ghost stories"))))
        awaitText("Add “Night owl”?")
        tap("Add profile")
        awaitText("Night owl guides you now")
        for ((text, message) in listOf(
            "%PDF-1.7" to "It is not a file from WikAiWalk, or it is damaged. Nothing has changed.",
            SharedFile.write(profiles).replace("\"version\":1", "\"version\":9") to "A newer version of WikAiWalk has made it. Update the app and try again. Nothing has changed.",
        )) {
            val before = profiles
            openFromAnotherApp(text)
            awaitText(message)
            tap("OK")
            assertEquals(before, profiles)
        }
    }

    @Test
    fun `the first daily backup asks only for a password, and can be imported again`() {
        saveKey()
        screen.onNodeWithContentDescription("Global settings").performClick()
        tap("Backup")
        screen.onNodeWithText("No backup yet").assertExists()
        screen.onNode(hasText("Daily backup") and isToggleable()).performClick()
        password("Password for backups").performTextInput("walk2026")
        tap("Save and back up")
        await("a backup") { app.ownFolder.files.size == 1 && app.backups.plan.value.lastMillis != null }
        screen.onNodeWithText("Documents/WikAiWalk").assertExists()
        assertNotNull(app.getSystemService(JobScheduler::class.java).getPendingJob(BackupJob.ID))
        val (name, text) = app.ownFolder.files.entries.single()
        assertTrue(name.startsWith("WikAiWalk daily "))
        assertFalse(key in text)

        app.settings.change { save(Profile(name = "Gone after it")) }
        openFromAnotherApp(text)
        awaitText("This file has a password")
        password("Password").performTextInput("walk2026")
        tap("Open")
        awaitText("What shall happen?")
        tap("Replace everything")
        screen.onAllNodes(hasText("Replace everything"))[1].performScrollTo().performClick()
        awaitText("The backup is imported")
        assertTrue(profiles.none { it.name == "Gone after it" })
        assertEquals(key, app.keys.key(AiService.Claude.name, null)?.secret)

        // The folder is gone the next night. The start screen says so until it is repaired.
        app.ownFolder.isThere = false
        app.backups.backUp(isDaily = true)
        awaitText("The last backup didn’t work")
        screen.onNodeWithContentDescription("Global settings").performClick()
        tap("Backup")
        screen.onNode(hasText("Daily backup") and isToggleable()).performScrollTo().performClick()
        assertNull(app.getSystemService(JobScheduler::class.java).getPendingJob(BackupJob.ID))
    }

    private val mill = YourPlace(Article(9, "en", "Old mill", 43.3, -1.9, "https://x/9", 1))

    private fun takePhotos(count: Int) = repeat(count) {
        app.photoGallery.add("content://media/$it", size = 3_000_000)
        app.photos.add(listOf(NewPhoto("content://media/$it", it.toLong(), isOwn = true)), mill)
    }

    private fun backupWithPhotos() {
        assertTrue(app.backups.setPassword("walk2026"))
        app.backups.change { copy(folder = "content://files/tree/documents", folderName = "Documents") }
        screen.onNodeWithContentDescription("Global settings").performClick()
        tap("Backup")
        screen.onNode(hasText("Include photos") and isToggleable()).performScrollTo().performClick()
        assertTrue(app.backups.plan.value.includesPhotos)
    }

    @Test
    fun `photos go into the backup in the chosen size, and a full folder can be tried again`() {
        takePhotos(3)
        backupWithPhotos()
        awaitText("3 photos, each with its place")
        awaitText("About 9 MB")
        tap("Original")
        app.backupFolder.photos = FakePhotoFolder().apply { room = 1 }
        tap("Back up now")
        awaitText("The backup is there, but not all photos. Maybe there is no space left in the folder.")
        app.backupFolder.photos!!.room = 9
        tap("Try again")
        await("all photos") { app.backupFolder.photos!!.files.size == 3 && app.backups.plan.value.problem == null }
        assertTrue(app.backupFolder.photos!!.files.values.all { it.size > 3_000_000 })
    }

    @Test
    fun `photos wait for the Wi-Fi when the folder is in a cloud`() {
        takePhotos(1)
        app.backupFolder.isInCloud = true
        app.network.isMobile = true
        backupWithPhotos()
        tap("Back up now")
        awaitText("The photos wait for Wi-Fi, because your folder is on the internet.")
        assertEquals(1, app.backupFolder.files.size)
        assertNull(app.backupFolder.photos)
        assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, app.getSystemService(JobScheduler::class.java).getPendingJob(PhotoJob.ID)?.networkType)
        app.network.isMobile = false
        runBlocking { app.photoWork.run() }
        assertEquals(1, app.backupFolder.photos!!.files.size)
    }

    @Test
    fun `the photos of a backup come back from the folder, and go on without those that are missing`() {
        takePhotos(2)
        app.backups.setPassword("walk2026")
        app.backups.change { copy(folder = "x", includesPhotos = true) }
        app.backups.backUp(isDaily = false)
        app.backups.savePhotos { true }
        val saved = app.backupFolder.photos!!.files
        saved.remove(saved.keys.first())
        app.photos.all.value.forEach { app.photos.remove(it.id) }

        openFromAnotherApp(app.backupFolder.files.values.single())
        awaitText("This file has a password")
        password("Password").performTextInput("walk2026")
        tap("Open")
        awaitText("For the photos, the app then asks you for the folder with your backups.")
        screen.onNode(hasText("Photos: 2.", substring = true)).assertExists()
        tap("Add what’s missing")
        // The folder of the backups here has them already, so nobody is asked.
        await("the photo") { app.photos.all.value.size == 1 && app.photoReturn.state.value.problem != null }
        assertEquals("Old mill", app.photos.all.value.single().place?.article?.title)
        screen.onNodeWithContentDescription("Global settings").performClick()
        tap("Backup")
        awaitText("1 photo is not in this folder. All others are back.")
        tap("Go on without them")
        assertEquals(0, app.photoReturn.state.value.total)
    }

    /** The answer of Android's list of folders. Null is the way back without one. */
    private fun answerFolder(folder: Uri?) = screen.runOnUiThread {
        val asked = shadowOf(screen.activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, asked.intent.action)
        shadowOf(screen.activity).receiveResult(asked.intent, if (folder == null) Activity.RESULT_CANCELED else Activity.RESULT_OK, folder?.let { Intent().setData(it) })
    }

    @Test
    fun `without the folder of the photos the app goes on, says so and asks again`() {
        takePhotos(2)
        app.backups.setPassword("walk2026")
        app.backups.change { copy(folder = "x", includesPhotos = true) }
        app.backups.backUp(isDaily = false)
        app.backups.savePhotos { true }
        app.photos.all.value.forEach { app.photos.remove(it.id) }
        app.backups.change { copy(folder = null) }

        openFromAnotherApp(app.backupFolder.files.values.single())
        awaitText("This file has a password")
        password("Password").performTextInput("walk2026")
        tap("Open")
        awaitText("Add what’s missing")
        tap("Add what’s missing")
        val question = "Everything else is imported. 2 photos are still missing. Choose the folder where your backup is. The photos are beside it."
        fun choose(folder: Uri?) {
            awaitText(question)
            // Nothing opens by itself, and the page of the app is still there.
            assertNull(shadowOf(screen.activity).peekNextStartedActivityForResult())
            tap("Choose a folder")
            await("the list of folders") { shadowOf(screen.activity).peekNextStartedActivityForResult() != null }
            answerFolder(folder)
        }
        // Gone back without a folder, and then the wrong one.
        choose(null)
        val photos = app.backupFolder.photos
        app.backupFolder.photos = null
        choose(Uri.parse("content://files/tree/other"))
        await("the wrong folder") { app.photoReturn.state.value.run { folder != null && problem != null } }
        awaitText(question)
        tap("Later")
        await("the start page") { screen.onAllNodes(hasText(question)).fetchSemanticsNodes().isEmpty() }
        assertEquals(0, app.photos.all.value.size)

        // Later, from the page for backups.
        app.backupFolder.photos = photos
        screen.onNodeWithContentDescription("Global settings").performClick()
        tap("Backup")
        awaitText("2 photos are still missing. Choose the folder where your backups are.")
        tap("Choose a folder")
        await("the list of folders") { shadowOf(screen.activity).peekNextStartedActivityForResult() != null }
        answerFolder(Uri.parse("content://files/tree/right"))
        await("the photos") { app.photos.all.value.size == 2 && app.photoReturn.state.value.photos.isEmpty() }
    }

    @Test
    fun `another folder can be chosen, and the page says which one it is`() {
        app.backups.setPassword("walk2026")
        screen.onNodeWithContentDescription("Global settings").performClick()
        tap("Backup")
        tap("Documents/WikAiWalk")
        await("the list of folders") { shadowOf(screen.activity).peekNextStartedActivityForResult() != null }
        answerFolder(Uri.parse("content://files/tree/other"))
        awaitText("The folder that you chose")
        tap("Back up now")
        await("a backup") { app.backupFolder.files.size == 1 }
        assertTrue(app.ownFolder.files.isEmpty())
    }

    @Test
    fun `the photos also come when Android has ended the app while the user was choosing the folder`() {
        takePhotos(1)
        app.backups.setPassword("walk2026")
        app.backups.change { copy(folder = "x", includesPhotos = true) }
        app.backups.backUp(isDaily = false)
        app.backups.savePhotos { true }
        val content = assertIs<Shared.Everything>(assertIs<FileResult.Read>(SharedFile.read(app.backupFolder.files.values.single(), "walk2026")).content)
        app.photos.all.value.forEach { app.photos.remove(it.id) }
        app.backups.change { copy(folder = null) }
        app.photoReturn.expect(content.photos, replacesAll = false)
        // The answer comes to an app that doesn't remember the question.
        screen.runOnUiThread { screen.activity.sharing.onFolder(Uri.parse("content://files/tree/right")) }
        await("the photo") { app.photos.all.value.size == 1 }
    }
}
