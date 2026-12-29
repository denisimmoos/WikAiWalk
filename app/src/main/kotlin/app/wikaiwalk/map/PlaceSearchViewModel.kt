@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.map

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.places.PlaceSearch
import app.wikaiwalk.core.places.PlaceSearchState
import app.wikaiwalk.core.places.SearchHistory
import app.wikaiwalk.core.wiki.FoundPlace
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What the user is searching for on the map. It survives turning the phone. */
class PlaceSearchViewModel(search: PlaceSearch, private val history: SearchHistory) : ViewModel() {
    var typed by mutableStateOf("")

    /** Goes up when the same words are asked again. */
    private var tries by mutableIntStateOf(0)
    val state: StateFlow<PlaceSearchState> = search.results(snapshotFlow { typed to tries }.map { it.first })
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaceSearchState())
    val before: StateFlow<List<FoundPlace>> = history.places

    fun open() {
        typed = ""
    }

    fun again() {
        tries++
    }

    fun onChosen(place: FoundPlace) = history.add(place)

    fun forget() = history.clear()

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as WikAiWalkApplication
                PlaceSearchViewModel(app.placeSearch, app.searchHistory)
            }
        }
    }
}
