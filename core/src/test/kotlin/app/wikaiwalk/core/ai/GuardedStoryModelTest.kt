package app.wikaiwalk.core.ai

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.usage.AiMeters
import app.wikaiwalk.core.usage.AlertKind
import app.wikaiwalk.core.usage.FakeAllowance
import app.wikaiwalk.core.wiki.FakeHttpClient
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GuardedStoryModelTest {
    private val model = FakeStoryModel()
    private val store = MemoryTextStore()
    private var time = Instant.parse("2026-12-25T12:00:00Z")
    private val meters = AiMeters(store, WallClock { time.toEpochMilli() }, AiService.Claude)
    private val meter = meters.costs
    private val network = FakeNetworkSource()
    private val allowance = FakeAllowance()
    private var usesMobileData = true
    private val guarded = GuardedStoryModel(model, meters, network, allowance) { usesMobileData }
    private val key = ApiKey.of("not-a-real-key-global")!!
    private val prompt = Prompt("r".repeat(1000), "m".repeat(1900), "t".repeat(100), PromptKind.Story)

    /** 1000 tokens in and 1000 out. */
    private val guess = 24_000L

    private suspend fun write() = guarded.write(prompt, key).toList()
    private suspend fun problem() = assertFailsWith<AiException> { write() }.problem

    @Test
    fun `counts what the service reports`() = runTest {
        model.answer("Hi.")
        assertEquals(2, write().size)
        assertEquals(1000 * 4L + 500 * 20L, meter.used.value)
        val restarted = CostMeter(store, WallClock { time.toEpochMilli() }, AiService.Claude)
        restarted.refresh()
        assertEquals(14_000L, restarted.used.value)
    }

    @Test
    fun `at the limit nothing is sent until the next month, or until the user changes it`() = runTest {
        allowance.limit = 5 * CostMeter.DOLLAR
        meter.take(5 * CostMeter.DOLLAR - guess + 1, Long.MAX_VALUE)
        assertEquals(AiProblem.LimitReached, problem())
        assertTrue(model.prompts.isEmpty())
        repeat(3) { model.answer("Hi.") }
        allowance.limit = 10 * CostMeter.DOLLAR
        write()
        allowance.limit = Long.MAX_VALUE
        write()
        allowance.limit = 5 * CostMeter.DOLLAR
        assertEquals(AiProblem.LimitReached, problem())
        time = Instant.parse("2027-01-01T00:00:00Z")
        write()
        assertEquals(14_000L, meter.used.value)
    }

    @Test
    fun `a refused request costs nothing, a broken one counts as a guess`() = runTest {
        for (problem in listOf(AiProblem.Refused, AiProblem.NoConnection, AiProblem.ServiceDown)) {
            model.fail(problem)
            assertEquals(problem, problem())
        }
        assertEquals(0L, meter.used.value)
        model.fail(AiProblem.NoConnection, "Half a")
        problem()
        assertEquals(guess, meter.used.value)
        // The user stops the story.
        model.answer {
            emit(AiPiece.Text("Hi"))
            awaitCancellation()
        }
        guarded.write(prompt, key).first()
        assertEquals(2 * guess, meter.used.value)
    }

    @Test
    fun `with Wi-Fi only, nothing is sent on mobile data`() = runTest {
        network.isMobile = true
        model.answer("Hi.")
        write()
        usesMobileData = false
        assertEquals(AiProblem.OnlyWifi, problem())
        assertEquals(1, model.prompts.size)
        network.isMobile = false
        model.answer("Hi.")
        write()
    }

    @Test
    fun `tells that it costs money, and that the next story is over the budget`() = runTest {
        model.fail(AiProblem.Refused)
        problem()
        assertEquals(emptyList(), allowance.alerts)
        model.answer("Hi.")
        write()
        assertEquals(listOf(AlertKind.Costs), allowance.alerts)
        allowance.limit = 14_000 + guess + 1
        model.answer("Hi.")
        write()
        assertEquals(AlertKind.BudgetReached, allowance.alerts.last())
        assertEquals(2L to 0L, meters.stories.used.value to meters.questions.used.value)
    }

    @Test
    fun `a test, facts and a photo are neither a story nor a question, but they cost`() = runTest {
        for (kind in listOf(PromptKind.Test, PromptKind.Facts, PromptKind.Photo)) {
            model.answer("Hi.")
            guarded.write(prompt.copy(kind = kind), key).toList()
        }
        assertEquals(0L to 0L, meters.stories.used.value to meters.questions.used.value)
        assertTrue(meter.used.value > 0)
    }

    @Test
    fun `a photo counts before it is sent`() = runTest {
        model.fail(AiProblem.TooSlow)
        assertFailsWith<AiException> { guarded.write(prompt.copy(picture = Picture(byteArrayOf(1))), key).toList() }
        // 2,500 tokens for 4 dollars a million.
        assertEquals(guess + 10_000, meter.used.value)
    }

    @Test
    fun `a service that is switched off gets no request`() = runTest {
        allowance.isOn = false
        assertEquals(AiProblem.SwitchedOff, problem())
        assertTrue(model.prompts.isEmpty())
    }

    @Test
    fun `it says beforehand why a question would be refused`() = runTest {
        assertEquals(null, guarded.refusal())
        meter.take(500, Long.MAX_VALUE)
        allowance.limit = 500
        assertEquals(AiProblem.LimitReached, guarded.refusal())
        allowance.isOn = false
        assertEquals(AiProblem.SwitchedOff, guarded.refusal())
        assertTrue(model.prompts.isEmpty())
    }
}
