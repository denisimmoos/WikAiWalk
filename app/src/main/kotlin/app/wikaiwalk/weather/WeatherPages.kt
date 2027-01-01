package app.wikaiwalk.weather

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.wikaiwalk.MainActivity
import app.wikaiwalk.Pages
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.settings.GlobalSettings
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The weather where the user is, on the map, and more about it after a tap. */
internal class WeatherPages(activity: MainActivity) : Pages(activity) {
    private fun here(): Spot? = map.position?.let { Spot.of(it.latitude, it.longitude) }

    /** Asks only as long as this is on the screen. */
    @Composable
    fun OnMap(global: GlobalSettings) {
        val weather = app.mapWeather
        val isWanted = global.showsWeather && hasKey(AiService.OpenWeather)
        val lifecycle = LocalLifecycleOwner.current
        // Started without a position, it could ask just when the first one comes, and then be started and ask again.
        val isSomewhere = map.position != null
        LaunchedEffect(lifecycle, isWanted, isSomewhere, global.weatherMinutes) {
            if (isWanted && isSomewhere) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                withContext(app.background) { weather.keepFresh(global.weatherMinutes, ::here) }
            }
        }
        val state by weather.state.collectAsStateWithLifecycle()
        val view = state.view?.takeIf { isWanted } ?: return
        var isOpen by rememberSaveable { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        fun refresh() {
            scope.launch { withContext(app.background) { here()?.let { weather.refresh(it) } } }
        }
        WeatherChip(view.report.weather, global.degrees) {
            isOpen = true
            refresh()
        }
        if (isOpen) WeatherSheet(view, state, app.wallClock.epochMillis(), global.degrees, ::refresh) { isOpen = false }
    }
}
