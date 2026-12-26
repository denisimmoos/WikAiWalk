package app.wikaiwalk.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import app.wikaiwalk.core.ai.Ages
import app.wikaiwalk.core.ai.GroupSize
import app.wikaiwalk.ui.SmallText
import kotlin.math.roundToInt

@StringRes
fun nameOf(ages: Ages): Int = when (ages) {
    Ages.Kids -> R.string.ages_kids
    Ages.Teens -> R.string.ages_teens
    Ages.YoungAdults -> R.string.ages_young
    Ages.Adults -> R.string.ages_adults
    Ages.Seniors -> R.string.ages_seniors
    Ages.Mixed -> R.string.ages_mixed
}

@StringRes
fun nameOf(size: GroupSize): Int = when (size) {
    GroupSize.One -> R.string.group_one
    GroupSize.Two -> R.string.group_two
    GroupSize.Group -> R.string.group_more
}

private val SLIDER_AGES = Ages.entries - Ages.Mixed

/** [own] is null when the global value counts. [onUseGlobal] is only there for a profile. */
@Composable
fun AgesSetting(own: Ages?, global: Ages = Ages.Adults, onChange: (Ages) -> Unit, onUseGlobal: (() -> Unit)? = null) {
    val ages = own ?: global
    val isMixed = ages == Ages.Mixed
    // Where the slider goes back to after "Mixed ages".
    var before by rememberSaveable { mutableStateOf(if (isMixed) Ages.Adults else ages) }
    if (!isMixed) before = ages
    Column {
        Steps(stringResource(R.string.ages_title), SLIDER_AGES.map { stringResource(nameOf(it)) }, SLIDER_AGES.indexOf(before), isEnabled = !isMixed) {
            onChange(SLIDER_AGES[it])
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(isMixed, role = Role.Switch) { onChange(if (it) Ages.Mixed else before) },
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.ages_mixed), Modifier.weight(1f))
            Switch(isMixed, onCheckedChange = null)
        }
        SmallText(stringResource(R.string.ages_text))
        UseGlobal(own, onUseGlobal)
    }
}

@Composable
fun GroupSizeSetting(own: GroupSize?, global: GroupSize = GroupSize.One, onChange: (GroupSize) -> Unit, onUseGlobal: (() -> Unit)? = null) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Steps(stringResource(R.string.group_title), GroupSize.entries.map { stringResource(nameOf(it)) }, (own ?: global).ordinal) { onChange(GroupSize.entries[it]) }
    SmallText(stringResource(R.string.group_text))
    UseGlobal(own, onUseGlobal)
}

@Composable
private fun UseGlobal(own: Any?, onUseGlobal: (() -> Unit)?) {
    if (own != null && onUseGlobal != null) TextButton(onUseGlobal) { Text(stringResource(R.string.setting_use_global)) }
}

/** A slider with one step for each of the [names]. They stand below it. */
@Composable
private fun Steps(title: String, names: List<String>, chosen: Int, isEnabled: Boolean = true, onChoose: (Int) -> Unit) = Column {
    // The saved value counts, so the slider always follows it.
    val slider = rememberSliderState(value = chosen.toFloat(), steps = names.size - 2, trackRange = 0f..names.lastIndex.toFloat())
    SideEffect { slider.value = chosen.toFloat() }
    Slider(
        state = slider,
        onValueChange = {
            val step = it.roundToInt()
            if (step != chosen) onChoose(step)
        },
        enabled = isEnabled,
        modifier = Modifier.semantics { contentDescription = "$title ${names[chosen]}" },
    )
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        for (name in names) SmallText(name)
    }
}
