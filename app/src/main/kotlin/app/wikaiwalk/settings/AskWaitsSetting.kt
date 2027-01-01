package app.wikaiwalk.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.voice.AskWaits
import app.wikaiwalk.ui.SmallText

/** The times stay where they are when they don't count, only grey. */
@Composable
fun AskWaitsSetting(waits: AskWaits, onChange: (AskWaits) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SwitchRow(stringResource(R.string.ask_goes_on), waits.goesOn) { onChange(waits.copy(goesOn = it)) }
    NumberSlider(stringResource(R.string.ask_after_answer, waits.afterAnswerSeconds), waits.afterAnswerSeconds, AskWaits.ANSWER_SECONDS, waits.goesOn) {
        onChange(waits.copy(afterAnswerSeconds = it))
    }
    NumberSlider(stringResource(R.string.ask_no_hurry, waits.noHurrySeconds), waits.noHurrySeconds, AskWaits.SILENCE_SECONDS, waits.goesOn) {
        onChange(waits.copy(noHurrySeconds = it))
    }
    NumberSlider(stringResource(R.string.ask_more, waits.moreSeconds), waits.moreSeconds, AskWaits.SILENCE_SECONDS, waits.goesOn) {
        onChange(waits.copy(moreSeconds = it))
    }
    SmallText(stringResource(if (waits.goesOn) R.string.ask_waits_text else R.string.ask_waits_off))
    TextButton({ onChange(waits.withUsualTimes()) }, enabled = waits.goesOn && waits != waits.withUsualTimes()) { Text(stringResource(R.string.ask_usual)) }
}
