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
import kotlinx.coroutines.delay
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

    /** Gaps are filled once while the app runs, so that no page asks again and again. */
    private val completed = ConcurrentHashMap.newKeySet<CountryAsk>()

    /**
     * [likes] and [avoid] are the headings above the tips. With [isNew], a saved text is written once more, and stays if that fails.
     * An old one counts as gone, and comes back only when no new one can be written (Denis).
     */
    fun open(ask: CountryAsk, likes: String, avoid: String, isNew: Boolean = false) {
        val now = states.value[ask]
        if (running[ask]?.isActive == true || !isNew && now?.info != null && now.problem == null && !isOld(now) && (now.missing.isEmpty() || ask in completed)) return
        running[ask] = scope.launch(background) {
            val saved = load()
            val kept = saved.firstOrNull { it.ask == ask }?.state()
            // Whoever taps "Try again" is reading the old one, so it stays.
            val before = kept?.takeIf { isNew || !isOld(it) }
            if (before != null && !isNew) {
                show(ask, before)
                return@launch complete(ask, likes, avoid, saved.first { it.ask == ask })
            }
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

    /** A page that was written without one of its sources, or without the answer about its gaps, gets them by itself when it is opened again (Denis). */
    private suspend fun complete(ask: CountryAsk, likes: String, avoid: String, written: Written) {
        if (written.missing.isEmpty() && written.isComplete || !isConnected() || !completed.add(ask)) return
        val before = written.state()
        show(ask, before.copy(isWorking = true))
        show(
            ask,
            try {
                stories.requireAi()
                val reading = if (written.missing.isEmpty()) null else read(ask.country)
                when {
                    // Half of the page was never read, so all of it is written from both.
                    reading != null && reading.sources.size > written.sources.size -> write(ask, likes, avoid, before, before)
                    written.isComplete -> before
                    else -> fill(written, likes, avoid).also(::save).state()
                }
            } catch (_: AiException) {
                before // Nobody has asked for it, so nobody needs to know.
            },
        )
    }

    private fun isOld(state: CountryState) = renewal().isOld(state.writtenAtMillis, clock.epochMillis())

    private fun show(ask: CountryAsk, state: CountryState) = mutableStates.update { it + (ask to state) }

    private suspend fun write(ask: CountryAsk, likes: String, avoid: String, before: CountryState?, kept: CountryState?): CountryState {
        // Nobody is asked when the AI can't write anyway.
        stories.requireAi()
        val writer = stories.pageWriter
        if (!isConnected()) throw AiException(AiProblem.NoConnection)
        var reading = read(ask.country)
        if (reading.sources.isNotEmpty() && reading.missing.isNotEmpty()) {
            // A page from one source has many gaps, and writing it again would cost as much once more.
            delay(SECOND_TRY_MILLIS)
            reading = read(ask.country)
        }
        if (reading.sources.isEmpty()) {
            if (reading.missing.isNotEmpty()) return (kept?.copy(isEarlier = true) ?: CountryState()).copy(missing = reading.missing)
            // No site knows the country, and the AI must not guess.
            return CountryState(CountryInfo(), writtenAtMillis = clock.epochMillis())
        }
        val started = CountryState(isWorking = true, sources = reading.sources.map { it.url }, missing = reading.missing, writer = writer)
        val text = stories.writePage(CountryPrompt.of(ask.country, ask.region, ask.language, reading.sources, likes, avoid)) { soFar ->
            // Only whole lines, so that no half word is on the page.
            if (before == null) CountryInfo.read(soFar.substringBeforeLast('\n', ""), ask.country).takeUnless { it.isEmpty }?.let { show(ask, started.copy(info = it)) }
        }
        val info = CountryInfo.read(text, ask.country)
        if (info.isEmpty) throw AiException(AiProblem.NoAnswer)
        val written = Written(ask, CountryPrompt.VERSION, text, started.sources, reading.missing, clock.epochMillis(), writer, hasFamily = true)
        // It is paid, so it is kept before anything else is asked.
        save(written)
        return fill(written, likes, avoid).also(::save).state()
    }

    private fun save(written: Written) = store.write(FILE, Json.encodeToString((listOf(written) + load().filter { it.ask != written.ask }).take(MAX_SAVED)))

    /** At least 3 tips of each kind, and no gap that can be filled (Denis). Once only, and a page with fewer is still a good one. */
    private suspend fun fill(written: Written, likes: String, avoid: String): Written {
        val ask = written.ask
        val info = CountryInfo.read(written.text, ask.country)
        // Pages from before 0.99.0 have no lines for mothers and fathers. They get them with this small question, and aren't written anew.
        val gaps = info.gaps(CountryPrompt.hasOwnNames(ask.country, ask.language)) + if (written.hasFamily) emptyList() else CountryPrompt.familyGaps(ask.country)
        if (gaps.isEmpty() && info.hasTips(true) && info.hasTips(false)) return written.copy(hasAskedGaps = true)
        return try {
            // Mostly they are still saved, and the sites cost nothing.
            val hours = if (gaps.none { it == CountryFact.Water.key || it == CountryFact.Shops.key }) "" else read(ask.country).sources.joinToString("\n", transform = CountrySources::hoursOf).trim()
            val answer = stories.writePage(CountryPrompt.more(ask.country, info, gaps, hours, ask.language, likes, avoid))
            val new = CountryInfo.read(answer, ask.country)
            val tips = listOf(true, false).flatMap { isGood -> new.advice.filter { it.isGood == isGood }.take((CountryPrompt.LEAST_TIPS - info.advice.count { it.isGood == isGood }).coerceAtLeast(0)) }
                .map { (if (it.isGood) "good: " else "bad: ") + it.text }
            val lines = new.topics.map { it.key.key to it.value } + new.facts.map { it.key.key.orEmpty() to it.value.key + if (it.key == CountryFact.Shops && new.hasMiddayBreak) ", ${CountryAnswer.MIDDAY}" else "" } + new.family.map { it.key.key to it.value } + new.names.map { "name" to "${it.key} | ${it.value}" }
            written.copy(text = (listOf(written.text) + tips + lines.filter { it.first in gaps }.map { "${it.first}: ${it.second}" }).joinToString("\n"), hasAskedGaps = true, hasFamily = true)
        } catch (_: AiException) {
            written
        }
    }

    /** Another language, or another try after the AI has failed, needs no new questions. Only a site that is missing is asked again. */
    private suspend fun read(country: String): CountryReading {
        val now = clock.epochMillis()
        val known = store.saved<List<Read>>(SOURCES_FILE).orEmpty().filter { it.version == SOURCES_VERSION && now - it.atMillis in 0 until SOURCES_KEPT_MILLIS && it.atMillis >= renewal().sinceMillis }
        val own = known.filter { it.country == country }
        val reading = sources.read(country, own.map { it.source })
        val new = reading.sources.filter { one -> own.none { it.source == one } }.map { Read(country, now, it, SOURCES_VERSION) }
        if (new.isNotEmpty()) store.write(SOURCES_FILE, Json.encodeToString((new + known).take(MAX_SOURCES)))
        return reading
    }

    @Serializable
    private data class Read(val country: String, val atMillis: Long, val source: CountrySource, /** Goes up when more is taken out of an article. */ val version: Int = 1)

    private fun load(): List<Written> = store.saved<List<Written>>(FILE).orEmpty().filter { it.version == CountryPrompt.VERSION }

    @Serializable
    private data class Written(val ask: CountryAsk, val version: Int, val text: String, val sources: List<String>, val missing: List<CountrySite>, val atMillis: Long, val writer: String, /** Called `isFilled` until 0.98.2. Those pages are asked about once more, because of answers that were only true on some days. */ val hasAskedGaps: Boolean = false, val hasFamily: Boolean = false) {
        /** Nothing is left to ask. */
        val isComplete get() = hasAskedGaps && hasFamily

        fun state() = CountryState(CountryInfo.read(text, ask.country), isWorking = false, sources, missing, atMillis, writer)
    }

    companion object {
        const val FILE = "countries.json"
        private const val MAX_SAVED = 100
        private const val SECOND_TRY_MILLIS = 5_000L
        const val SOURCES_FILE = "country-sources.json"
        private const val SOURCES_VERSION = 2
        private const val SOURCES_KEPT_MILLIS = 7 * 24 * 3_600_000L

        /** Each has up to 40,000 letters. */
        private const val MAX_SOURCES = 10
    }
}
