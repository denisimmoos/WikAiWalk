@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.location

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.location.LocationPermission
import app.wikaiwalk.core.location.LocationSource
import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.core.location.locationPermission
import app.wikaiwalk.core.location.locationStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** [status] is null as long as the permission is missing. */
data class LocationUiState(val permission: LocationPermission, val status: LocationStatus? = null)

class LocationViewModel(source: LocationSource, clock: Clock) : ViewModel() {
    private val permission = MutableStateFlow(LocationPermission.NotAsked)
    private var hasAsked = false

    /** GPS runs only while a screen shows this, plus 5 seconds so that turning the phone doesn't restart it. */
    val state: StateFlow<LocationUiState> = permission
        .flatMapLatest { permission ->
            if (permission == LocationPermission.Precise) {
                locationStatus(source, clock).map { LocationUiState(permission, it) }
            } else {
                flowOf(LocationUiState(permission))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LocationUiState(LocationPermission.NotAsked))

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
                LocationViewModel(app.locationSource, app.clock)
            }
        }
    }
}
