package app.wikaiwalk.usage

import android.app.Notification
import android.app.NotificationManager
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.MainActivity
import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.usage.Budget
import app.wikaiwalk.core.usage.DeepSeekAccount
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.openSettings
import app.wikaiwalk.openTopic
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The real app, from the start screen on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37], application = TestApplication::class)
class UsageScreenTest {
    @get:Rule
    val screen = createAndroidComposeRule<MainActivity>()

    private val app: TestApplication = ApplicationProvider.getApplicationContext()

    private fun tap(text: String) = screen.onNodeWithText(text).performScrollTo().performClick()
    private fun waitFor(text: String) =
        screen.waitUntil(15_000) { screen.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun addKey(service: AiService) = app.keys.save(service.name, null, ApiKey.of("not-a-real-key-1234")!!)
    private fun global() = SettingsKeeper(app.store) { "en" }.user.value.global

    private fun open() {
        screen.openSettings("Stories", "AI key")
        screen.openTopic("Usage and costs")
    }

    private fun setBudget(service: String, typed: String) {
        screen.onNodeWithContentDescription("Change budget: $service").performScrollTo().performClick()
        screen.onNode(hasText(" a month", substring = true) and hasSetTextAction()).performTextReplacement(typed)
    }

    @Test
    fun `costs in the chosen currency, and a budget and a switch for each service`() {
        addKey(AiService.Claude)
        addKey(AiService.GoogleVoice)
        app.usage.ai(AiService.Claude).costs.take(1_250_000, Long.MAX_VALUE)
        app.usage.ai(AiService.Claude).stories.take(1, Long.MAX_VALUE)
        app.usage.characters.take(12_345, Long.MAX_VALUE)
        open()
        waitFor("Costs this month: about USD 1.25 of USD 5.00")
        screen.onNodeWithText("This month: 1 story, 0 questions").assertExists()
        screen.onNodeWithText("Characters this month: 12,345. Free from Google: 1,000,000.").assertExists()
        // The keys are read in the background.
        screen.waitUntil(15_000) {
            screen.onAllNodes(hasText("No key yet. You add it in the global settings.")).fetchSemanticsNodes().size == 6
        }
        screen.onNode(hasText("Prices: USD 0.10 for a million tokens it reads, USD 0.50", substring = true)).assertExists()
        screen.onNodeWithContentDescription("Used by Claude").assertExists()
        screen.onNodeWithText("25 %").assertExists()

        // The first try has no internet.
        app.http.add(null)
        app.settings.change { copy(global = global.copy(currency = "CHF")) }
        waitFor("There is no exchange rate yet")
        screen.onNodeWithText("Costs this month: about USD 1.25 of USD 5.00").assertExists()
        app.http.add(FakeHttpClient.rates())
        tap("Try again")
        waitFor("Costs this month: about CHF 1.00 of CHF 5.00")
        screen.onNode(hasText("Price: CHF 24.00 for a million characters", substring = true)).assertExists()
        screen.onNode(hasText("1 USD = 0.8000 CHF on", substring = true)).assertExists()

        setBudget("Claude", "seven")
        screen.onNodeWithText("Save budget").assertIsNotEnabled()
        screen.onNodeWithText("Cancel").performClick()
        setBudget("Claude", "7,5")
        screen.onNodeWithText("Save budget").performClick()
        waitFor("Costs this month: about CHF 1.00 of CHF 7.50")
        assertEquals(9_375_000L, app.usage.allowance(AiService.Claude).limit)
        assertEquals(6_250_000L, app.usage.allowance(AiService.Gemini).limit)
        setBudget("Google voice", "3")
        screen.onNodeWithText("Save budget").performClick()
        waitFor("Costs this month: about CHF 0.00 of CHF 3.00")

        screen.onNodeWithText("Use Google voice").performScrollTo().assertIsOn().performClick()
        screen.onNodeWithText("Use Google voice").assertIsOff()
        screen.onNodeWithText("Use Claude").assertIsOn()
        assertEquals(setOf(AiService.GoogleVoice), global().switchedOff)
        assertEquals(Budget(750, "CHF", 9_375_000), global().budgets[AiService.Claude])

        tap("Usage and costs") // Closed, it still shows the bars.
        screen.onNodeWithText("All services this month: about CHF 1.00").assertExists()
        screen.onNodeWithText("Claude: CHF 1.00 of CHF 7.50").assertExists()
        screen.onNodeWithContentDescription("Used by Claude").assertExists()
    }

    @Test
    fun `Geoapify has a budget without money`() {
        addKey(AiService.Geoapify)
        open()
        waitFor("Credits today: 0 of")
        screen.onNodeWithContentDescription("Change budget: Geoapify (opening hours and small sights)").performScrollTo().performClick()
        screen.onNode(hasSetTextAction()).performTextReplacement("3001")
        screen.onNodeWithText("Save budget").assertIsNotEnabled()
        screen.onNode(hasSetTextAction()).performTextReplacement("100")
        screen.onNodeWithText("Save budget").performClick()
        waitFor("Credits today: 0 of 100. No costs.")
    }

    @Test
    fun `OpenWeather has a budget in questions`() {
        addKey(AiService.OpenWeather)
        open()
        waitFor("Questions this month: 0 of")
        screen.onNodeWithContentDescription("Change budget: OpenWeather (weather)").performScrollTo().performClick()
        screen.onNode(hasSetTextAction()).performTextReplacement("50")
        screen.onNodeWithText("Save budget").performClick()
        waitFor("Questions this month: 0 of 50. No costs.")
    }

    @Test
    fun `DeepSeek and Tavily tell their real numbers, and a failure has a reason and another try`() {
        addKey(AiService.DeepSeek)
        addKey(AiService.Tavily)
        var credit: HttpAnswer? = null
        app.http.otherwise = { url ->
            when {
                url == DeepSeekAccount.ADDRESS -> credit
                "tavily" in url -> HttpAnswer(200, """{"account":{"plan_usage":150,"plan_limit":1000}}""")
                else -> null
            }
        }
        open()
        waitFor("Tavily says right now: 150 of 1,000 searches used in your account.")
        waitFor("Your real numbers are missing.")
        screen.onNodeWithText("See the real costs at DeepSeek").assertExists()
        screen.onNodeWithText("See the real costs at Claude").assertDoesNotExist() // It has no key.
        credit = HttpAnswer(200, """{"is_available":true,"balance_infos":[{"currency":"USD","total_balance":"4.20"}]}""")
        tap("Ask again")
        waitFor("DeepSeek says right now: USD 4.20 of credit left.")

        tap("Use DeepSeek")
        screen.onNode(hasText("DeepSeek says right now", substring = true)).assertDoesNotExist()
    }

    @Test
    fun `the first costs bring a message, also as a notification while the app is away`() {
        val notifications = app.getSystemService(NotificationManager::class.java)
        fun titles() = notifications.activeNotifications.map { it.notification.extras.getString(Notification.EXTRA_TITLE) }
        app.usage.allowance(AiService.Claude).onCosts()
        waitFor("Claude costs money now")
        screen.onNode(hasText("It stops at your budget of USD 5.00.", substring = true)).assertExists()
        assertEquals(emptyList(), titles())
        screen.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        app.usage.allowance(AiService.GoogleVoice).onBudgetReached()
        assertEquals(listOf("Budget reached: Google voice"), titles())
        screen.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertEquals(emptyList(), titles())
        tap("OK")
        waitFor("Budget reached: Google voice")
        tap("OK")
        screen.onNodeWithText("Budget reached: Google voice").assertDoesNotExist()
        assertTrue(app.usage.alerts.open.value.isEmpty())
    }
}
