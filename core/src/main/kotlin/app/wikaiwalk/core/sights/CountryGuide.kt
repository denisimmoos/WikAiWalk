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
    /** It was there before, because no new one could be written. */
    val isEarlier: Boolean = false,
)

/**
 * The AI of the user writes about every country from two sources (Denis). Each text is written when the page is opened for the first time, and
 * then kept until [renewal] says that it is old, so it seldom costs something and works without internet.
 */
class CountryGuide(
    private val sources: CountrySources,
    private val stories: AiStories,
    private val store: TextStore,
    private val clock: WallClock,
    /** What was begun is paid, so it goes on when the page is closed. */
    private val scope: CoroutineScope,
    private val background: CoroutineContext,
    private val isConnected: () -> Boolean = { true },
    private val renewal: () -> CountryRenewal = { CountryRenewal() },
) {
    private val mutableStates = MutableStateFlow<Map<CountryAsk, CountryState>>(emptyMap())
    val states: StateFlow<Map<CountryAsk, CountryState>> = mutableStates.asStateFlow()
    private val running = ConcurrentHashMap<CountryAsk, Job>()

    /**
     * [likes] and [avoid] are the headings above the tips. With [isNew], a saved text is written once more, and stays if that fails.
     * An old one counts as gone, and comes back only when no new one can be written (Denis).
     */
    fun open(ask: CountryAsk, likes: String, avoid: String, isNew: Boolean = false) {
        val now = states.value[ask]
        if (running[ask]?.isActive == true || !isNew && now?.info != null && now.problem == null && !isOld(now)) return
        running[ask] = scope.launch(background) {
            val saved = load()
            val kept = saved.firstOrNull { it.ask == ask }?.state()
            // Whoever taps "Try again" is reading the old one, so it stays.
            val before = kept?.takeIf { isNew || !isOld(it) }
            if (before != null && !isNew) return@launch show(ask, before)
            show(ask, before?.copy(isWorking = true) ?: CountryState(isWorking = true))
            try {
                show(ask, write(ask, likes, avoid, before, kept))
            } catch (e: AiException) {
                // The text for another part of the country is better than none.
                val instead = kept?.copy(isEarlier = true) ?: saved.firstOrNull { it.ask.copy(region = ask.region) == ask }?.state()?.copy(isEarlier = true) ?: CountryState()
                show(ask, instead.copy(problem = e.problem, detail = e.detail, service = stories.service))
            }
        }
    }

    private fun isOld(state: CountryState) = renewal().isOld(state.writtenAtMillis, clock.epochMillis())

    private fun show(ask: CountryAsk, state: CountryState) = mutableStates.update { it + (ask to state) }

    private suspend fun write(ask: CountryAsk, likes: String, avoid: String, before: CountryState?, kept: CountryState?): CountryState {
        // Nobody is asked when the AI can't write anyway.
        stories.requireAi()
        val writer = stories.pageWriter
        if (!isConnected()) throw AiException(AiProblem.NoConnection)
        val reading = read(ask.country)
        if (reading.sources.isEmpty()) {
            if (reading.missing.isNotEmpty()) return (kept?.copy(isEarlier = true) ?: CountryState()).copy(missing = reading.missing)
            // No site knows the country, and the AI must not guess.
            return CountryState(CountryInfo(), writtenAtMillis = clock.epochMillis())
        }
        val started = CountryState(isWorking = true, sources = reading.sources.map { it.url }, missing = reading.missing, writer = writer)
        val text = stories.writePage(CountryPrompt.of(ask.country, ask.region, ask.language, reading.sources, likes, avoid)) { soFar ->
            // Only whole lines, so that no half word is on the page.
            if (before == null) CountryInfo.read(soFar.substringBeforeLast('\n', "")).takeUnless { it.isEmpty }?.let { show(ask, started.copy(info = it)) }
        }
        val info = CountryInfo.read(text)
        if (info.isEmpty) throw AiException(AiProblem.NoAnswer)
        val written = Written(ask, CountryPrompt.VERSION, text + more(ask, info, likes, avoid), started.sources, reading.missing, clock.epochMillis(), writer)
        store.write(FILE, Json.encodeToString((listOf(written) + load().filter { it.ask != ask }).take(MAX_SAVED)))
        return written.state()
    }

    /** At least 3 tips of each kind (Denis). Once only, and a page with fewer is still a good one. */
    private suspend fun more(ask: CountryAsk, info: CountryInfo, likes: String, avoid: String): String {
        if (listOf(true, false).all { isGood -> info.advice.count { it.isGood == isGood } >= CountryPrompt.LEAST_TIPS }) return ""
        return try {
            val new = CountryInfo.read(stories.writePage(CountryPrompt.more(ask.country, info, ask.language, likes, avoid)))
            listOf(true, false).flatMap { isGood -> new.advice.filter { it.isGood == isGood }.take((CountryPrompt.LEAST_TIPS - info.advice.count { it.isGood == isGood }).coerceAtLeast(0)) }
                .joinToString("") { "\n" + (if (it.isGood) "good: " else "bad: ") + it.text }
        } catch (_: AiException) {
            ""
        }
    }

    /** Another language, or another try after the AI has failed, needs no new questions. Only a site that is missing is asked again. */
    private suspend fun read(country: String): CountryReading {
        val now = clock.epochMillis()
        val known = store.saved<List<Read>>(SOURCES_FILE).orEmpty().filter { now - it.atMillis in 0 until SOURCES_KEPT_MILLIS && it.atMillis >= renewal().sinceMillis }
        val own = known.filter { it.country == country }
        val reading = sources.read(country, own.map { it.source })
        val new = reading.sources.filter { one -> own.none { it.source == one } }.map { Read(country, now, it) }
        if (new.isNotEmpty()) store.write(SOURCES_FILE, Json.encodeToString((new + known).take(MAX_SOURCES)))
        return reading
    }

    @Serializable
    private data class Read(val country: String, val atMillis: Long, val source: CountrySource)

    private fun load(): List<Written> = store.saved<List<Written>>(FILE).orEmpty().filter { it.version == CountryPrompt.VERSION }

    @Serializable
    private data class Written(val ask: CountryAsk, val version: Int, val text: String, val sources: List<String>, val missing: List<CountrySite>, val atMillis: Long, val writer: String) {
        fun state() = CountryState(CountryInfo.read(text), isWorking = false, sources, missing, atMillis, writer)
    }

    companion object {
        const val FILE = "countries.json"
        private const val MAX_SAVED = 100
        const val SOURCES_FILE = "country-sources.json"
        private const val SOURCES_KEPT_MILLIS = 7 * 24 * 3_600_000L

        /** Each has up to 40,000 letters. */
        private const val MAX_SOURCES = 10
    }
}
