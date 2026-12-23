@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.location.LocationPermission
import app.wikaiwalk.core.location.LocationSource
import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.core.location.locationPermission
import app.wikaiwalk.core.location.locationStatus
import app.wikaiwalk.core.ranking.Spot
import app.wikaiwalk.core.ranking.rank
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.wiki.NearbyArticles
import app.wikaiwalk.core.wiki.NearbyState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn

data class MainUiState(
    val permission: LocationPermission = LocationPermission.NotAsked,
    /** Null as long as the permission is missing. */
    val location: LocationStatus? = null,
    val nearby: NearbyState = NearbyState(),
    val spots: List<Spot> = emptyList(),
)

class MainViewModel(source: LocationSource, clock: Clock, nearbyArticles: NearbyArticles, settings: () -> Settings) : ViewModel() {
    private val permission = MutableStateFlow(LocationPermission.NotAsked)
    private var hasAsked = false

    /** GPS and searches run only while a screen shows this, plus 5 seconds so that turning the phone restarts nothing. */
    private val whileShown = SharingStarted.WhileSubscribed(5000)

    private val location = locationStatus(source, clock).shareIn(viewModelScope, whileShown, replay = 1)

    private val nearby = nearbyArticles
        .around(location.filterIsInstance<LocationStatus.Found>().map { it.position })
        .flowOn(Dispatchers.Default)
        .onStart { emit(NearbyState()) }

    val state: StateFlow<MainUiState> = permission
        .flatMapLatest { permission ->
            if (permission == LocationPermission.Precise) {
                combine(location, nearby) { location, nearby ->
                    val here = (location as? LocationStatus.Found)?.position
                    val spots = if (here == null) {
                        emptyList()
                    } else {
                        rank(nearby.articles.orEmpty(), here.latitude, here.longitude, settings().weights)
                    }
                    MainUiState(permission, location, nearby, spots)
                }
            } else {
                flowOf(MainUiState(permission))
            }
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, whileShown, MainUiState())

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
                MainViewModel(app.locationSource, app.clock, app.nearbyArticles, app::settings)
            }
        }
    }
}
