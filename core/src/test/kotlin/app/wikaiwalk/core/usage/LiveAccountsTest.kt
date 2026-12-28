package app.wikaiwalk.core.usage

import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.search.SearchMeter
import app.wikaiwalk.core.search.TavilyClient
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveAccountsTest {
    private val http = FakeHttpClient()
    private val meter = SearchMeter(MemoryTextStore(), WallClock { 1_798_200_000_000 })
    private var key = ApiKey.of("not-a-real-key-1234")
    private var isOn = true
    private val accounts = LiveAccounts(
        mapOf(AiService.DeepSeek to DeepSeekAccount(http), AiService.Tavily to TavilyClient(http, meter, FakeAllowance(1000))),
        { isOn },
    ) { key }

    private suspend fun ask(service: AiService, answer: HttpAnswer?): AccountState? {
        http.add(answer)
        accounts.refresh(service)
        return accounts.states.value[service]
    }

    @Test
    fun `tells the credit at DeepSeek as DeepSeek writes it`() = runTest {
        val state = ask(
            AiService.DeepSeek,
            HttpAnswer(
                200,
                """{"is_available":true,"balance_infos":[
                {"currency":"USD","total_balance":"4.20","granted_balance":"0.00","topped_up_balance":"4.20"},
                {"currency":"CNY","total_balance":"110.00","granted_balance":"10.00","topped_up_balance":"100.00"}]}""",
            ),
        )
        assertEquals(AccountState.Known(Account.Credit(listOf("USD 4.20", "CNY 110.00"))), state)
        assertEquals("https://api.deepseek.com/user/balance", http.requests.last())
        assertEquals("Bearer not-a-real-key-1234", http.headers.last()["Authorization"])
    }

    @Test
    fun `tells the searches of the whole Tavily account, and counts none for asking`() = runTest {
        val whole = """{"key":{"usage":15,"limit":null},"account":{"current_plan":"Free","plan_usage":150,"plan_limit":1000}}"""
        assertEquals(AccountState.Known(Account.Searches(150, 1000)), ask(AiService.Tavily, HttpAnswer(200, whole)))
        val endless = """{"account":{"plan_usage":150,"plan_limit":null}}"""
        assertEquals(AccountState.Known(Account.Searches(150, null)), ask(AiService.Tavily, HttpAnswer(200, endless)))
        assertEquals(0, meter.used.value)
    }

    @Test
    fun `every failure has its reason, and an old number never stays`() = runTest {
        for (service in listOf(AiService.DeepSeek, AiService.Tavily)) {
            val good = """{"balance_infos":[{"currency":"USD","total_balance":"1.00"}],"account":{"plan_usage":1}}"""
            for ((answer, problem) in listOf(
                null to AiProblem.NoConnection,
                HttpAnswer(401, "") to AiProblem.Refused,
                HttpAnswer(429, "") to AiProblem.TooManyRequests,
                HttpAnswer(503, "Busy") to AiProblem.ServiceDown,
                HttpAnswer(200, "<html>Welcome to our hotel</html>") to AiProblem.Unclear,
                HttpAnswer(200, "{}") to AiProblem.Unclear,
            )) {
                assertIs<AccountState.Known>(ask(service, HttpAnswer(200, good)))
                assertEquals(problem, assertIs<AccountState.Failed>(ask(service, answer)).problem, "$service $answer")
            }
        }
        assertEquals(AiProblem.Unclear, assertIs<AccountState.Failed>(ask(AiService.DeepSeek, HttpAnswer(200, """{"balance_infos":[]}"""))).problem)
    }

    @Test
    fun `a slow service is given up`() = runTest {
        http.waitFor = { awaitCancellation() }
        assertEquals(AiProblem.TooSlow, assertIs<AccountState.Failed>(ask(AiService.DeepSeek, HttpAnswer(200, "{}"))).problem)
    }

    @Test
    fun `without a key, or switched off, nothing is asked and nothing is shown`() = runTest {
        ask(AiService.Tavily, HttpAnswer(200, """{"account":{"plan_usage":1}}"""))
        isOn = false
        accounts.refresh(AiService.Tavily)
        assertNull(accounts.states.value[AiService.Tavily])
        isOn = true
        key = null
        accounts.refresh(AiService.Tavily)
        accounts.refresh(AiService.Claude)
        assertEquals(emptyMap(), accounts.states.value)
        assertEquals(1, http.requests.size)
        assertTrue(accounts.knows(AiService.DeepSeek))
        assertFalse(accounts.knows(AiService.Claude))
    }
}
