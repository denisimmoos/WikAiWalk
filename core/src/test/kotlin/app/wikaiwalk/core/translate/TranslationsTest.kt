@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.translate

import app.wikaiwalk.core.ai.FakeNetworkSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class TranslationsTest {
    private val translator = FakeTranslator()
    private val network = FakeNetworkSource()
    private var language = "en"

    private fun TestScope.translations() = Translations(translator, network, backgroundScope) { language }

    private suspend fun Translations.steps(from: String, mayUseMobileData: Boolean = false) =
        buildList { translate("Ein Turm. Er ist alt.", from, mayUseMobileData) { add(it) } }

    @Test
    fun `on Wi-Fi the language is loaded once, and then every sentence is translated`() = runTest {
        val translations = translations()
        val done = Translation.Done("de", "en", "[en] Ein Turm. [en] Er ist alt.")
        val working = Translation.Working("de", isLoading = false)
        assertEquals(listOf(Translation.Working("de", isLoading = true), working, done), translations.steps("de"))
        assertEquals(listOf(working, done), translations.steps("de"))
        assertEquals(1, translator.loads)
    }

    @Test
    fun `the user's own language stays as it is`() = runTest {
        assertEquals(emptyList(), translations().steps("en"))
        language = "de"
        assertEquals(emptyList(), translations().steps("de-CH"))
        assertNull(translations().of("de"))
    }

    @Test
    fun `mobile data is only used when the user wants it`() = runTest {
        network.isMobile = true
        language = "fr"
        val translations = translations()
        assertEquals(listOf<Translation>(Translation.NeedsLoading("de", 70)), translations.steps("de"))
        assertNull(translations.of("de"))
        assertEquals(0, translator.loads)
        assertEquals("[fr] Ein Turm. [fr] Er ist alt.", (translations.steps("de", mayUseMobileData = true).last() as Translation.Done).text)
        assertNotNull(translations.of("de"))
    }

    @Test
    fun `what can't be translated says so`() = runTest {
        assertEquals(listOf<Translation>(Translation.Impossible("eu")), translations().steps("eu"))
        assertNull(translations().of("eu"))
        translator.gate = CompletableDeferred(false)
        assertEquals(Translation.Failed("de"), translations().steps("de").last())
        assertNull(translations().of("de"))
        translator.gate = CompletableDeferred(true)
        translator.isBroken = true
        assertEquals(Translation.Failed("de"), translations().steps("de").last())
    }

    @Test
    fun `without internet or when it takes too long, loading ends`() = runTest {
        network.isOn = false
        assertEquals(Translation.Failed("de"), translations().steps("de").last())
        assertEquals(0, translator.loads)
        network.isOn = true
        translator.gate = CompletableDeferred()
        assertEquals(Translation.Failed("de"), translations().steps("de").last())
        assertEquals(Translations.LONGEST_LOADING_MILLIS, currentTime)
    }

    @Test
    fun `card and story load a language together, and the story doesn't wait for ever`() = runTest {
        translator.gate = CompletableDeferred()
        val translations = translations()
        backgroundScope.launch { translations.steps("de") }
        runCurrent()
        val start = currentTime
        assertNull(translations.of("de"))
        assertEquals(Translations.LONGEST_WAIT_MILLIS, currentTime - start)
        // The loading goes on, also when the phone has left the Wi-Fi.
        network.isMobile = true
        val next = async { translations.of("de") }
        runCurrent()
        translator.gate.complete(true)
        assertNotNull(next.await())
        assertEquals(1, translator.loads)
    }
}
