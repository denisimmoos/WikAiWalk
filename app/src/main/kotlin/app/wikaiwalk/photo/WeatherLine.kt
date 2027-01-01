package app.wikaiwalk.photo

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.text.util.LocalePreferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.ai.KeySetting
import app.wikaiwalk.ai.KeysViewModel
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.weather.Degrees
import app.wikaiwalk.core.walk.SkyWatch
import app.wikaiwalk.core.weather.MapWeather
import app.wikaiwalk.core.weather.OpenWeatherClient
import app.wikaiwalk.core.weather.PhotoWeather
import app.wikaiwalk.core.weather.Sky
import app.wikaiwalk.core.weather.Weather
import app.wikaiwalk.settings.Choice
import app.wikaiwalk.settings.MinutesSlider
import app.wikaiwalk.settings.NumberSlider
import app.wikaiwalk.settings.SwitchRow
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.lengthText
import kotlin.math.roundToInt

/** For example "Light rain, 12 °C". */
@Composable
fun WeatherLine(weather: Weather, degrees: Degrees?, modifier: Modifier = Modifier, color: Color = Brand.Navy, sourceColor: Color = Brand.SecondText) {
    Column(modifier, Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            symbolOf(weather)?.let { Icon(painterResource(it), contentDescription = null, Modifier.size(22.dp), tint = color) }
            Text(weatherText(LocalContext.current, weather, degrees), color = color, style = MaterialTheme.typography.titleSmall)
        }
        OpenWeatherSource(sourceColor)
    }
}

/** For example a cloud with "12°", at the end of a line. */
@Composable
fun ShortWeather(weather: Weather, degrees: Degrees?) {
    val words = weatherText(LocalContext.current, weather, degrees)
    Row(Modifier.clearAndSetSemantics { contentDescription = words }, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
        symbolOf(weather)?.let { Icon(painterResource(it), contentDescription = null, Modifier.size(16.dp), tint = Brand.SecondText) }
        SmallText(shortDegrees(weather.celsius, degrees))
    }
}

