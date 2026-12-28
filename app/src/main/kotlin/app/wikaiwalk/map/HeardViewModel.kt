package app.wikaiwalk.map

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.places.HeardList
import app.wikaiwalk.core.places.RemovedPlaces
import app.wikaiwalk.core.places.YourPlace
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Removes places from "Heard" in "Your places": one, several or all. */
class HeardViewModel(private val list: HeardList, private val background: CoroutineContext, private val memory: SavedStateHandle) : ViewModel() {
    /** The keys of the places to remove. Null while the user doesn't choose any. */
    var chosen by mutableStateOf(memory.get<Array<String>>(CHOSEN)?.toSet())
        private set

    /** What an undo brings back, as long as it is offered. */
    var removed by mutableStateOf<RemovedPlaces?>(null)
        private set

    fun select(first: YourPlace?) {
        removed = null
        choose(setOfNotNull(first?.article?.key))
    }

    fun tick(place: YourPlace) {
        val before = chosen ?: return
        val key = place.article.key
        choose(if (key in before) before - key else before + key)
    }

    /** All, or none of them when all are chosen already. */
    fun tickAll(places: List<YourPlace>) {
        val all = places.map { it.article.key }.toSet()
        choose(if (chosen.orEmpty().containsAll(all)) emptySet() else all)
    }

    fun stopSelecting() = choose(null)

    fun remove(places: List<YourPlace>) {
        stopSelecting()
        viewModelScope.launch {
            removed = withContext(background) { list.remove(places.map { it.article.key }.toSet()) }.takeIf { it.places.isNotEmpty() }
        }
    }

    fun undo() {
        val gone = removed ?: return
        removed = null
        viewModelScope.launch(background) { list.putBack(gone) }
    }

    fun forgetUndo() {
        removed = null
    }

    private fun choose(next: Set<String>?) {
        chosen = next
        memory[CHOSEN] = next?.toTypedArray()
    }

    companion object {
        private const val CHOSEN = "heard-chosen"

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as WikAiWalkApplication
                HeardViewModel(app.heardList, app.background, createSavedStateHandle())
            }
        }
    }
}
