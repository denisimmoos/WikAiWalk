package app.wikaiwalk.location

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.wikaiwalk.R
import app.wikaiwalk.core.location.LocationPermission
import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.GuideFace
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.lengthText
import kotlin.math.ceil

@Composable
fun LocationSection(
    permission: LocationPermission,
    status: LocationStatus?,
    onAskPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
) {
    val ask = MessageAction(stringResource(R.string.location_allow), onAskPermission)
    val settings = MessageAction(stringResource(R.string.open_app_settings), onOpenAppSettings)
    when (permission) {
        LocationPermission.NotAsked -> {
            // Google wants the user to know what for, also in the background, and to be able to say no before Android asks.
            var isLater by rememberSaveable { mutableStateOf(false) }
            if (isLater) {
                Message(stringResource(R.string.location_denied_title), stringResource(R.string.location_denied_text), MessageAction(ask.label) { isLater = false })
            } else {
                Message(
                    stringResource(R.string.location_ask_title),
                    stringResource(R.string.location_ask_text),
                    MessageAction(stringResource(R.string.start_continue), onAskPermission),
                    MessageAction(stringResource(R.string.location_later)) { isLater = true },
                    face = GuideFace.Hello,
                )
            }
        }
        LocationPermission.Denied ->
            Message(stringResource(R.string.location_denied_title), stringResource(R.string.location_denied_text), ask)
        LocationPermission.Blocked ->
            Message(stringResource(R.string.location_denied_title), stringResource(R.string.location_blocked_text), settings, ask)
        LocationPermission.ApproximateOnly ->
            Message(stringResource(R.string.location_approximate_title), stringResource(R.string.location_approximate_text), ask, settings)
        LocationPermission.Precise -> Status(status ?: LocationStatus.Searching, onOpenLocationSettings)
    }
}

@Composable
private fun Status(status: LocationStatus, onOpenLocationSettings: () -> Unit) {
    when (status) {
        LocationStatus.Searching -> SmallText(stringResource(R.string.location_searching))
        LocationStatus.SwitchedOff -> Message(
            stringResource(R.string.location_off_title),
            stringResource(R.string.location_off_text),
            MessageAction(stringResource(R.string.open_location_settings), onOpenLocationSettings),
        )
        is LocationStatus.Lost -> {
            Message(stringResource(R.string.location_lost_title), stringResource(R.string.location_lost_text))
        }
        // The pin on the map shows it.
        is LocationStatus.Found -> Unit
    }
}

/** The numbers, for somebody who looks for them in the settings. */
@Composable
fun PositionDetails(status: LocationStatus?) = when (status) {
    is LocationStatus.Found -> Column {
        Text(coordinates(status.position))
        Text(stringResource(R.string.location_accuracy, lengthText(ceil(status.position.accuracyMeters))))
        val age = status.ageSeconds.toInt()
        Text(pluralStringResource(R.plurals.location_age, age, age))
    }
    is LocationStatus.Lost -> Column {
        Text(stringResource(R.string.location_lost_title))
        status.last?.let { Text(stringResource(R.string.location_last) + ": " + coordinates(it)) }
    }
    else -> Text(stringResource(R.string.location_none))
}

@Composable
fun coordinates(position: Position): String =
    String.format(LocalConfiguration.current.locales[0], "%.5f / %.5f", position.latitude, position.longitude)
