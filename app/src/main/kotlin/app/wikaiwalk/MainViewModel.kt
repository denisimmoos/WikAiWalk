@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.core.location.LocationPermission
import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.core.location.locationPermission
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.Surroundings
import app.wikaiwalk.core.places.nearestFirst
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.voice.AiState
import app.wikaiwalk.core.voice.Narrator
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.core.sights.SightsState
import app.wikaiwalk.core.wiki.NearbyState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val permission: LocationPermission = LocationPermission.NotAsked,
    /** Null as long as the permission is missing. */
    val location: LocationStatus? = null,
    val nearby: NearbyState = NearbyState(),
    val places: List<Place> = emptyList(),
    val sights: SightsState = SightsState(),
)

class MainViewModel(
    surroundings: Surroundings,
    private val settings: SettingsKeeper,
    narrator: Narrator,
    val teller: StoryTeller,
) : ViewModel() {
    private val permission = MutableStateFlow(LocationPermission.NotAsked)
    private var hasAsked = false
    private val whileShown = SharingStarted.WhileSubscribed()

    val state: StateFlow<MainUiState> = permission
        .flatMapLatest { permission ->
            if (permission == LocationPermission.Precise) {
                surroundings.now.map { (location, nearby, sights) ->
                    // Without GPS, the last places stay in the list, as they do on the map.
                    val here = when (location) {
                        is LocationStatus.Found -> location.position
                        is LocationStatus.Lost -> location.last
                        else -> null
                    }
                    val places = if (here == null) {
                        emptyList()
                    } else {
                        nearestFirst(nearby.articles.orEmpty(), here.latitude, here.longitude, sights.sights)
                    }
                    MainUiState(permission, location, nearby, places, sights)
                }.flowOn(Dispatchers.Default)
            } else {
                flowOf(MainUiState(permission))
            }
        }
        .stateIn(viewModelScope, whileShown, MainUiState())

    val story: StateFlow<StoryState> = teller.state
    val ai: StateFlow<AiState> = teller.ai
    val speed: StateFlow<Float> = settings.effective.map { it.speakingSpeed }
        .stateIn(viewModelScope, whileShown, settings.effective.value.speakingSpeed)

    init {
        viewModelScope.launch { settings.effective.collect { narrator.setSound(it.sound) } }
    }

    fun onSpeed(speed: Float) = settings.change { withSpeed(speed) }

    fun onPermissionAnswered() {
        hasAsked = true
    }

    fun onPermissionChecked(preciseGranted: Boolean, approximateGranted: Boolean, mayExplain: Boolean) {
        permission.value = locationPermission(preciseGranted, approximateGranted, mayExplain, hasAsked)
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as WikAiWalkApplication
                MainViewModel(app.surroundings, app.settings, app.narrator, app.storyTeller)
            }
        }
    }
}
