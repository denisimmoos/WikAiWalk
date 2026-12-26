package app.wikaiwalk

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Activity
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.settings.UserSettings
import app.wikaiwalk.core.usage.Budget
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.VoiceResult
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.lang.ref.WeakReference
import java.time.Duration
import java.util.Collections
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A long walk, and a user who taps everywhere while everything goes wrong. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = WorldApplication::class)
class EnduranceTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: WorldApplication = ApplicationProvider.getApplicationContext()
    private val locationManager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private lateinit var scenario: ActivityScenario<MainActivity>
    private val crashes: MutableList<Throwable> = Collections.synchronizedList(mutableListOf())
    private val screens = mutableListOf<WeakReference<Activity>>()
    private val usualHandler = Thread.getDefaultUncaughtExceptionHandler()

    @Before
    fun open() {
        // On a phone, each of these would end the app.
        Thread.setDefaultUncaughtExceptionHandler { _, crash -> crashes += crash }
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        for (service in listOf(AiService.Claude, AiService.Tavily, AiService.Geoapify)) {
            app.keys.save(service.name, null, ApiKey.of("not-a-real-key-1234")!!)
        }
        app.settings.change { withEnoughMoney() }
        app.registerActivityLifecycleCallbacks(
            object : EmptyCallbacks() {
                override fun onActivityCreated(activity: Activity, state: Bundle?) {
                    screens += WeakReference(activity)
                }
            },
        )
        switchLocation(on = true)
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun close() {
        app.storyTeller.stop()
        scenario.close()
        Thread.setDefaultUncaughtExceptionHandler(usualHandler)
    }

    private fun UserSettings.withEnoughMoney() = copy(global = global.copy(searchesInternet = true, budgets = mapOf(AiService.Claude to Budget(10_000, "USD", 100_000_000))))

    private fun switchLocation(on: Boolean) {
        shadowOf(locationManager).setLocationEnabled(on)
        shadowOf(locationManager).setProviderEnabled(LocationManager.FUSED_PROVIDER, on)
    }

    private fun walkTo(north: Double, east: Double) = shadowOf(locationManager).simulateLocation(
        Location(LocationManager.FUSED_PROVIDER).apply {
            latitude = north
            longitude = east
            accuracy = 7f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        },
    )

    private fun pass(time: Duration) = shadowOf(app.mainLooper).idleFor(time)

    private fun waitUntil(what: String, isTrue: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!isTrue()) {
            pass(Duration.ofMillis(100))
            Thread.sleep(2)
            if (crashes.isNotEmpty()) throw AssertionError("The app has crashed", crashes.first())
            check(System.nanoTime() < end) { "Never came: $what. The story is ${app.storyTeller.state.value}, ${app.storyTeller.ai.value}. On the screen: ${texts()}" }
        }
    }

    private fun texts() = screen.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes()
        .map { it.config[SemanticsProperties.Text].joinToString() }

    private fun isThere(text: String) = screen.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()

    private open class EmptyCallbacks : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    private class Weight(val heap: Long, val saved: Int, val files: Int, val threads: Int)

    private fun weigh(): Weight {
        repeat(3) {
            System.gc()
            Thread.sleep(50)
        }
        return Weight(
            heap = Runtime.getRuntime().run { totalMemory() - freeMemory() },
            saved = app.store.texts.values.sumOf { it.length },
            files = File(app.cacheDir, "voice").walk().count { it.isFile },
            threads = Thread.activeCount(),
        )
    }

    /** 160 stories of a minute and a half. So the last ones come after every limit for saved things is reached. */
    @Test
    fun `a walk of 4 hours with 160 stories doesn't pile up anything`() {
        // 160 real stories would take minutes.
        app.phoneVoice.millisPerPart = 20
        val weights = mutableListOf<Weight>()
        for (stop in 1..160) {
            val east = 100 + stop
            listenTo(east)
            pass(Duration.ofSeconds(90))
            if (stop % 40 == 0) weights += weigh()
        }
        assertEquals(160, app.world.stories.get())
        val told = weights.joinToString("\n") { "heap ${it.heap / 1_000_000} MB, saved ${it.saved / 1000} KB, ${it.files} files, ${it.threads} threads" }
        println(told)
        val (_, before, _, after) = weights
        assertTrue(after.heap - before.heap < 20_000_000, told)
        assertTrue(after.saved < 5_000_000, told)
        assertTrue(after.files <= 100, told)
        assertTrue(after.threads <= before.threads + 5, told)
        assertEquals(emptyList<Throwable>(), crashes)
    }

    @Test
    @Config(sdk = [31, 37])
    fun `random taps while everything fails never crash the app, and it works again afterwards`() {
        for (seed in SEEDS) {
            tapAround(Random(seed), "seed $seed")
            ShadowDialog.reset() // Robolectric remembers every dialog.
        }
        app.world.trouble = { null }
        app.phoneVoice.result = { VoiceResult.Done }
        // The key of the AI may be gone after the taps. The plain article is read then.
        app.settings.change { UserSettings() }
        // It can have been started from the settings, and it stays open after a restart.
        app.guidedStart.close()
        switchLocation(on = true)
        scenario.close()
        pass(Duration.ofMinutes(20))
        scenario = ActivityScenario.launch(MainActivity::class.java)
        listenTo(200)
        weigh()
        val alive = screens.count { it.get() != null }
        assertTrue(screens.size > 20 && alive <= 4, "$alive of ${screens.size} closed screens are still in memory")
    }

    /** Walks there, taps the sight in the list and hears its story to the end. */
    private fun listenTo(east: Int) {
        val title = "Sight 43000 $east"
        // The place of the last story is still open.
        screen.onAllNodes(hasContentDescription("Back")).apply { if (fetchSemanticsNodes().isNotEmpty()) onFirst().performScrollTo().performClick() }
        waitUntil(title) {
            walkTo(43.0, east / 1000.0)
            isThere(title)
        }
        screen.onNode(hasText(title) and hasClickAction()).performScrollTo().performClick()
        waitUntil("the button") { isThere("Listen") }
        screen.onNodeWithText("Listen").performClick()
        waitUntil("the end of $title") {
            val state = app.storyTeller.state.value
            state is StoryState.Finished && state.article.title == title
        }
    }

    private fun tapAround(random: Random, where: String) {
        val done = ArrayDeque<String>()
        // The app asks from many threads, so they get a random generator of their own.
        app.world.trouble = { if (Random.nextInt(3) == 0) MadeUpWorld.Trouble.entries.random() else null }
        app.phoneVoice.result = { if (Random.nextInt(10) == 0) VoiceResult.entries.random() else VoiceResult.Done }
        try {
            repeat(STEPS) {
                val action = act(random)
                done += action
                if (done.size > 15) done.removeFirst()
                pass(Duration.ofMillis(random.nextLong(0, 3000)))
                if (crashes.isNotEmpty()) throw crashes.first()
            }
        } catch (e: Throwable) {
            throw AssertionError("After $where: ${done.joinToString(" > ")}", e)
        }
    }

    private fun act(random: Random): String = when (random.nextInt(20)) {
        0 -> "location".also { switchLocation(random.nextInt(4) != 0) }
        1 -> "turn the phone".also { scenario.recreate() }
        2 -> "back".also { scenario.onActivity { if (it.onBackPressedDispatcher.hasEnabledCallbacks()) it.onBackPressedDispatcher.onBackPressed() } }
        3 -> "other app".also {
            scenario.moveToState(Lifecycle.State.CREATED)
            pass(Duration.ofSeconds(random.nextLong(100)))
            scenario.moveToState(Lifecycle.State.RESUMED)
        }
        in 4..6 -> "walk".also { walkTo(43.0 + random.nextDouble(0.004), random.nextDouble(0.01)) }
        7 -> type(random)
        8 -> drag(random)
        else -> tap(random)
    }

    private fun tap(random: Random): String {
        val nodes = screen.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { SemanticsProperties.Disabled !in it.config }
        val node = nodes.randomOrNull(random) ?: return "nothing to tap"
        val name = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
        screen.runOnUiThread { node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() }
        return "tap \"${name?.take(40)}\""
    }

    private fun type(random: Random): String {
        val node = screen.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText)).fetchSemanticsNodes().randomOrNull(random)
            ?: return "nothing to type"
        val text = TEXTS.random(random)
        screen.runOnUiThread { node.config[SemanticsActions.SetText].action?.invoke(AnnotatedString(text)) }
        return "type \"$text\""
    }

    private fun drag(random: Random): String {
        val node = screen.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).fetchSemanticsNodes().randomOrNull(random)
            ?: return "nothing to drag"
        val way = Offset(0f, random.nextInt(-2000, 2000).toFloat())
        screen.runOnUiThread { node.config[SemanticsActions.ScrollBy].action?.invoke(way.x, way.y) }
        return "drag"
    }

    private companion object {
        val SEEDS = 1..4
        const val STEPS = 250
        val TEXTS = listOf(
            "", " ", "5", "-1", "99999999999999999999", "https://", "http://a b/", "not-a-real-key-1234",
            "Wer wohnte hier? \uD83D\uDC49\n\u0000", "x".repeat(5000),
        )
    }
}
