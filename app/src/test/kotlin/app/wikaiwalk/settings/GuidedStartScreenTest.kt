package app.wikaiwalk.settings

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.TestApplication
import app.wikaiwalk.ai.guideOf
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.map.HeardPlaces
import app.wikaiwalk.core.photo.FakePhotoGallery
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.places.OwnNames
import app.wikaiwalk.core.places.YourPlaces
import app.wikaiwalk.core.settings.GuidedStart
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.settings.StartStep
import app.wikaiwalk.core.share.PhotoBackup
import app.wikaiwalk.core.share.SharedFile
import app.wikaiwalk.core.share.Sharing
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import java.io.ByteArrayInputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/** A phone on which the app was never opened. */
class NewPhoneApplication : TestApplication() {
    override val store = MemoryTextStore()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = NewPhoneApplication::class)
class GuidedStartScreenTest {
    @get:Rule
    val screen = createAndroidComposeRule<MainActivity>()

    private val app: NewPhoneApplication = ApplicationProvider.getApplicationContext()
    private val key = "not-a-real-key-1234"
    private val global get() = app.settings.user.value.global
    private val step get() = app.guidedStart.state.value.step
    private fun secret(service: AiService) = app.keys.key(service.name, null)?.secret

    /** Only what is above the buttons scrolls. */
    private fun tap(text: String) = screen.onNodeWithText(text).run {
        try {
            performScrollTo()
        } catch (_: AssertionError) {
            this
        }.performClick()
    }