/** OpenWeather wants its name, its logo and a link where its data is shown. */
@Composable
fun OpenWeatherSource(color: Color) {
    val browser = LocalUriHandler.current
    Row(
        Modifier.clickable(role = Role.Button) { browser.openUri(OpenWeatherClient.SITE) }.heightIn(min = 48.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        // Its letters are black, so it needs white behind it on a dark page. The words beside it name it for TalkBack.
        Surface(shape = MaterialTheme.shapes.small, color = Color.White) { Logo(null) }
        Text(stringResource(R.string.weather_source), color = color, textDecoration = TextDecoration.Underline, style = MaterialTheme.typography.bodySmall)
    }
}

/** A link too, for where there is no room for the words. */
@Composable
fun OpenWeatherLogo() {
    val browser = LocalUriHandler.current
    Box(Modifier.clickable(role = Role.Button) { browser.openUri(OpenWeatherClient.SITE) }.heightIn(min = 48.dp), Alignment.Center) { Logo(stringResource(R.string.weather_source)) }
}

@Composable
private fun Logo(label: String?) = Image(painterResource(R.drawable.openweather_logo), label, Modifier.padding(6.dp).size(84.dp, 32.dp))

private fun phoneDegrees(): Degrees =
    if (LocalePreferences.getTemperatureUnit() == LocalePreferences.TemperatureUnit.FAHRENHEIT) Degrees.Fahrenheit else Degrees.Celsius

/** Null means as the phone is set. */
private val Degrees?.isFahrenheit: Boolean get() = (this ?: phoneDegrees()) == Degrees.Fahrenheit

private fun numberOf(celsius: Double, degrees: Degrees?): Int = (if (degrees.isFahrenheit) celsius * 9 / 5 + 32 else celsius).roundToInt()

/** For example "12 °C". */
fun degreesText(context: Context, celsius: Double, degrees: Degrees?): String =
    context.getString(if (degrees.isFahrenheit) R.string.weather_fahrenheit else R.string.weather_celsius, numberOf(celsius, degrees))

/** For example "12°", where there is little room. */
@Composable
fun shortDegrees(celsius: Double, degrees: Degrees?): String = stringResource(R.string.weather_degrees, numberOf(celsius, degrees))

fun weatherText(context: Context, weather: Weather, degrees: Degrees?): String {
    val temperature = degreesText(context, weather.celsius, degrees)
    val sky = weather.sky ?: return temperature
    return context.getString(R.string.weather_line, context.getString(nameOf(sky)), temperature)
}

@StringRes
private fun nameOf(sky: Sky): Int = when (sky) {
    Sky.Clear -> R.string.sky_clear
    Sky.FewClouds -> R.string.sky_few_clouds
    Sky.SomeClouds -> R.string.sky_some_clouds
    Sky.Cloudy -> R.string.sky_cloudy
    Sky.Overcast -> R.string.sky_overcast
    Sky.Drizzle -> R.string.sky_drizzle
    Sky.LightRain -> R.string.sky_light_rain
    Sky.Rain -> R.string.sky_rain
    Sky.HeavyRain -> R.string.sky_heavy_rain
    Sky.FreezingRain -> R.string.sky_freezing_rain
    Sky.LightSnow -> R.string.sky_light_snow
    Sky.Snow -> R.string.sky_snow
    Sky.HeavySnow -> R.string.sky_heavy_snow
    Sky.Sleet -> R.string.sky_sleet
    Sky.Thunderstorm -> R.string.sky_thunderstorm
    Sky.Mist -> R.string.sky_mist
    Sky.Fog -> R.string.sky_fog
    Sky.Haze -> R.string.sky_haze
    Sky.Smoke -> R.string.sky_smoke
    Sky.Dust -> R.string.sky_dust
    Sky.Ash -> R.string.sky_ash
    Sky.Squalls -> R.string.sky_squalls
    Sky.Tornado -> R.string.sky_tornado
}

@DrawableRes
fun symbolOf(weather: Weather): Int? = when (weather.sky) {
    null -> null
    Sky.Clear -> if (weather.isNight) R.drawable.ic_weather_moon else R.drawable.ic_weather_sun
    Sky.FewClouds, Sky.SomeClouds -> if (weather.isNight) R.drawable.ic_weather_cloud else R.drawable.ic_weather_sun_cloud
    Sky.Cloudy, Sky.Overcast -> R.drawable.ic_weather_cloud
    Sky.Drizzle, Sky.LightRain, Sky.Rain, Sky.HeavyRain, Sky.FreezingRain -> R.drawable.ic_weather_rain
    Sky.LightSnow, Sky.Snow, Sky.HeavySnow, Sky.Sleet -> R.drawable.ic_weather_snow
    Sky.Thunderstorm -> R.drawable.ic_weather_thunder
    Sky.Mist, Sky.Fog, Sky.Haze, Sky.Smoke, Sky.Dust, Sky.Ash -> R.drawable.ic_weather_fog
    Sky.Squalls, Sky.Tornado -> R.drawable.ic_weather_wind
}

/** Where the weather is shown, how often the map asks for it, how long before the guide speaks of it, its unit, the key, and why there is none. */
@Composable
fun WeatherSetting(keys: KeysViewModel, weather: PhotoWeather, onMap: MapWeather, global: GlobalSettings, onChange: (GlobalSettings) -> Unit) {
    val problem by weather.problem.collectAsStateWithLifecycle()
    val map by onMap.state.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SwitchRow(stringResource(R.string.weather_switch), global.savesWeather) { onChange(global.withWeather(photos = it)) }
        SwitchRow(stringResource(R.string.weather_map_switch), global.showsWeather) { onChange(global.withWeather(map = it)) }
        if (global.showsWeather) {
            MinutesSlider(R.string.weather_minutes, global.weatherMinutes, MapWeather.MINUTES) { onChange(global.copy(weatherMinutes = it)) }
            NumberSlider(stringResource(R.string.weather_distance, lengthText(global.weatherKilometers * 1_000.0)), global.weatherKilometers, MapWeather.KILOMETERS) { onChange(global.copy(weatherKilometers = it)) }
        }
        MinutesSlider(R.string.weather_sun_before, global.sunMinutes, SkyWatch.SUN_MINUTES) { onChange(global.copy(sunMinutes = it)) }
        if (global.savesWeather || global.showsWeather) {
            MinutesSlider(R.string.weather_rain_before, global.rainMinutes, SkyWatch.RAIN_MINUTES) { onChange(global.copy(rainMinutes = it)) }
        }
        SmallText(stringResource(R.string.weather_before_text))
        Text(stringResource(R.string.weather_degrees_title))
        Column(Modifier.selectableGroup()) {
            val ofPhone = stringResource(if (phoneDegrees() == Degrees.Fahrenheit) R.string.weather_in_fahrenheit else R.string.weather_in_celsius)
            for ((unit, name) in listOf(null to stringResource(R.string.weather_as_phone, ofPhone), Degrees.Celsius to stringResource(R.string.weather_in_celsius), Degrees.Fahrenheit to stringResource(R.string.weather_in_fahrenheit))) {
                Choice(name, global.degrees == unit) { onChange(global.copy(degrees = unit)) }
            }
        }
        if (global.savesWeather || global.showsWeather) KeySetting(keys, profile = null)
        SmallText(stringResource(R.string.weather_text, lengthText(1_000.0)))
        problem?.takeIf { global.savesWeather }?.let { Text(stringResource(R.string.weather_problem) + " " + problemText(it.problem, it.detail, keys.service)) }
        map.problem?.takeIf { global.showsWeather }?.let { Text(stringResource(R.string.weather_map_problem) + " " + problemText(it.problem, it.detail, keys.service)) }
    }
}
