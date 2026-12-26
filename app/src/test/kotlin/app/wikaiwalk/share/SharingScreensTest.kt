package app.wikaiwalk.share

import android.app.Activity
import android.app.Application
import android.app.job.JobScheduler
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.wikaiwalk.MainActivity
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.share.FileResult
import app.wikaiwalk.core.share.Shared
import app.wikaiwalk.core.share.SharedFile
import app.wikaiwalk.core.share.SharedKey
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.ByteArrayInputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
    fun `a profile is shared without keys, or with all of them and a password`() {
        saveKey()
        icon("Profiles")
        hold("Surfer dude")
        tap("Share")
        tap("Share without keys")
        val (name, open) = shared()
        assertEquals("Surfer dude.json.wikaiw", name)
        assertFalse(key in open)
        assertIs<FileResult.Read>(SharedFile.read(open))

        tap("Share all")
        password("Password (you can leave it empty)").performTextInput("walk")
        screen.onNodeWithText("At least 6 characters. 2 more.").assertExists()
        screen.onNodeWithText("Share with keys").assertIsNotEnabled()
        password("Password (you can leave it empty)").performTextReplacement("walk2026")
        tap("Share with keys")
        val (nameOfAll, locked) = shared()
        assertEquals("WikAiWalk profiles.json.wikaiw", nameOfAll)
        assertFalse(key in locked)
        val content = assertIs<Shared.Profiles>(assertIs<FileResult.Read>(SharedFile.read(locked, "walk2026")).content)
        assertEquals(profiles, content.profiles)
        assertEquals(key, content.keys.single().secret)
    }

    @Test
    fun `a file from another app asks for its password, and then what to do with the keys`() {
        saveKey()
        val content = Shared.Profiles(
            listOf(Profile(id = 1, name = "Surfer dude", words = "New words"), Profile(id = 2, name = "Night owl"), Profile(id = 3, name = "Food lover")),
            listOf(SharedKey(AiService.Claude.name, null, "not-a-real-key-new")),
        )
        val before = profiles
        openFromAnotherApp(SharedFile.write(content, "walk2026"))
        awaitText("This file has a password")
        password("Password").performTextInput("walk2025")
        tap("Open")
        awaitText("This password doesn’t fit. Check it and try again.")
        password("Password").performTextReplacement("walk2026")
        tap("Open")
        awaitText("Add 3 of 3 profiles?")
        assertEquals(before, profiles, "nothing changes before the last tap")
        screen.onNodeWithText("You have this name. Added as “Surfer dude (copy)”").assertExists()
        tap("Night owl")
        tap("Replace them")
        tap("Add 2 profiles")
        await("two more") { profiles.size == before.size + 2 }
        assertEquals(listOf("Surfer dude (copy)", "Food lover"), profiles.takeLast(2).map { it.name })
        assertEquals("not-a-real-key-new", app.keys.key(AiService.Claude.name, null)?.secret)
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
    fun `the first daily backup asks for a password and a folder, and can be imported again`() {
        saveKey()
        screen.onNodeWithContentDescription("Global settings").performClick()
        tap("Backup")
        screen.onNodeWithText("No backup yet").assertExists()
        screen.onNode(hasText("Daily backup") and isToggleable()).performClick()
        password("Password for backups").performTextInput("walk2026")
        tap("Save and back up")
        var question: Intent? = null
        await("the folder question") { question = shadowOf(screen.activity).nextStartedActivityForResult?.intent ?: question; question?.action == Intent.ACTION_OPEN_DOCUMENT_TREE }
        screen.runOnUiThread {
            shadowOf(screen.activity).receiveResult(question, Activity.RESULT_OK, Intent().setData(DocumentsContract.buildTreeDocumentUri("files", "documents")))
        }
        await("a backup") { app.backupFolder.files.size == 1 && app.backups.plan.value.lastMillis != null }
        screen.onNodeWithText("Documents").assertExists()
        assertNotNull(app.getSystemService(JobScheduler::class.java).getPendingJob(BackupJob.ID))
        val (name, text) = app.backupFolder.files.entries.single()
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
        app.backupFolder.isThere = false
        app.backups.backUp(isDaily = true)
        awaitText("The last backup didn’t work")
        screen.onNodeWithContentDescription("Global settings").performClick()
        tap("Backup")
        screen.onNode(hasText("Daily backup") and isToggleable()).performClick()
        assertNull(app.getSystemService(JobScheduler::class.java).getPendingJob(BackupJob.ID))
    }
}
