package app.wikaiwalk.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.wiki.offeredLanguages
import java.util.Locale
import kotlin.math.roundToInt

// Binary fractions, so that adding steps stays exact.
const val SPEED_STEP = 0.125f
const val SLOWEST = 0.5f
const val FASTEST = 2f
private const val LENGTH_STEP = 30

fun languageName(code: String): String = Locale.forLanguageTag(code).displayLanguage

/** [own] is null when the value comes from elsewhere. [elsewhere] then says which one, in words. */
@Composable
fun LanguageSetting(own: String?, elsewhere: String, onChange: (String?) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Column {
        Text(stringResource(R.string.setting_language, own?.let(::languageName) ?: elsewhere))
        OutlinedButton({ isOpen = true }) { Text(stringResource(R.string.setting_language_choose)) }
    }
    if (!isOpen) return
    fun choose(language: String?) {
        isOpen = false
        onChange(language)
    }
    AlertDialog(
        onDismissRequest = { isOpen = false },
        confirmButton = { TextButton({ isOpen = false }) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.setting_language_choose)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Choice(elsewhere, own == null) { choose(null) }
                for (language in offeredLanguages.sortedBy(::languageName)) {
                    Choice(languageName(language), language == own) { choose(language) }
                }
            }
        },
    )
}

@Composable
fun Choice(text: String, isChosen: Boolean, modifier: Modifier = Modifier, onChoose: () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(isChosen, role = Role.RadioButton, onClick = onChoose),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = isChosen, onClick = null)
        Text(text)
    }
}

@Composable
fun SpeedButtons(speed: Float, onSpeed: (Float) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ onSpeed(speed - SPEED_STEP) }, enabled = speed > SLOWEST) { Text(stringResource(R.string.story_slower)) }
        OutlinedButton({ onSpeed(speed + SPEED_STEP) }, enabled = speed < FASTEST) { Text(stringResource(R.string.story_faster)) }
    }
}

/** [own] is null when the global length counts. [onUseGlobal] is only there for a profile. */
@Composable
fun LengthSetting(own: Int?, global: Int = 0, onChange: (Int) -> Unit, onUseGlobal: (() -> Unit)? = null) {
    val seconds = own ?: global
    val text = stringResource(R.string.setting_length, seconds / 60, seconds % 60)
    Column {
        Text(if (own == null) stringResource(R.string.setting_global, text) else text)
        // The saved value counts, so the slider always follows it.
        val slider = rememberSliderState(
            value = seconds.toFloat(),
            steps = (Settings.LONGEST_STORY_SECONDS - Settings.SHORTEST_STORY_SECONDS) / LENGTH_STEP - 1,
            trackRange = Settings.SHORTEST_STORY_SECONDS.toFloat()..Settings.LONGEST_STORY_SECONDS.toFloat(),
        )
        SideEffect { slider.value = seconds.toFloat() }
        Slider(
            state = slider,
            onValueChange = {
                val chosen = (it / LENGTH_STEP).roundToInt() * LENGTH_STEP
                if (chosen != seconds) onChange(chosen)
            },
            modifier = Modifier.semantics { contentDescription = text },
        )
        Text(stringResource(R.string.setting_length_text), style = MaterialTheme.typography.bodySmall)
        if (own != null && onUseGlobal != null) {
            TextButton(onUseGlobal) { Text(stringResource(R.string.setting_use_global)) }
        }
    }
}

/** Asks before something is lost. */
@Composable
fun Confirmation(title: String, text: String, yes: String, onYes: () -> Unit, onNo: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onYes) { Text(yes) } },
        dismissButton = { TextButton(onNo) { Text(stringResource(R.string.cancel)) } },
    )
}
