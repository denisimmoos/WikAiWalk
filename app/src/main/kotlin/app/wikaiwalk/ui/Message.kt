package app.wikaiwalk.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.wikaiwalk.R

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
fun Confirmation(title: String, text: String, yes: String, onYes: () -> Unit, onNo: () -> Unit) = Dialog(
    onNo,
    DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
) {
    Box(
        Modifier.fillMaxSize().background(Brand.Shade)
            // A tap next to the sheet means no. TalkBack has the button for it.
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onNo)
            .statusBarsPadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(Modifier.widthIn(max = 560.dp).clickable(remember { MutableInteractionSource() }, indication = null) {}) {
            Image(
                painterResource(GuideFace.Calm.picture),
                contentDescription = null,
                Modifier.weight(1f, fill = false).padding(start = 22.dp).offset(y = 4.dp).size(170.dp),
            )
            Surface(shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = Color.White) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 20.dp),
                    Arrangement.spacedBy(10.dp),
                ) {
                    Text(title, style = MaterialTheme.typography.headlineSmall)
                    Text(text, color = Brand.SecondText)
                    BigButton(yes, onYes, Modifier.fillMaxWidth().padding(top = 6.dp), color = Brand.Red)
                    BigButton(stringResource(R.string.cancel), onNo, Modifier.fillMaxWidth(), color = Brand.Bubble, textColor = Brand.Navy)
                }
            }
        }
    }
}
