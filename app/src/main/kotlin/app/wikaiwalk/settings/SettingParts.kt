package app.wikaiwalk.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.RoundButton
import kotlin.math.min

/** A page over the map: a white bar with its name and a round button to close it, and below it what scrolls. */
@Composable
fun SubScreen(
    title: String,
    onClose: () -> Unit,
    @DrawableRes icon: Int? = R.drawable.ic_global_settings,
    color: Color = Brand.Red,
    softColor: Color = Brand.RedSoft,
    /** Doesn't scroll away. */
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Column(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding()) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Box(Modifier.size(44.dp).background(softColor, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(22.dp), tint = color)
        }
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        RoundButton(R.drawable.ic_close, stringResource(R.string.close), onClose, color = Brand.Close, iconColor = Brand.Navy)
    }
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 24.dp),
        Arrangement.spacedBy(12.dp),
        content = content,
    )
    footer?.let { Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 14.dp)) { it() } }
}

/** One topic of the settings. It opens in place. */
@Composable
fun TopicCard(
    title: String,
    text: String,
    isOpen: Boolean,
    onToggle: () -> Unit,
    /** Always there, also while the card is closed. */
    summary: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Brand.Card) {
    Column {
        Row(
            Modifier.fillMaxWidth().opens(isOpen, onToggle).padding(horizontal = 16.dp, vertical = 12.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                SmallText(text)
            }
            Chevron(isOpen)
        }
        if (summary != null) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) { summary() }
        if (isOpen) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp), content = content)
    }
}

/** Leads to a page of its own. */
@Composable
fun LinkCard(@DrawableRes icon: Int?, title: String, text: String, onClick: () -> Unit) = Surface(onClick, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Brand.Card) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (icon != null) {
            Box(Modifier.size(44.dp).background(Brand.RedSoft, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), contentDescription = null, Modifier.size(22.dp), tint = Brand.Red)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            SmallText(text)
        }
        Icon(painterResource(R.drawable.ic_open_topic), contentDescription = null, Modifier.size(20.dp).rotate(-90f), tint = Brand.Navy)
    }
}

private fun Modifier.opens(isOpen: Boolean, onToggle: () -> Unit) = composed {
    val state = stringResource(if (isOpen) R.string.state_open else R.string.state_closed)
    clickable(role = Role.Button, onClick = onToggle).semantics { stateDescription = state }
}

@Composable
private fun Chevron(isOpen: Boolean) =
    Icon(painterResource(R.drawable.ic_open_topic), contentDescription = null, Modifier.size(20.dp).rotate(if (isOpen) 180f else 0f), tint = Brand.Navy)

/** A line with the name of a setting and its value. A tap opens what changes it, right below. */
@Composable
fun SettingRow(
    title: String,
    /** Null when there is no short word for it. */
    value: String?,
    isOpen: Boolean,
    onToggle: () -> Unit,
    /** Grey for a value that a profile takes from the global settings. */
    isInherited: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val view = remember { BringIntoViewRequester() }
    // A message may have led right here.
    LaunchedEffect(isOpen) { if (isOpen) view.bringIntoView() }
    HorizontalDivider()
    Column(Modifier.bringIntoViewRequester(view)) {
        ValueLine(title, value, Modifier.opens(isOpen, onToggle), isInherited)
        if (isOpen) Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun ValueLine(title: String, value: String?, modifier: Modifier = Modifier, isInherited: Boolean = false) = Row(
    modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 6.dp),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    if (value != null) {
        Text(
            value,
            Modifier.weight(1f),
            color = if (isInherited) Brand.SecondText else Brand.BlueText,
            textAlign = TextAlign.End,
            style = if (isInherited) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleSmall,
        )
    }
}

/** A text field with its name above it. */
@Composable
fun NamedField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, minLines: Int = 1) = Column(modifier, Arrangement.spacedBy(6.dp)) {
    // The field itself says its name to people who can't see it.
    Text(label, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleSmall)
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        shape = MaterialTheme.shapes.small,
        singleLine = minLines == 1,
        minLines = minLines,
    )
}
