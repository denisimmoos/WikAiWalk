package app.wikaiwalk.map

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import app.wikaiwalk.R
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.ui.Brand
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
 * The names stand in a corner of a map for five seconds. Then only a small "i" stays, which opens a card with the
 * links. The guidelines of OpenStreetMap allow exactly this: https://osmfoundation.org/wiki/Attribution
 */
@Composable
fun CreditsButton(
    credits: MapCredits,
    /** They were on the map for long enough before. */
    wereSeen: Boolean,
    onSeen: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    FoldAfterAWhile(credits, wereSeen, onSeen)
    Box(modifier) {
        Row {
            if (!wereSeen) CreditsLine(credits, Modifier.weight(1f, fill = false).padding(top = 9.dp)) { isOpen = true }
            Box(
                Modifier.size(CREDITS_WIDTH, CREDITS_HEIGHT).clickable(interactionSource = null, indication = null, role = Role.Button) { isOpen = true },
                Alignment.Center,
            ) { InfoSign(stringResource(R.string.map_credits), 22.dp) }
        }
        // A tap beside it closes it.
        if (isOpen) Popup(Alignment.TopEnd, onDismissRequest = { isOpen = false }, properties = PopupProperties(focusable = true)) {
            CreditsCard(credits) { page ->
                isOpen = false
                onOpen(page)
            }
        }
    }
}

/**
 * The same for the lower left corner of the big map, as small as the [name] of the profile behind it. The names of the
 * makers stand in its place, until the user [moves][untilMoved] the map. The card lies to the right of the buttons
 * above it, and [cardBottom] above the edge, so that it covers none.
 */
@Composable
fun CornerCredits(
    credits: MapCredits,
    wereSeen: Boolean,
    onSeen: () -> Unit,
    onOpen: (String) -> Unit,
    lineWidth: Dp,
    cardBottom: Dp,
    /** Something else hides the map, so the five seconds have not begun. */
    isCovered: Boolean,
    untilMoved: suspend () -> Unit,
    name: @Composable () -> Unit,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    FoldAfterAWhile(credits, wereSeen, onSeen, isCovered, untilMoved)
    Box {
        Row(Modifier.padding(start = CORNER_START, top = 4.dp, bottom = 6.dp), Arrangement.spacedBy(CORNER_SPACE), Alignment.CenterVertically) {
            InfoSign(null, CORNER_SIGN)
            if (wereSeen) name() else CreditsLine(credits, Modifier.widthIn(max = lineWidth)) { isOpen = true }
        }
        // The sign is smaller than a finger, so the space around it counts too.
        val label = stringResource(R.string.map_credits)
        Box(Modifier.matchParentSize()) {
            Box(
                Modifier.fillMaxHeight().width(48.dp).clickable(interactionSource = null, indication = null, role = Role.Button) { isOpen = true }
                    .semantics { contentDescription = label },
            )
        }
        if (isOpen) {
            val at = with(LocalDensity.current) { IntOffset((CARD_START - CARD_SPACE).roundToPx(), (CARD_SPACE - cardBottom).roundToPx()) }
            Popup(Alignment.BottomStart, at, onDismissRequest = { isOpen = false }, properties = PopupProperties(focusable = true)) {
                CreditsCard(credits) { page ->
                isOpen = false
                onOpen(page)
            }
            }
        }
    }
}

@Composable
private fun FoldAfterAWhile(credits: MapCredits, wereSeen: Boolean, onSeen: () -> Unit, isCovered: Boolean = false, untilMoved: suspend () -> Unit = { awaitCancellation() }) =
    LaunchedEffect(credits, wereSeen, isCovered) {
        if (wereSeen || isCovered) return@LaunchedEffect
        withTimeoutOrNull(SEEN_MILLIS) { untilMoved() }
        onSeen()
    }

@Composable
private fun CreditsLine(credits: MapCredits, modifier: Modifier, onClick: () -> Unit) = Text(
    credits.line,
    modifier.clip(RoundedCornerShape(11.dp)).background(Color.White.copy(alpha = 0.9f)).clickable(onClick = onClick).padding(horizontal = 7.dp, vertical = 2.dp),
    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal),
)

@Composable
private fun InfoSign(label: String?, size: Dp) = Icon(
    painterResource(R.drawable.ic_info),
    label,
    Modifier.softShadow(3.dp).size(size).background(Color.White, CircleShape).padding(size * 0.22f),
    tint = Brand.Navy,
)

@Composable
private fun CreditsCard(credits: MapCredits, onOpen: (String) -> Unit) {
    val title = stringResource(R.string.map_credits)
    Surface(Modifier.padding(CARD_SPACE).widthIn(max = 300.dp).semantics { paneTitle = title }, MaterialTheme.shapes.large, Color.White, shadowElevation = 8.dp) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
            for ((name, page) in credits.parts) Box(Modifier.heightIn(min = 40.dp).clickable(role = Role.Button) { onOpen(page) }, Alignment.CenterStart) {
                Text(name, color = Brand.BlueText, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/** What stands to the left of the profile's name. */
val CORNER_START = 12.dp
private val CORNER_SIGN = 18.dp
private val CORNER_SPACE = 4.dp
val CORNER_WIDTH = CORNER_SIGN + CORNER_SPACE

/** To the right of + and −. */
private val CARD_START = 64.dp
private val CARD_SPACE = 8.dp

private val CREDITS_WIDTH = 52.dp
private val CREDITS_HEIGHT = 40.dp
private const val SEEN_MILLIS = 5_000L
