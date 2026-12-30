package app.wikaiwalk.walk

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.walk.NearSights
import app.wikaiwalk.core.walk.Vibration
import app.wikaiwalk.core.walk.Vibrator
import app.wikaiwalk.settings.Choice
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.lengthText

@StringRes
fun nameOf(vibration: Vibration): Int = when (vibration) {
    Vibration.Off -> R.string.value_off
    Vibration.Short -> R.string.vibration_short
    Vibration.Twice -> R.string.vibration_twice
    Vibration.Long -> R.string.vibration_long
}

@Composable
private fun againName(minutes: Int): String = when (minutes) {
    60 -> stringResource(R.string.vibration_again_hour)
    24 * 60 -> stringResource(R.string.vibration_again_day)
    else -> stringResource(R.string.vibration_again_minutes, minutes)
}

/** A tap chooses it and lets the user feel it. */
@Composable
fun VibrationSetting(global: GlobalSettings, vibrator: Vibrator, onOpenPhoneSettings: () -> Unit, onChange: (GlobalSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (vibration in Vibration.entries) {
            Choice(stringResource(nameOf(vibration)), global.vibration == vibration) {
                onChange(global.copy(vibration = vibration))
                vibrator.vibrate(vibration)
            }
        }
        SmallText(
            if (vibrator.isThere) stringResource(R.string.vibration_text, lengthText(NearSights.NEAR_METERS)) else stringResource(R.string.vibration_missing),
        )
        if (vibrator.isThere && global.vibration != Vibration.Off) {
            Text(stringResource(R.string.vibration_again), style = MaterialTheme.typography.titleSmall)
            for (minutes in NearSights.AGAIN_AFTER_MINUTES) {
                Choice(againName(minutes), global.vibratesAgainAfterMinutes == minutes) { onChange(global.copy(vibratesAgainAfterMinutes = minutes)) }
            }
            SmallText(stringResource(R.string.vibration_again_text))
            SmallText(stringResource(if (vibrator.isSwitchedOff) R.string.vibration_switched_off else R.string.vibration_not_felt))
            Pill(stringResource(R.string.vibration_phone_settings), onOpenPhoneSettings)
        }
    }
}
