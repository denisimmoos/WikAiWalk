package app.wikaiwalk.weather

import android.icu.text.NumberFormat
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.location.Distances
import app.wikaiwalk.core.weather.Air
import app.wikaiwalk.core.weather.Degrees
import app.wikaiwalk.core.weather.MapWeather
import app.wikaiwalk.core.weather.Weather
import app.wikaiwalk.core.weather.WeatherDay
import app.wikaiwalk.core.weather.WeatherStep
import app.wikaiwalk.core.weather.WeatherView
import app.wikaiwalk.core.weather.Wet
import app.wikaiwalk.core.weather.WindDirection
import app.wikaiwalk.map.clockText
import app.wikaiwalk.photo.OpenWeatherLogo
import app.wikaiwalk.photo.OpenWeatherSource
import app.wikaiwalk.photo.degreesText
import app.wikaiwalk.photo.shortDegrees
import app.wikaiwalk.photo.symbolOf
import app.wikaiwalk.photo.weatherText
import app.wikaiwalk.ui.BottomSheet
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.FloatingPill
import app.wikaiwalk.ui.LimitedFont
import app.wikaiwalk.ui.LocalDistances
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.softShadow
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import kotlin.math.roundToInt

/** Small, and white like the other buttons on the map. The finger may also hit a little beside it. The [place] is null where the user is. */
@Composable
fun WeatherChip(weather: Weather, degrees: Degrees?, place: String?, onClick: () -> Unit) = LimitedFont {
    val text = weatherText(LocalContext.current, weather, degrees)
    val label = if (place == null) stringResource(R.string.map_weather, text) else stringResource(R.string.map_weather_elsewhere, place, text)
    Row(
        Modifier.softShadow().clip(CircleShape).background(Color.White)
            .clickable(onClickLabel = stringResource(R.string.map_weather_open), role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .heightIn(min = 28.dp).padding(start = 7.dp, end = 9.dp),
        Arrangement.spacedBy(5.dp),
        Alignment.CenterVertically,
    ) {
        symbolOf(weather)?.let { Icon(painterResource(it), contentDescription = null, Modifier.size(17.dp), tint = Brand.Navy) }
        Text(shortDegrees(weather.celsius, degrees), Modifier.clearAndSetSemantics {}, color = Brand.Navy, style = MaterialTheme.typography.titleSmall)
    }
}

/** Half of the screen at first. A swipe up shows the next days too, and one down goes back or closes it. */
@Composable
fun WeatherSheet(view: WeatherView, state: MapWeather.State, now: Long, degrees: Degrees?, place: String?, onRefresh: () -> Unit, onClose: () -> Unit) {
    var isWhole by rememberSaveable { mutableStateOf(false) }
    BottomSheet(onClose, onSwipe = { isUp -> if (isUp) isWhole = true else if (isWhole) isWhole = false else onClose() }) {
        Content(view, state, now, degrees, place, onRefresh, onClose, isWhole) { isWhole = true }
    }
}

@Composable
private fun ColumnScope.Content(
    view: WeatherView, state: MapWeather.State, now: Long, degrees: Degrees?, place: String?, onRefresh: () -> Unit, onClose: () -> Unit, isWhole: Boolean, onWhole: () -> Unit,
) {
    val context = LocalContext.current
    // The sun rises in the morning there, whatever the time is here.
    val phoneZone = ZoneId.systemDefault()
    val zone = view.report.zone?.takeIf { place != null } ?: phoneZone
    val hasOtherTime = zone.rules.getOffset(Instant.ofEpochMilli(now)) != phoneZone.rules.getOffset(Instant.ofEpochMilli(now))
    val time = context.clockText(view.atMillis)
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        symbolOf(view.report.weather)?.let { Icon(painterResource(it), contentDescription = null, Modifier.size(44.dp), tint = Brand.Navy) }
        Column(Modifier.weight(1f)) {
            if (place != null) Text(place, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(weatherText(context, view.report.weather, degrees), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            SmallText(
                stringResource(if (state.isAsking) R.string.weather_updating else if (state.problem != null) R.string.weather_last else if (place != null) R.string.weather_updated_elsewhere else R.string.weather_updated, time),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        RoundButton(R.drawable.ic_close, stringResource(R.string.close), onClose, color = Brand.Close, iconColor = Brand.Navy)
    }
    val problem = state.problem
    if (state.isAsking) {
        LinearProgressIndicator(Modifier.fillMaxWidth(), color = Brand.Blue, trackColor = Brand.Track)
    } else if (problem != null) {
        Surface(shape = MaterialTheme.shapes.medium, color = Brand.YellowSoft) {
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 2.dp, bottom = 2.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(
                    if (problem.problem == AiProblem.NoConnection) stringResource(R.string.weather_no_internet) else problemText(problem.problem, problem.detail, AiService.OpenWeather),
                    Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleSmall,
                )
                Pill(stringResource(R.string.ai_again), onRefresh, color = Brand.YellowSoft)
            }
        }
    } else {
        view.nextWet(now)?.let { (wet, millis) -> WetHint(stringResource(textOf(wet), context.clockText(millis, zone))) }
    }
    val hours = view.nextHours(now)
    if (hasOtherTime) SmallText(stringResource(R.string.weather_local_time, context.clockText(now, zone)))
    if (hours.isNotEmpty()) Hours(hours, degrees, zone) else if (state.isAsking) HoursToCome()
    Facts(view, degrees, zone)
    val days = view.nextDays(now, zone)
    AnimatedVisibility(isWhole && days.isNotEmpty()) { Days(days, degrees) }
    if (hours.isEmpty() && days.isEmpty() && !state.isAsking && problem == null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SmallText(stringResource(R.string.weather_no_forecast), Modifier.weight(1f))
            Pill(stringResource(R.string.ai_again), onRefresh)
        }
    }
    if (isWhole || days.isEmpty()) return OpenWeatherSource(Brand.SecondText)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        OpenWeatherLogo()
        FloatingPill(R.drawable.ic_up, stringResource(R.string.weather_days), onWhole)
    }
}

@Composable
private fun WetHint(text: String) = Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Brand.BlueSoft) {
    Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_weather_rain), contentDescription = null, Modifier.size(24.dp), tint = Brand.BlueText)
        Text(text, color = Brand.BlueText, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun HoursTitle() = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(stringResource(R.string.weather_hours), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    SmallText(stringResource(R.string.weather_chance), Modifier.weight(1f).clearAndSetSemantics {})
}

/** Five stand side by side, so their words can't become as large as the rest. */
@Composable
private fun Hours(hours: List<WeatherStep>, degrees: Degrees?, zone: ZoneId) {
    HoursTitle()
    LimitedFont {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(6.dp)) {
            for (step in hours) {
                val time = LocalContext.current.clockText(step.atMillis, zone)
                val label = stringResource(R.string.weather_at, time, weatherText(LocalContext.current, step.weather, degrees), percent(step.chance))
                Surface(Modifier.weight(1f).fillMaxHeight().clearAndSetSemantics { contentDescription = label }, shape = MaterialTheme.shapes.medium, color = Brand.Card) {
                    Column(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
                        // "11:00 AM" needs two lines.
                        Text(time, color = Brand.SecondText, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        Spacer(Modifier.weight(1f))
                        symbolOf(step.weather)?.let { Icon(painterResource(it), contentDescription = null, Modifier.size(26.dp), tint = Brand.Navy) }
                        Text(shortDegrees(step.weather.celsius, degrees), style = MaterialTheme.typography.titleSmall)
                        Chance(step.chance)
                    }
                }
            }
            // Without the internet, some of them have passed.
            repeat(HOURS - hours.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun HoursToCome() {
    HoursTitle()
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        repeat(HOURS) { Surface(Modifier.weight(1f).height(110.dp), shape = MaterialTheme.shapes.medium, color = Brand.Card) {} }
    }
}

@Composable
private fun Chance(chance: Double) {
    val isLikely = chance >= WeatherView.LIKELY
    Text(percent(chance), color = if (isLikely) Brand.BlueText else Brand.SecondText, style = if (isLikely) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall)
}

/** What OpenWeather doesn't say is left out. */
@Composable
private fun Facts(view: WeatherView, degrees: Degrees?, zone: ZoneId) {
    val context = LocalContext.current
    val report = view.report
    val facts = listOfNotNull(
        report.feelsLike?.let { R.string.weather_feels to degreesText(context, it, degrees) },
        report.windMetersPerSecond?.let { speed ->
            val text = if (LocalDistances.current == Distances.Miles) stringResource(R.string.speed_miles, (speed * 2.23694).roundToInt()) else stringResource(R.string.speed_km, (speed * 3.6).roundToInt())
            R.string.weather_wind to (report.windFrom?.let { stringResource(R.string.weather_wind_from, text, stringResource(nameOf(it))) } ?: text)
        },
        report.humidity?.let { R.string.weather_humidity to percent(it / 100.0) },
        view.air?.let { R.string.weather_air to stringResource(nameOf(it)) },
        report.sunriseMillis?.let { R.string.weather_sunrise to context.clockText(it, zone) },
        report.sunsetMillis?.let { R.string.weather_sunset to context.clockText(it, zone) },
    )
    val columns = if (LocalDensity.current.fontScale > 1.2f) 2 else 3
    for (row in facts.chunked(columns)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
            for ((name, value) in row) {
                Surface(Modifier.weight(1f).fillMaxHeight(), shape = MaterialTheme.shapes.medium, color = Brand.Card) {
                    Column(Modifier.semantics(mergeDescendants = true) {}.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        SmallText(stringResource(name))
                        Text(value, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Days(days: List<WeatherDay>, degrees: Degrees?) = Column {
    Text(stringResource(R.string.weather_days), Modifier.padding(bottom = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    val locale = LocalConfiguration.current.locales[0]
    for (day in days) {
        val name = if (day.isToday) stringResource(R.string.weather_today) else day.date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, locale)
        val range = stringResource(R.string.weather_range, shortDegrees(day.coldest, degrees), shortDegrees(day.warmest, degrees))
        val sky = weatherText(LocalContext.current, day.weather, degrees).substringBeforeLast(", ")
        val label = stringResource(R.string.weather_at, name, "$sky, $range", percent(day.chance))
        HorizontalDivider(color = Brand.Line)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 36.dp).clearAndSetSemantics { contentDescription = label },
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Text(name, Modifier.weight(1f))
            symbolOf(day.weather)?.let { Icon(painterResource(it), contentDescription = null, Modifier.size(24.dp), tint = Brand.Navy) }
            Text(range, Modifier.widthIn(min = 92.dp), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.End)
            Column(Modifier.widthIn(min = 44.dp), horizontalAlignment = Alignment.End) { Chance(day.chance) }
        }
    }
}

@Composable
private fun percent(part: Double): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) { NumberFormat.getPercentInstance(locale) }.format(part)
}

@StringRes
private fun textOf(wet: Wet): Int = when (wet) {
    Wet.Rain -> R.string.weather_rain_likely
    Wet.Snow -> R.string.weather_snow_likely
    Wet.Thunderstorm -> R.string.weather_thunderstorm_likely
}

@StringRes
private fun nameOf(air: Air): Int = when (air) {
    Air.Good -> R.string.air_good
    Air.Fair -> R.string.air_fair
    Air.Moderate -> R.string.air_moderate
    Air.Poor -> R.string.air_poor
    Air.VeryPoor -> R.string.air_very_poor
}

@StringRes
private fun nameOf(direction: WindDirection): Int = when (direction) {
    WindDirection.North -> R.string.wind_north
    WindDirection.NorthEast -> R.string.wind_north_east
    WindDirection.East -> R.string.wind_east
    WindDirection.SouthEast -> R.string.wind_south_east
    WindDirection.South -> R.string.wind_south
    WindDirection.SouthWest -> R.string.wind_south_west
    WindDirection.West -> R.string.wind_west
    WindDirection.NorthWest -> R.string.wind_north_west
}

private const val HOURS = 5
