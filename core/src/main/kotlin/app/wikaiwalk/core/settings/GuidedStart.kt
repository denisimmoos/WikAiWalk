package app.wikaiwalk.core.settings

import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.storage.saved
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One screen each. The names are saved, so they stay as they are. */
enum class StartStep { Welcome, Currency, Stories, Voice, Search, Places, Weather, Done }

/**
 * Leads through the setup when the app is opened for the first time, and later when the user wants it. Every step
 * is saved at once, because Android may close the app while the user copies a key elsewhere.
 */
class GuidedStart(private val store: TextStore) {
    @Serializable
    data class State(
        /** Null when it is over. */
        val step: StartStep? = null,
        /** The user has started it from the settings, and may close it at any time. */
        val isAgain: Boolean = false,
    )

    private val mutableState = MutableStateFlow(store.saved<State>(FILE) ?: firstState())
    val state: StateFlow<State> = mutableState

    /** Whoever comes from an older version has set up the app already. */
    private fun firstState(): State {
        val isNew = listOf(FILE, SettingsKeeper.FILE, KeyKeeper.FILE).none(store::exists)
        return State(if (isNew) StartStep.Welcome else null).also(::write)
    }

    fun startAgain() = save(State(StartStep.Welcome, isAgain = true))

    fun next() = goTo { StartStep.entries.getOrNull(it.ordinal + 1) }

    /** Does nothing on the first one. */
    fun back() = goTo { StartStep.entries.getOrNull(it.ordinal - 1) ?: it }

    /** Nothing is left to set up after a backup. */
    fun finish() = goTo { StartStep.Done }

    fun close() = goTo { null }

    private fun goTo(target: (StartStep) -> StartStep?) {
        val now = state.value
        save(now.copy(step = target(now.step ?: return)))
    }

    private fun save(state: State) {
        write(state)
        mutableState.value = state
    }

    private fun write(state: State) = store.writeSoon(FILE) { Json.encodeToString(state) }

    companion object {
        const val FILE = "guided-start.json"
    }
}

/** The chosen AI, unless it has no key while another one has. Without this, a key could lie there unused. */
fun GlobalSettings.withServiceThatHasKey(hasKey: (AiService) -> Boolean): GlobalSettings =
    if (hasKey(aiService)) this else copy(aiService = AiService.FOR_STORIES.firstOrNull(hasKey) ?: aiService)
