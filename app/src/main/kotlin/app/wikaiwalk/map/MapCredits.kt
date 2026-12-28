package app.wikaiwalk.map

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.LimitedFont
import kotlinx.coroutines.delay

/** Who has made a map, each with the page about it. */
enum class MapCredits(val parts: List<Pair<String, String>>) {
    Pictures(listOf("© OpenStreetMap contributors" to "https://www.openstreetmap.org/copyright")),
    Drawn(
        listOf(
            "OpenFreeMap" to "https://openfreemap.org",
            "© OpenMapTiles" to "https://www.openmaptiles.org",
            "Data from OpenStreetMap" to "https://www.openstreetmap.org/copyright",
        ),
    ),
}

/**
 * The names stand on the map for five seconds. Then they fold into a small "i" in its corner, which brings them back.
 * The guidelines of OpenStreetMap allow exactly this: https://osmfoundation.org/wiki/Attribution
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
) {
    var isOpen by rememberSaveable(credits) { mutableStateOf(!wereSeen) }
    LaunchedEffect(credits, isCovered) {
        if (wereSeen || isCovered) return@LaunchedEffect
        delay(SEEN_MILLIS)
        isOpen = false
        onSeen()
    }
    val state = stringResource(if (isOpen) R.string.state_open else R.string.state_closed)
    val label = stringResource(R.string.map_credits)
    Column(modifier, Arrangement.spacedBy(2.dp)) {
        if (isOpen) LimitedFont { Names(credits, onOpen) }
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) { isOpen = !isOpen }.semantics { stateDescription = state },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_info),
                contentDescription = label,
                Modifier.size(24.dp).background(Color.White.copy(alpha = 0.8f), CircleShape).padding(3.dp),
                tint = Brand.Navy,
            )
        }
    }
}

/** Every name opens its own page. */
@Composable
private fun Names(credits: MapCredits, onOpen: (String) -> Unit) = Text(
    buildAnnotatedString {
        for ((index, part) in credits.parts.withIndex()) {
            if (index > 0) append("\n")
            withLink(LinkAnnotation.Clickable(part.second, TextLinkStyles(SpanStyle())) { onOpen(part.second) }) { append(part.first) }
        }
    },
    Modifier.clip(MaterialTheme.shapes.small).background(Color.White.copy(alpha = 0.8f)).padding(horizontal = 6.dp, vertical = 2.dp),
    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal),
)

private const val SEEN_MILLIS = 5_000L
