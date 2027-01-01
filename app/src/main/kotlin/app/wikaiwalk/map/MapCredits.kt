package app.wikaiwalk.map

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import app.wikaiwalk.R
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.softShadow
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withTimeoutOrNull

/** Who has made a map: in one [line], and each with the page about it. */
enum class MapCredits(val line: String, val parts: List<Pair<String, String>>) {
    Pictures("© OpenStreetMap contributors", listOf("© OpenStreetMap contributors" to "https://www.openstreetmap.org/copyright")),
    Drawn(
        // No sign stands alone at the end of a row.
        "OpenFreeMap ©\u00A0OpenMapTiles ©\u00A0OpenStreetMap",
        listOf(
            "OpenFreeMap" to "https://openfreemap.org",
            "© OpenMapTiles" to "https://www.openmaptiles.org",
            "Data from OpenStreetMap" to "https://www.openstreetmap.org/copyright",
        ),
    ),
    ;

    companion object {
        /** Of the map that a picture shows with these [settings]. */
        fun of(settings: Settings): MapCredits = if (settings.mapLanguage == null) Pictures else Drawn
    }
}

/**
 * The names stand in a corner of the map for five seconds, or until the user [moves][untilMoved] it. Then only a small
 * "i" stays, which opens a card with the links. The guidelines of OpenStreetMap allow exactly this:
 * https://osmfoundation.org/wiki/Attribution
 */
@Composable
fun CreditsButton(
    credits: MapCredits,
    /** They were on the map for long enough before. */
    wereSeen: Boolean,
    onSeen: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Something else hides the map, so the five seconds have not begun. */
    isCovered: Boolean = false,
    untilMoved: suspend () -> Unit = { awaitCancellation() },
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(credits, wereSeen, isCovered) {
        if (wereSeen || isCovered) return@LaunchedEffect
        withTimeoutOrNull(SEEN_MILLIS) { untilMoved() }
        onSeen()
    }
    Box(modifier) {
        Row {
            if (!wereSeen) Text(
                credits.line,
                Modifier.weight(1f, fill = false).padding(top = 9.dp).clip(RoundedCornerShape(11.dp)).background(Color.White.copy(alpha = 0.9f))
                    .clickable { isOpen = true }.padding(horizontal = 9.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal),
            )
            Box(
                Modifier.size(CREDITS_WIDTH, CREDITS_HEIGHT).clickable(interactionSource = null, indication = null, role = Role.Button) { isOpen = true },
                Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_info),
                    stringResource(R.string.map_credits),
                    Modifier.softShadow(3.dp).size(22.dp).background(Color.White, CircleShape).padding(5.dp),
                    tint = Brand.Navy,
                )
            }
        }
        // It lies over the round buttons, and a tap beside it closes it.
        if (isOpen) Popup(Alignment.TopEnd, onDismissRequest = { isOpen = false }, properties = PopupProperties(focusable = true)) {
            CreditsCard(credits, onOpen) { isOpen = false }
        }
    }
}

@Composable
private fun CreditsCard(credits: MapCredits, onOpen: (String) -> Unit, onClose: () -> Unit) =
    Surface(Modifier.padding(8.dp).widthIn(max = 300.dp), MaterialTheme.shapes.large, Color.White, shadowElevation = 8.dp) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.map_credits), Modifier.weight(1f, fill = false).padding(end = 16.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                RoundButton(R.drawable.ic_close, stringResource(R.string.close), onClose, iconColor = Brand.Navy)
            }
            for ((name, page) in credits.parts) Box(Modifier.heightIn(min = 44.dp).clickable(role = Role.Button) { onOpen(page) }.padding(end = 16.dp), Alignment.CenterStart) {
                Text(name, color = Brand.BlueText, style = MaterialTheme.typography.titleSmall)
            }
        }
    }

val CREDITS_WIDTH = 52.dp
private val CREDITS_HEIGHT = 40.dp
private const val SEEN_MILLIS = 5_000L
