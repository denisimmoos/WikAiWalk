package app.wikaiwalk.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.settings.namesOfLanguage
import app.wikaiwalk.core.wiki.languageOfWiki
import app.wikaiwalk.core.wiki.offeredLanguages
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Pill
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.cancel

// Binary fractions, so that adding steps stays exact.
const val SPEED_STEP = 0.125f
const val SLOWEST = Settings.SLOWEST_SPEED
const val FASTEST = Settings.FASTEST_SPEED
private const val LENGTH_STEP = 15

fun languageName(code: String): String = Locale.forLanguageTag(languageOfWiki(code)).displayLanguage

/** A line of the settings. [own] is null when the value comes from elsewhere. [elsewhere] then says which one, in words. */
@Composable
fun LanguageRow(own: String?, elsewhere: String, onChange: (String?) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    HorizontalDivider()
    ValueLine(stringResource(R.string.row_language), own?.let(::languageName) ?: elsewhere, Modifier.clickable(role = Role.Button) { isOpen = true })
    if (isOpen) LanguageDialog(own, elsewhere, onChange) { isOpen = false }
}

/** The same in the form of a text field. */
@Composable
fun LanguageField(
    own: String?,
    elsewhere: String,
    onChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.row_language),
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    ChoiceField(label, own?.let(::languageName) ?: elsewhere, modifier) { isOpen = true }
    if (isOpen) LanguageDialog(own, elsewhere, onChange) { isOpen = false }
}

/** Looks like a text field, and opens a list. */
@Composable
internal fun ChoiceField(label: String, text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Column(modifier, Arrangement.spacedBy(6.dp)) {
    Text(label, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleSmall)
    Surface(
        onClick,
        Modifier.fillMaxWidth().semantics { contentDescription = label },
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, Brand.FieldBorder),
    ) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f))
            Icon(painterResource(R.drawable.ic_open_topic), contentDescription = null, Modifier.size(20.dp), tint = Brand.Navy)
        }
    }
}

@Composable
fun LanguageDialog(own: String?, elsewhere: String?, onChange: (String?) -> Unit, offered: List<String> = offeredLanguages, onClose: () -> Unit) {
    fun choose(language: String?) {
        onClose()
        onChange(language)
    }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.setting_language_choose)) },
        text = {
            val languages = remember(offered) { offered.sortedBy(::languageName) }
            SearchList(languages, { namesOfLanguage(it) }, first = elsewhere?.let { { Choice(it, own == null) { choose(null) } } }) { language ->
                Choice(languageName(language), language == own) { choose(language) }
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
fun SwitchRow(text: String, isOn: Boolean, onSwitch: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(isOn, role = Role.Switch, onValueChange = onSwitch),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(text, Modifier.weight(1f))
    Switch(isOn, onCheckedChange = null)
}

/** The [title] has a place for the chosen minutes. */
@Composable
fun MinutesSlider(@StringRes title: Int, minutes: Int, choice: IntProgression, onChange: (Int) -> Unit) {
    NumberSlider(stringResource(title, stringResource(R.string.tour_minutes, minutes)), minutes, choice, onChange = onChange)
}

/** The [text] says what is chosen. */
@Composable
fun NumberSlider(text: String, number: Int, choice: IntProgression, isEnabled: Boolean = true, onChange: (Int) -> Unit) {
    Text(text, color = if (isEnabled) Color.Unspecified else LocalContentColor.current.copy(alpha = 0.38f))
    // The saved value counts, so the slider always follows it.
    val slider = rememberSliderState(
        value = number.toFloat(),
        steps = (choice.last - choice.first) / choice.step - 1,
        trackRange = choice.first.toFloat()..choice.last.toFloat(),
    )
    SideEffect { slider.value = number.toFloat() }
    Slider(
        state = slider,
        onValueChange = {
            val chosen = (it / choice.step).roundToInt() * choice.step
            if (chosen != number) onChange(chosen)
        },
        enabled = isEnabled,
        modifier = Modifier.semantics { contentDescription = text },
    )
}

@Composable
fun SpeedButtons(speed: Float, onSpeed: (Float) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ onSpeed(speed - SPEED_STEP) }, enabled = speed > SLOWEST) { Text(stringResource(R.string.story_slower)) }
        OutlinedButton({ onSpeed(speed + SPEED_STEP) }, enabled = speed < FASTEST) { Text(stringResource(R.string.story_faster)) }
    }
}

/** The same without a frame, for the row below a story. */
@Composable
fun SpeedPills(speed: Float, onSpeed: (Float) -> Unit) {
    Pill(stringResource(R.string.story_slower), { onSpeed(speed - SPEED_STEP) }, enabled = speed > SLOWEST)
    Pill(stringResource(R.string.story_faster), { onSpeed(speed + SPEED_STEP) }, enabled = speed < FASTEST)
}

@Composable
fun lengthText(seconds: Int): String = stringResource(R.string.row_length_value, seconds / 60, seconds % 60)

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
