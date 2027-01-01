package app.wikaiwalk.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R

/** A soft one in navy, because a grey one looks dirty on white. */
fun Modifier.softShadow(height: Dp = 6.dp): Modifier =
    shadow(height, CircleShape, clip = false, ambientColor = Brand.Navy.copy(alpha = 0.5f), spotColor = Brand.Navy.copy(alpha = 0.5f))

/** What holding a button does. Nobody sees it, so it must also be reachable by a tap elsewhere. TalkBack offers it by its [label]. */
class OnHold(val label: String, val action: () -> Unit)

/** A round button that only has an icon. The [label] is for people who can't see it. */
@Composable
fun RoundButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    iconColor: Color = Color.White,
    size: Dp = 44.dp,
    border: Dp = 0.dp,
    isRaised: Boolean = false,
    onHold: OnHold? = null,
    iconSize: Dp = 22.dp,
    enabled: Boolean = true,
) = Surface(
    modifier.minimumInteractiveComponentSize().then(if (isRaised) Modifier.softShadow() else Modifier).size(size).clip(CircleShape)
        .combinedClickable(enabled, role = Role.Button, onLongClickLabel = onHold?.label, onLongClick = onHold?.action, onClick = onClick)
        .semantics { contentDescription = label },
    shape = CircleShape,
    color = color,
    border = if (border > 0.dp) BorderStroke(border, Color.White) else null,
) {
    Box(contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(iconSize), tint = iconColor)
    }
}

/** Keeps a place in "Your places". */
@Composable
fun StarButton(isStarred: Boolean, place: String, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.place_star, place)
    IconToggleButton(isStarred, onChange, modifier.size(48.dp).semantics { contentDescription = label }) {
        Icon(painterResource(if (isStarred) R.drawable.ic_star_on else R.drawable.ic_star), contentDescription = null, Modifier.size(28.dp), tint = Color.Unspecified)
    }
}

/** Shows whether something in a list is chosen. The [color] and the [border] are for what is not. */
@Composable
fun Tick(isChosen: Boolean, modifier: Modifier, color: Color, border: Color) = Box(
    modifier.size(28.dp).background(if (isChosen) Brand.Blue else color, CircleShape).border(2.dp, if (isChosen) Brand.Blue else border, CircleShape),
    contentAlignment = Alignment.Center,
) { if (isChosen) Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(18.dp), tint = Color.White) }

/** A white button with an icon that floats on the map or on a picture. */
@Composable
fun FloatingPill(
    @DrawableRes icon: Int,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    textColor: Color = Brand.Navy,
) = Surface(
    onClick,
    modifier.minimumInteractiveComponentSize().softShadow(),
    shape = CircleShape,
    color = Color.White,
) {
    Row(
        Modifier.heightIn(min = 42.dp).padding(horizontal = 13.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(18.dp), tint = textColor)
        Text(text, color = textColor, style = MaterialTheme.typography.titleSmall)
    }
}

/** A quiet small button. */
@Composable
fun Pill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = Brand.Bubble) = Surface(
    onClick,
    modifier.minimumInteractiveComponentSize(),
    enabled = enabled,
    shape = CircleShape,
    color = color,
    contentColor = if (enabled) Brand.Navy else Brand.FieldBorder,
) {
    Box(Modifier.heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.titleSmall)
    }
}

/** The one thing to do on a screen or in a question. */
@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Brand.Green,
    textColor: Color = Color.White,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
) = Surface(
    onClick,
    modifier,
    enabled = enabled,
    shape = CircleShape,
    color = if (enabled) color else Brand.Bubble,
    contentColor = if (enabled) textColor else Brand.SecondText,
) {
    Row(
        Modifier.heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 12.dp),
        Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, Modifier.size(22.dp))
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** Sources, distances and hints. */
@Composable
fun SmallText(text: String, modifier: Modifier = Modifier) =
    Text(
        text,
        text.readAloud().let { if (it == text) modifier else modifier.semantics { contentDescription = it } },
        color = Brand.SecondText, style = MaterialTheme.typography.bodySmall,
    )

/** For words that stand where nothing can grow, so they can't become as large as the rest. */
@Composable
fun LimitedFont(content: @Composable () -> Unit) = CompositionLocalProvider(
    LocalDensity provides LocalDensity.current.let { Density(it.density, it.fontScale.coerceAtMost(1.2f)) },
    content = content,
)
