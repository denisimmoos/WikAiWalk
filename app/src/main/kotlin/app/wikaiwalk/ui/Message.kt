package app.wikaiwalk.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import kotlinx.coroutines.delay

data class MessageAction(val label: String, val onClick: () -> Unit)

/** How the friendly guide looks when it says something. */
enum class GuideFace(@param:DrawableRes val picture: Int) {
    Hello(R.drawable.guide_hello),
    Calm(R.drawable.guide_calm),
    Warning(R.drawable.guide_warning),
}

/** The one way to show warnings and important messages. The friendly guide says them. */
@Composable
fun Message(
    title: String,
    text: String,
    first: MessageAction? = null,
    second: MessageAction? = null,
    face: GuideFace = GuideFace.Warning,
    /** What a tap on the guide does. */
    onGuide: MessageAction? = null,
) = Surface(
    Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    shape = MaterialTheme.shapes.large,
    color = if (face == GuideFace.Warning) Brand.RedSoft else Brand.Card,
) {
    Column(Modifier.padding(14.dp), Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Image(
                painterResource(face.picture),
                contentDescription = onGuide?.label,
                if (onGuide == null) Modifier.size(56.dp) else Modifier.size(56.dp).clickable(role = Role.Button, onClick = onGuide.onClick),
            )
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (first == null && second == null) return@Column
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            first?.let { Pill(it.label, it.onClick, color = Brand.Yellow) }
            second?.let { Pill(it.label, it.onClick, color = Color.White) }
        }
    }
}

/** Asks before something is lost. The friendly guide stands on the edge of the sheet. */
@Composable
fun Confirmation(title: String, text: String, yes: String, onYes: () -> Unit, onNo: () -> Unit) = BottomSheet(
    onNo,
    above = {
        Image(
            painterResource(GuideFace.Calm.picture),
            contentDescription = null,
            Modifier.weight(1f, fill = false).padding(start = 22.dp).offset(y = 4.dp).size(170.dp),
        )
    },
) {
    Text(title, style = MaterialTheme.typography.headlineSmall)
    Text(text, color = Brand.SecondText)
    BigButton(yes, onYes, Modifier.fillMaxWidth().padding(top = 6.dp), color = Brand.Red)
    BigButton(stringResource(R.string.cancel), onNo, Modifier.fillMaxWidth(), color = Brand.Bubble, textColor = Brand.Navy)
}

/** The friendly guide opens a page. */
@Composable
fun GuideHeading(title: String, text: String? = null) = Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
    Image(painterResource(GuideFace.Hello.picture), contentDescription = null, Modifier.size(92.dp))
    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        if (text != null) SmallText(text)
    }
}

/** Says that something is gone and brings it back, for a short time. */
@Composable
fun BoxScope.UndoLine(text: String, onUndo: () -> Unit, onGone: () -> Unit) {
    // Longer for people who have told Android that they need more time.
    val millis = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(UNDO_MILLIS, containsText = true, containsControls = true) ?: UNDO_MILLIS
    LaunchedEffect(Unit) {
        delay(millis)
        onGone()
    }
    Row(
        Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(horizontal = 20.dp, vertical = 14.dp).softShadow().fillMaxWidth()
            .background(Brand.Navy, MaterialTheme.shapes.extraLarge).padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, color = Color.White, style = MaterialTheme.typography.bodyMedium)
        TextButton(onUndo) { Text(stringResource(R.string.undo), color = Brand.Yellow, style = MaterialTheme.typography.titleSmall) }
    }
}

private const val UNDO_MILLIS = 5_000L

/** With a usual font. */
private val UNDO_HEIGHT = 56.dp

/** A short news above everything, which goes away by itself. */
@Composable
fun BoxScope.ToastLine(text: String, isAboveUndo: Boolean = false) = Text(
    text,
    Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
        .padding(bottom = if (isAboveUndo) UNDO_HEIGHT * LocalDensity.current.fontScale.coerceAtLeast(1f) else 0.dp).padding(24.dp).softShadow()
        .background(Brand.Navy, CircleShape).padding(horizontal = 20.dp, vertical = 12.dp)
        .semantics { liveRegion = LiveRegionMode.Polite },
    color = Color.White,
    style = MaterialTheme.typography.titleSmall,
)
