package app.wikaiwalk.weather

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.wikaiwalk.MainActivity
import app.wikaiwalk.Pages
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.settings.GlobalSettings
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The weather on the map, where the user is or looks, and more about it after a tap. */
internal class WeatherPages(activity: MainActivity) : Pages(activity) {
    private fun here(): Spot? = map.position?.let { Spot.of(it.latitude, it.longitude) }

    /** Asks only as long as this is on the screen. */
    @Composable
    fun OnMap(global: GlobalSettings) {
        val elsewhere = map.elsewhere
        val weather = app.mapWeathers.at(elsewhere?.spot)
        fun spot() = if (elsewhere != null) elsewhere.spot else here()
        val isWanted = global.showsWeather && hasKey(AiService.OpenWeather)
        val lifecycle = LocalLifecycleOwner.current
        // Started without a position, it could ask just when the first one comes, and then be started and ask again.
        val isSomewhere = elsewhere != null || map.position != null
        LaunchedEffect(lifecycle, weather, isWanted, isSomewhere, global.weatherMinutes) {
            if (isWanted && isSomewhere) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                withContext(app.background) { weather.keepFresh(global.weatherMinutes, ::spot) }
            }
        }
        val state by weather.state.collectAsStateWithLifecycle()
        val view = state.view?.takeIf { isWanted } ?: return
        val name = elsewhere?.run { name ?: view.report.town ?: stringResource(R.string.map_weather_middle) }
        var isOpen by rememberSaveable { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        fun refresh() {
            scope.launch { withContext(app.background) { spot()?.let { weather.refresh(it) } } }
        }
        WeatherChip(view.report.weather, global.degrees, name) {
            isOpen = true
            refresh()
        }
        if (isOpen) WeatherSheet(view, state, app.wallClock.epochMillis(), global.degrees, name, ::refresh) { isOpen = false }
    }
}
