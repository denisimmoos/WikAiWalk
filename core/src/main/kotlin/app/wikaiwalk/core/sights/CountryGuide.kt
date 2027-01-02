package app.wikaiwalk.core.sights

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One text for each. [region] is the language that people speak in this part of the country, and [language] that of the profile. */
@Serializable
data class CountryAsk(val country: String, val region: String?, val language: String)

/** What is known about a country at the moment. */
data class CountryState(
    /** Null before the first line of the AI has arrived. */
    val info: CountryInfo? = null,
    /** The sites are read, or the AI is writing. */
    val isWorking: Boolean = false,
    /** Addresses of what the AI has read. */
    val sources: List<String> = emptyList(),
    /** These couldn't be reached, so what they say is missing. */
    val missing: List<CountrySite> = emptyList(),
    val writtenAtMillis: Long = 0,
    /** The service and its model. */
    val writer: String = "",
    val problem: AiProblem? = null,
    val detail: String? = null,
    val service: AiService = AiService.Claude,
)

/**
 * The AI of the user writes about every country from two sources (Denis). Each text is written when the page is opened for the first time, and
 * then kept, so it costs once and works without internet.
 */
class CountryGuide(
    private val sources: CountrySources,
    private val stories: AiStories,
    private val store: TextStore,
    private val clock: WallClock,
    /** What was begun is paid, so it goes on when the page is closed. */
    private val scope: CoroutineScope,
    private val background: CoroutineContext,
) {
    private val mutableStates = MutableStateFlow<Map<CountryAsk, CountryState>>(emptyMap())
    val states: StateFlow<Map<CountryAsk, CountryState>> = mutableStates.asStateFlow()
    private val running = ConcurrentHashMap<CountryAsk, Job>()

    /** [likes] and [avoid] are the headings above the tips. With [isNew], a saved text is written once more, and stays if that fails. */
    fun open(ask: CountryAsk, likes: String, avoid: String, isNew: Boolean = false) {
        val now = states.value[ask]
        if (running[ask]?.isActive == true || !isNew && now?.info != null && now.problem == null) return
        running[ask] = scope.launch(background) {
            val before = load().firstOrNull { it.ask == ask && it.version == CountryPrompt.VERSION }?.state()
            if (before != null && !isNew) return@launch show(ask, before)
            show(ask, before?.copy(isWorking = true) ?: CountryState(isWorking = true))
            try {
                show(ask, write(ask, likes, avoid, before))
            } catch (e: AiException) {
                show(ask, (before ?: CountryState()).copy(problem = e.problem, detail = e.detail, service = stories.service))
            }
        }
    }

    private fun show(ask: CountryAsk, state: CountryState) = mutableStates.update { it + (ask to state) }

    private suspend fun write(ask: CountryAsk, likes: String, avoid: String, before: CountryState?): CountryState {
        // Nobody is asked when the AI can't write anyway.
        stories.requireAi()
        val writer = stories.writer
        val reading = sources.read(ask.country)
        if (reading.sources.isEmpty()) {
            if (reading.missing.isNotEmpty()) return (before ?: CountryState()).copy(isWorking = false, missing = reading.missing)
            // No site knows the country, and the AI must not guess.
            return CountryState(CountryInfo())
        }
        val started = CountryState(isWorking = true, sources = reading.sources.map { it.url }, missing = reading.missing, writer = writer)
        val text = stories.write(CountryPrompt.of(ask.country, ask.region, ask.language, reading.sources, likes, avoid)) { soFar ->
            // Only whole lines, so that no half word is on the page.
            if (before == null) CountryInfo.read(soFar.substringBeforeLast('\n', "")).takeUnless { it.isEmpty }?.let { show(ask, started.copy(info = it)) }
        }
        if (CountryInfo.read(text).isEmpty) throw AiException(AiProblem.NoAnswer)
        val written = Written(ask, CountryPrompt.VERSION, text, started.sources, reading.missing, clock.epochMillis(), writer)
        store.write(FILE, Json.encodeToString((listOf(written) + load().filter { it.ask != ask }).take(MAX_SAVED)))
        return written.state()
    }

    private fun load(): List<Written> = store.saved<List<Written>>(FILE).orEmpty()

    @Serializable
    private data class Written(val ask: CountryAsk, val version: Int, val text: String, val sources: List<String>, val missing: List<CountrySite>, val atMillis: Long, val writer: String) {
        fun state() = CountryState(CountryInfo.read(text), isWorking = false, sources, missing, atMillis, writer)
    }

    companion object {
        const val FILE = "countries.json"
        private const val MAX_SAVED = 100
    }
}
