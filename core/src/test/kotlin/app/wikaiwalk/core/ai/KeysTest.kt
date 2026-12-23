package app.wikaiwalk.core.ai

import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeysTest {
    private val claude = AiService.Claude
    private val store = MemoryTextStore()
    private val source = MemoryKeySource()
    private val keeper = KeyKeeper(store, KeyCipher(source))
    private val first = ApiKey.of("not-a-real-key-first-1234")!!
    private val second = ApiKey.of("not-a-real-key-second-5678")!!

    @Test
    fun `a pasted key is cleaned, and other texts are refused`() {
        assertEquals("not-a-real-key-1234", ApiKey.of("  not-a-real-\nkey-1234 \u00a0\n")?.secret)
        for (wrong in listOf("", "short", "not-a-real-key-…-1234", "schlüssel-schlüssel-1234")) assertNull(ApiKey.of(wrong))
    }

    @Test
    fun `global and own keys are kept apart and survive a restart`() {
        assertTrue(keeper.save(claude, null, first))
        assertTrue(keeper.save(claude, 2, second))
        val again = KeyKeeper(store, KeyCipher(source))
        assertEquals(mapOf(null to KeyStatus.Saved("1234"), 2L to KeyStatus.Saved("5678")), again.statuses(claude))
        assertEquals(second.secret, again.key(claude, 2)?.secret)
        assertNull(again.key(claude, 3))
        again.save(claude, null, second)
        again.removeAll(2)
        assertEquals(mapOf<Long?, KeyStatus>(null to KeyStatus.Saved("5678")), again.statuses(claude))
        again.remove(claude, null)
        assertTrue(again.statuses(claude).isEmpty())
    }

    @Test
    fun `the key is nowhere in the clear`() {
        keeper.save(claude, null, first)
        val texts = store.texts.values + first.toString() + keeper.statuses(claude).toString() + keeper.key(claude, null).toString()
        for (text in texts) assertFalse("not-a-real" in text || "first" in text, text)
        val before = store.texts.getValue(KeyKeeper.FILE)
        keeper.save(claude, null, first)
        assertNotEquals(before, store.texts.getValue(KeyKeeper.FILE), "The same key must not look the same twice")
    }

    @Test
    fun `a lost Keystore entry asks for the key again`() {
        keeper.save(claude, null, first)
        for (lose in listOf<() -> Unit>({ source.key = null }, { source.create() })) {
            lose()
            assertEquals(mapOf<Long?, KeyStatus>(null to KeyStatus.Lost), keeper.statuses(claude))
            assertNull(keeper.key(claude, null))
            assertTrue(keeper.save(claude, null, second))
            assertEquals(second.secret, keeper.key(claude, null)?.secret)
        }
    }

    @Test
    fun `a Keystore that doesn't answer for a while loses nothing`() {
        keeper.save(claude, null, first)
        source.isBroken = true
        assertEquals(KeyStatus.Lost, keeper.statuses(claude)[null])
        assertFalse(keeper.save(claude, 2, second))
        source.isBroken = false
        assertEquals(mapOf<Long?, KeyStatus>(null to KeyStatus.Saved("1234")), keeper.statuses(claude))
    }

    @Test
    fun `broken files and a full phone don't crash`() {
        for (broken in listOf("[{", "{}", """[{"service":"Claude","profile":null,"encrypted":"%%"}]""")) {
            store.texts[KeyKeeper.FILE] = broken
            assertNull(keeper.key(claude, null))
        }
        val full = object : TextStore {
            override fun read(name: String): String? = null
            override fun write(name: String, text: String) = Unit
        }
        assertFalse(KeyKeeper(full, KeyCipher(source)).save(claude, null, first))
    }

    @Test
    fun `the test tells a wrong key from missing internet`() = runTest {
        val expected = mapOf(
            200 to KeyResult.Works, 401 to KeyResult.Refused, 402 to KeyResult.Unpaid, 403 to KeyResult.NotAllowed,
            429 to KeyResult.TooManyRequests, 500 to KeyResult.ServiceDown, 529 to KeyResult.ServiceDown,
            302 to KeyResult.Unclear, 404 to KeyResult.Unclear, null to KeyResult.NoConnection,
        )
        for ((status, result) in expected) {
            val http = FakeHttpClient(status?.let { HttpAnswer(it, "") })
            assertEquals(result, ClaudeKeyTest(http).test(first))
            assertEquals(first.secret, http.headers.single()["x-api-key"])
            assertFalse(first.secret in http.requests.single())
        }
    }
}
