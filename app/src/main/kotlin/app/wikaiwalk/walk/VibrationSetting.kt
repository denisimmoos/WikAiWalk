package app.wikaiwalk.walk

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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

@StringRes
fun nameOf(vibration: Vibration): Int = when (vibration) {
    Vibration.Off -> R.string.value_off
    Vibration.Short -> R.string.vibration_short
    Vibration.Twice -> R.string.vibration_twice
    Vibration.Long -> R.string.vibration_long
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
            if (vibrator.isThere) stringResource(R.string.vibration_text, NearSights.NEAR_METERS.toInt()) else stringResource(R.string.vibration_missing),
        )
        if (vibrator.isThere && global.vibration != Vibration.Off) {
            SmallText(stringResource(if (vibrator.isSwitchedOff) R.string.vibration_switched_off else R.string.vibration_not_felt))
            Pill(stringResource(R.string.vibration_phone_settings), onOpenPhoneSettings)
        }
    }
}
