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
import app.wikaiwalk.core.ranking.Spot
import app.wikaiwalk.core.ranking.rank
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.tour.Surroundings
import app.wikaiwalk.core.tour.Tour
import app.wikaiwalk.core.tour.TourState
import app.wikaiwalk.core.tour.nextSpot
import app.wikaiwalk.core.voice.Narrator
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.core.wiki.NearbyState
import app.wikaiwalk.log.WalkLogFile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class MainUiState(
    val permission: LocationPermission = LocationPermission.NotAsked,
    /** Null as long as the permission is missing. */
    val location: LocationStatus? = null,
    val nearby: NearbyState = NearbyState(),
    val spots: List<Spot> = emptyList(),
)

data class TourUiState(val tour: TourState = TourState(), val next: Spot? = null, val isInterrupted: Boolean = false)

class MainViewModel(
    surroundings: Surroundings,
    val tour: Tour,
    private val settings: MutableStateFlow<Settings>,
    private val narrator: Narrator,
    val walkLog: WalkLogFile,
    teller: StoryTeller,
) : ViewModel() {
    private val permission = MutableStateFlow(LocationPermission.NotAsked)
    private var hasAsked = false
    private val whileShown = SharingStarted.WhileSubscribed()

    val state: StateFlow<MainUiState> = permission
        .flatMapLatest { permission ->
            if (permission == LocationPermission.Precise) {
                surroundings.now.map { (location, nearby) ->
                    val here = (location as? LocationStatus.Found)?.position
                    val spots = if (here == null) {
                        emptyList()
                    } else {
                        rank(nearby.articles.orEmpty(), here.latitude, here.longitude, settings.value.weights)
                    }
                    MainUiState(permission, location, nearby, spots)
                }
            } else {
                flowOf(MainUiState(permission))
            }
        }
        .stateIn(viewModelScope, whileShown, MainUiState())

    val tourState: StateFlow<TourUiState> = combine(tour.state, tour.interrupted, settings) { tour, interrupted, settings ->
        TourUiState(tour, tour.nextSpot(settings), interrupted != null)
    }.stateIn(viewModelScope, whileShown, TourUiState())

    val story: StateFlow<StoryState> = teller.state
    val speed: StateFlow<Float> = settings.map { it.speakingSpeed }
        .stateIn(viewModelScope, whileShown, settings.value.speakingSpeed)

    val writesWalkLog: StateFlow<Boolean> = settings.map { it.writesWalkLog }
        .stateIn(viewModelScope, whileShown, settings.value.writesWalkLog)

    fun onWalkLog(isOn: Boolean) = settings.update { it.copy(writesWalkLog = isOn) }

    fun onSpeed(speed: Float) {
        settings.update { it.copy(speakingSpeed = speed) }
        narrator.setSpeed(speed)
    }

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
                MainViewModel(app.surroundings, app.tour, app.settings, app.narrator, app.walkLogFile, app.storyTeller)
            }
        }
    }
}