    private fun waitFor(text: String) = screen.waitUntil(text, 20_000) {
        screen.waitForIdle()
        screen.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun paste(text: String) {
        app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", text))
        // The field scrolls too, but only sideways.
        screen.onNodeWithContentDescription("2. Paste it here").performScrollTo()
        screen.onNodeWithText("Paste").performClick()
    }

    private fun open(vararg texts: String) = texts.forEach(::tap)

    @Test
    fun `every key can be skipped, and then it is over`() {
        tap("History Expert")
        assertEquals("History Expert", app.settings.user.value.chosen.name)
        open("Continue", "Continue", "Skip", "Skip", "Skip", "Skip", "Skip")
        screen.onNodeWithText("History Expert guides you.").assertExists()
        screen.onNodeWithText("You hear the plain Wikipedia text").assertExists()
        tap("Open the map")
        screen.onNodeWithContentDescription("Global settings").assertExists()
        assertNull(GuidedStart(app.store).state.value.step)
        assertEquals(AiService.Claude, global.aiService)
        assertFalse(global.searchesInternet)
    }

    /** Not on the simulated Android 12: there, a dialog with any text field keeps the test busy for ever. */
    @Test
    @Config(sdk = [37])
    fun `the currency is set up before the prices, for all profiles`() {
        tap("Continue")
        screen.onNodeWithText("Automatic: USD, US Dollar").assertExists()
        app.http.add(FakeHttpClient.rates())
        tap("Automatic: USD, US Dollar")
        // On an English phone too.
        screen.onNodeWithText("Search").performTextInput("Schweiz")
        waitFor("CHF, Swiss Franc")
        screen.onNodeWithText("CHF, Swiss Franc").performClick()
        assertEquals("CHF", global.currency)
        tap("Continue")
        waitFor("The app stops at CHF 5.00 a month")
    }

    @Test
    fun `every key is tested first, and ends up where it is needed`() {
        ShadowLog.clear()
        open("Continue", "Continue")
        screen.onNodeWithText("Continue").assertIsNotEnabled()
        app.storyModel.fail(AiProblem.Refused)
        paste("not-a-real-key-wrong")
        waitFor("Claude doesn't accept this key")
        screen.onNodeWithText("Continue").assertIsNotEnabled()
        assertNull(secret(AiService.Claude))
        paste("hello")
        waitFor("doesn't look like a key")
        app.storyModel.fail(AiProblem.NoConnection)
        paste(key)
        waitFor("The app can't reach Claude")
        app.storyModel.fail(AiProblem.TooSlow)
        tap("Try again")
        waitFor("Claude took too long to answer.")
        // What the user tapped stays when the phone is turned.
        screen.activityRule.scenario.recreate()
        app.storyModel.answer("Hello")
        tap("Try again")
        waitFor("The key works, and the AI answers.")
        screen.onNodeWithText("Skip").assertDoesNotExist()
        tap("Continue")

        app.http.add(HttpAnswer(200, """{"audioContent":"AAAA"}"""))
        paste(key)
        waitFor("From now on, Google reads the stories.")
        tap("Continue")
        app.http.add(HttpAnswer(200, """{"results":[]}"""))
        paste(key)
        waitFor("The key works. After")
        tap("Continue")
        assertTrue(global.searchesInternet)
        app.http.add(HttpAnswer(401, """{"message":"Invalid apiKey"}"""))
        paste(key)
        waitFor("Geoapify doesn't accept this key")
        tap("Skip")
        // A new key of OpenWeather needs up to two hours, so it is kept.
        app.http.add(HttpAnswer(401, """{"cod":401,"message":"Invalid API key"}"""))
        paste(key)
        waitFor("A new one can take up to two hours")
        assertEquals(key, secret(AiService.OpenWeather))
        screen.onNodeWithText("Skip").assertDoesNotExist()
        tap("Continue")
        screen.onNodeWithText("The key doesn’t work yet").assertExists()
        screen.onNodeWithText("Told by Claude").assertExists()
        screen.onNodeWithText("Google reads").assertExists()
        screen.onNodeWithText("Hours, prices and events").assertExists()
        screen.onNodeWithText("You see the places from Wikipedia").assertExists()
        val places = app.store.texts.values + ShadowLog.getLogs().map { "${it.msg} ${it.throwable?.stackTraceToString()}" }
        assertTrue(places.none { "not-a-real" in it })
    }

    @Test
    fun `a typed key waits for the button, and each AI has its own guide and costs`() {
        open("Continue", "Continue")
        screen.onNodeWithText("The app stops at USD 5.00 a month", substring = true).assertExists()
        tap("DeepSeek")
        screen.onNodeWithText("servers in China", substring = true).assertExists()
        tap("Open the guide, step by step")
        assertEquals(guideOf(AiService.DeepSeek), shadowOf(app).nextStartedActivity.dataString)
        for (letter in key) screen.onNodeWithContentDescription("2. Paste it here").performTextInput(letter.toString())
        screen.onNodeWithText("Continue").assertDoesNotExist()
        app.http.add(HttpAnswer(200, """data: {"choices":[{"delta":{"content":"Hello"},"finish_reason":"stop"}]}""" + "\n\ndata: [DONE]\n\n"))
        tap("Test key")
        waitFor("The key works, and the AI answers.")
        tap("Continue")
        assertEquals(AiService.DeepSeek, global.aiService)
        tap("Skip")
        tap("Use your DeepSeek key")
        assertEquals(AiService.DeepSeek to true, global.searchService to global.searchesInternet)
        assertEquals(StartStep.Places, step)
    }

    @Test
    fun `started again it keeps the keys, and the cross closes it`() {
        app.keys.save(AiService.Claude.name, null, ApiKey.of(key)!!)
        app.guidedStart.close()
        screen.onNodeWithContentDescription("Global settings").performClick()
        open("Guided start", "Continue", "Continue")
        waitFor("Your key is saved. It ends in 1234.")
        assertTrue(app.storyModel.prompts.isEmpty())
        app.storyModel.fail(AiProblem.Refused)
        paste("not-a-real-key-wrong")
        waitFor("Claude doesn't accept this key")
        assertEquals(key, secret(AiService.Claude))
        tap("Gemini")
        screen.onNodeWithText("Claude goes on telling the stories").assertExists()
        tap("Skip")
        assertEquals(AiService.Claude, global.aiService)
        screen.onNodeWithContentDescription("Close").performClick()
        screen.onNodeWithText("Reset all settings").assertExists()
        assertEquals(key, secret(AiService.Claude))
    }

    /** What another installation of the app writes. */
    private class OtherPhone {
        private val store = MemoryTextStore()
        val settings = SettingsKeeper(store) { "en" }
        val keys = KeyKeeper(store, KeyCipher(MemoryKeySource()))
        val sharing = Sharing(settings, keys, YourPlaces(store, WallClock { 1_000 }), HeardPlaces(store), OwnNames(store))
    }

    private val other = OtherPhone().apply {
        settings.change { copy(global = global.copy(aiService = AiService.Gemini, language = "de")) }
        settings.change { save(Profile(name = "Surfer", words = "Talk like a surfer.")) }
        for (service in listOf(AiService.Gemini, AiService.Tavily)) keys.save(service.name, null, ApiKey.of(key)!!)
    }

    private fun import(text: String) {
        tap("Import")
        val file = Uri.parse("content://files/backup")
        shadowOf(app.contentResolver).registerInputStreamSupplier(file) { ByteArrayInputStream(text.encodeToByteArray()) }
        val question = assertNotNull(shadowOf(screen.activity).nextStartedActivityForResult).intent
        screen.runOnUiThread { shadowOf(screen.activity).receiveResult(question, Activity.RESULT_OK, Intent().setData(file)) }
    }

    private fun addProfile() {
        tap("Add profile")
        screen.waitUntil("the sheet is gone", 20_000) {
            screen.waitForIdle()
            listOf("Add profile", "One moment…").all { screen.onAllNodes(hasText(it)).fetchSemanticsNodes().isEmpty() }
        }
    }

    @Test
    fun `a backup of another installation brings everything, and nothing is left to do`() {
        import("%PDF-1.7")
        waitFor("It is not a file from WikAiWalk")
        tap("OK")
        import(other.sharing.writeEverything("walk2026", 1_000))
        waitFor("This file has a password")
        screen.onNodeWithContentDescription("Password").performTextInput("walk2025")
        tap("Open")
        waitFor("This password doesn’t fit.")
        assertEquals(StartStep.Welcome, step)
        screen.onNodeWithContentDescription("Close").performClick()
        import(other.sharing.writeEverything("walk2026", 1_000))
        waitFor("This file has a password")
        screen.onNodeWithContentDescription("Password").performTextInput("walk2026")
        tap("Open")
        waitFor("In this backup")
        screen.onNodeWithText("What shall happen?").assertDoesNotExist()
        tap("Import a backup")
        waitFor("Surfer guides you.")
        assertEquals(other.settings.user.value, app.settings.user.value)
        assertEquals(key, secret(AiService.Tavily))
        waitFor("Told by Gemini")
        screen.onNodeWithText("Switched off in the settings").assertExists() // the search, as on the other phone
        tap("Open the map")
        assertNull(step)
    }

    @Test
    fun `the photos of a backup come back after Android has asked for the folder`() {
        val saved = PhotoBackup(MemoryTextStore(), Photos(MemoryTextStore()).also { it.add(listOf(NewPhoto("a", 1, isOwn = true)), null) }, FakePhotoGallery().also { it.add("a") }, app.soundFiles)
        val list = saved.list("x", isSmaller = true)
        app.backupFolder.files["WikAiWalk daily"] = ""
        saved.onWritten("x", "WikAiWalk daily", list)
        import(other.sharing.writeEverything("walk2026", 1_000, list))
        waitFor("This file has a password")
        screen.onNodeWithContentDescription("Password").performTextInput("walk2026")
        tap("Open")
        waitFor("In this backup")
        tap("Import a backup")
        waitFor("Everything is back")
        fun folder(answer: Intent?) {
            var question: Intent? = null
            screen.waitUntil("the folder question", 20_000) {
                screen.waitForIdle()
                question = shadowOf(screen.activity).nextStartedActivityForResult?.intent ?: question
                question?.action == Intent.ACTION_OPEN_DOCUMENT_TREE
            }
            screen.runOnUiThread { shadowOf(screen.activity).receiveResult(question, if (answer == null) Activity.RESULT_CANCELED else Activity.RESULT_OK, answer) }
        }
        // A window says what the folder is for. It is still there for whoever comes back without one.
        val question = "Everything else is imported. 1 photo is still missing. Choose the folder where your backup is. The photos are beside it."
        waitFor(question)
        screen.onAllNodesWithText("Choose a folder").onLast().performClick()
        folder(null)
        waitFor(question)
        tap("Later")
        waitFor("1 photo is still missing. Choose the folder where your backups are.")
        assertNull(saved.save("x", app.backupFolder) { true })
        tap("Choose a folder")
        folder(Intent().setData(DocumentsContract.buildTreeDocumentUri("files", "documents")))
        waitFor("1 of 1 are back, in the album WikAiWalk")
        assertEquals(1, app.photos.all.value.size)
        // The next backups go there too.
        assertEquals("Documents", app.backups.plan.value.folderName)
        tap("Open the map")
        assertNull(step)
    }

    @Test
    fun `a shared profile is chosen, and the steps to the keys follow`() {
        import(SharedFile.write(listOf(Profile(id = 1, name = "Night owl", words = "Ghost stories"))))
        waitFor("Add “Night owl”?")
        addProfile()
        screen.onNodeWithText("Ghost stories").assertExists()
        assertEquals(StartStep.Welcome, step)
        assertEquals("Night owl", app.settings.user.value.chosen.name)
    }
}
