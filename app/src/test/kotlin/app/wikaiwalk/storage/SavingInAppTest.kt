package app.wikaiwalk.storage

import android.os.Looper
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.places.YourPlaces
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.storage.SafeStore
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.HttpAnswer
import java.time.Duration
import java.util.Collections
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Writes in the background like the real app, and remembers on which thread each file was written. */
class SavingApplication : TestApplication() {
    val onMainThread: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    val written: MutableList<String> = Collections.synchronizedList(mutableListOf())

    override val safeStore by lazy {
        SafeStore(
            object : TextStore by store {
                override fun write(name: String, text: String): Boolean {
                    if (Looper.getMainLooper().isCurrentThread) onMainThread += name
                    written += name
                    return store.write(name, text)
                }
            },
            soon = ::reallySoon,
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = SavingApplication::class)
class SavingInAppTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: SavingApplication = ApplicationProvider.getApplicationContext()
    private val mill = YourPlace(Article(9, "en", "Old mill", 43.3, -1.9, "https://x/9", 1))

    private fun waitUntil(what: String, isTrue: () -> Boolean) = screen.waitUntil(what, 15_000) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        isTrue()
    }

    private fun isShown(text: String) = screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `settings, stars and photos are never written on the thread that draws, and the last change counts`() {
        app.settings.user
        app.yourPlaces.places
        val photo = app.photos.add(listOf(NewPhoto("content://phone/1", 5, isOwn = false)), null).single()
        for (step in 1..50) app.settings.change { copy(global = global.copy(vibratesAgainAfterMinutes = step)) }
        app.yourPlaces.star(mill, isStarred = true)
        app.photos.move(photo.id, mill)
        waitUntil("everything is saved") {
            SettingsKeeper(app.store) { "en" }.user.value.global.vibratesAgainAfterMinutes == 50 &&
                YourPlaces(app.store) { 0 }.places.value.size == 1 && Photos(app.store).all.value.singleOrNull()?.place != null
        }
        for (file in listOf(SettingsKeeper.FILE, YourPlaces.FILE, Photos.FILE)) assertFalse(file in app.onMainThread, file)
    }

    @Test
    fun `a full phone has a message on the start screen until the changes are saved`() {
        app.http.otherwise = { HttpAnswer(404, "") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            app.store.isFull = true
            app.yourPlaces.star(mill, isStarred = true)
            waitUntil("the message") { isShown("Your last changes are not saved") }
            assertEquals(0, YourPlaces(app.store) { 0 }.places.value.size)
            // The user makes some room elsewhere, and comes back.
            scenario.moveToState(Lifecycle.State.CREATED)
            app.store.isFull = false
            scenario.moveToState(Lifecycle.State.RESUMED)
            waitUntil("no message") { !isShown("Your last changes are not saved") }
            assertEquals(1, YourPlaces(app.store) { 0 }.places.value.size)
        }
    }

    @Test
    fun `a file that can't be read has a message on the start screen`() {
        app.http.otherwise = { HttpAnswer(404, "") }
        app.store.texts[Photos.FILE] = "[]"
        app.store.unreadable = setOf(Photos.FILE)
        app.photos.all
        ActivityScenario.launch(MainActivity::class.java).use {
            waitUntil("the message") { isShown("Some of your data can’t be read now") }
        }
    }
}
