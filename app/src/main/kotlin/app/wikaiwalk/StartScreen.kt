package app.wikaiwalk

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.softShadow
import kotlinx.coroutines.flow.map

/** What lies on the edge between the map and the panel, and what stays at the bottom of the panel. */
class StartActions(
    /** Null while no place is chosen. */
    val buttons: (@Composable () -> Unit)? = null,
    /** Doesn't scroll away. */
    val footer: (@Composable () -> Unit)? = null,
)

/**
 * The [map] always fills the upper half, or the left one when the phone is turned. A white panel with round
 * corners lies over its edge, and its content scrolls.
 */
@Composable
fun StartScreen(
    map: @Composable (Modifier, covered: Dp) -> Unit,
    onSettings: () -> Unit,
    onProfiles: () -> Unit,
    onPlaces: () -> Unit,
    /** A short news that goes away by itself. */
    toast: String?,
    actions: StartActions,
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize().background(Color.White).imePadding()) {
    val top: @Composable BoxScope.() -> Unit = {
        Column(
            Modifier.align(Alignment.TopEnd).padding(12.dp),
            Arrangement.spacedBy(6.dp),
        ) {
            RoundButton(R.drawable.ic_global_settings, stringResource(R.string.settings_title), onSettings, color = Brand.Red, border = 3.dp, isRaised = true)
            RoundButton(R.drawable.ic_profiles, stringResource(R.string.profiles_title), onProfiles, color = Brand.Blue, border = 3.dp, isRaised = true)
            RoundButton(R.drawable.ic_star, stringResource(R.string.places_title), onPlaces, color = Brand.Yellow, iconColor = Brand.Navy, border = 3.dp, isRaised = true)
        }
    }
    val panel: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier) {
            Column(Modifier.weight(1f).verticalScroll(scroll).padding(bottom = 20.dp), Arrangement.spacedBy(12.dp), content = content)
            actions.footer?.invoke()
        }
    }
    if (maxWidth > maxHeight) {
        Row {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                map(Modifier.fillMaxSize(), 0.dp)
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    top()
                    actions.buttons?.let { Box(Modifier.align(Alignment.BottomEnd).padding(12.dp)) { it() } }
                }
            }
            panel(Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)))
        }
    } else {
        val edge = maxHeight * MAP_PART
        map(Modifier.fillMaxWidth().height(edge + OVERLAP), OVERLAP)
        Box(Modifier.fillMaxWidth().height(edge).statusBarsPadding(), content = top)
        Surface(
            Modifier.fillMaxSize().padding(top = edge),
            shape = RoundedCornerShape(topStart = OVERLAP, topEnd = OVERLAP),
            color = Color.White,
            shadowElevation = 8.dp,
        ) { panel(Modifier.navigationBarsPadding()) }
        actions.buttons?.let { Box(Modifier.align(Alignment.TopEnd).padding(top = edge - ABOVE_EDGE, end = 14.dp)) { it() } }
    }
    if (toast != null) {
        Text(
            toast,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp).softShadow()
                .background(Brand.Navy, CircleShape).padding(horizontal = 20.dp, vertical = 12.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

/** The name of a list or of a screen part, with something small at its right. */
@Composable
fun PanelTitle(title: String, note: String? = null) = Row(
    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    Text(title, Modifier.weight(1f).alignByBaseline().semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    note?.let { Text(it, Modifier.alignByBaseline(), color = Brand.SecondText, style = MaterialTheme.typography.bodySmall) }
}

/** The mockup has 400 of 844. */
private const val MAP_PART = 0.475f
private val OVERLAP = 28.dp
private val ABOVE_EDGE = 50.dp
