package app.wikaiwalk.core.ai

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.storage.MemoryTextStore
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
    private val meter = CostMeter(store, WallClock { time.toEpochMilli() })
    private val network = FakeNetworkSource()
    private var settings = Settings()
    private val guarded = GuardedStoryModel(model, meter, network) { settings }
    private val key = ApiKey.of("not-a-real-key-global")!!
    private val prompt = Prompt("r".repeat(1000), "m".repeat(1900), "t".repeat(100))

    /** 1000 tokens in and 1000 out. */
    private val guess = 24_000L

    private suspend fun write() = guarded.write(prompt, key).toList()
    private suspend fun problem() = assertFailsWith<AiException> { write() }.problem

    @Test
    fun `counts what the service reports`() = runTest {
        model.answer("Hi.")
        assertEquals(2, write().size)
        assertEquals(1000 * 4L + 500 * 20L, meter.used.value)
        val restarted = CostMeter(store, WallClock { time.toEpochMilli() })
        restarted.refresh()
        assertEquals(14_000L, restarted.used.value)
    }

    @Test
    fun `at the limit nothing is sent until the next month, or until the user changes it`() = runTest {
        settings = Settings(aiLimitDollars = 5)
        meter.take(5 * CostMeter.DOLLAR - guess + 1, Long.MAX_VALUE)
        assertEquals(AiProblem.LimitReached, problem())
        assertTrue(model.prompts.isEmpty())
        repeat(3) { model.answer("Hi.") }
        settings = Settings(aiLimitDollars = 10)
        write()
        settings = Settings(aiLimitDollars = null)
        write()
        settings = Settings(aiLimitDollars = 5)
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
        settings = Settings(usesMobileData = false)
        assertEquals(AiProblem.OnlyWifi, problem())
        assertEquals(1, model.prompts.size)
        network.isMobile = false
        model.answer("Hi.")
        write()
    }
}
