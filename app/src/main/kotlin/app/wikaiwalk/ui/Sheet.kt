package app.wikaiwalk.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import app.wikaiwalk.R
import kotlin.math.abs

/** Android doesn't turn the screen off by itself while this is shown. */
@Composable
fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

/** White, at the lower edge of the screen and above the keyboard. A tap next to it closes it. */
@Composable
fun BottomSheet(
    onClose: () -> Unit,
    /** Something is being made that the user waits for. Only a button ends it, no tap by mistake, and the screen stays on. */
    isBusy: Boolean = false,
    /** Stands on the edge of the sheet. */
    above: @Composable ColumnScope.() -> Unit = {},
    /** After a swipe where there is nothing more to scroll. The sheet then has a grip. */
    onSwipe: ((isUp: Boolean) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Dialog(
    onDismissRequest = { if (!isBusy) onClose() },
    // The shade below does it. On some phones, Android takes a tap at the lower edge of the sheet for one beside it.
    DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
) {
    if (isBusy) KeepScreenOn()
    val view = LocalView.current
    (view.parent as? DialogWindowProvider)?.window?.let {
        // The sheet has its own shade. Android's would lie on top of it and make it almost black.
        it.setDimAmount(0f)
        // The buttons of the phone lie on the white sheet. Android draws them white above a shade.
        WindowCompat.getInsetsController(it, view).isAppearanceLightNavigationBars = true
    }
    val close by rememberUpdatedState { if (!isBusy) onClose() }
    Box(
        Modifier.fillMaxSize().background(Brand.Shade)
            // No clickable, or TalkBack would read the whole sheet as one button. It has a button for it.
            .pointerInput(Unit) { detectTapGestures { close() } }
            .statusBarsPadding().imePadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val swipe = with(LocalDensity.current) { SWIPE.toPx() }
        val swiped by rememberUpdatedState(onSwipe)
        val swipes = remember(swipe) { Swipes(swipe) { swiped?.invoke(it) } }
        Column(Modifier.widthIn(max = 560.dp).pointerInput(Unit) { detectTapGestures {} }.then(if (onSwipe == null) Modifier else Modifier.nestedScroll(swipes))) {
            above()
            Surface(shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = Color.White) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                        .padding(start = 24.dp, end = 24.dp, top = if (onSwipe == null) 24.dp else 10.dp, bottom = 20.dp),
                    Arrangement.spacedBy(10.dp),
                ) {
                    if (onSwipe != null) Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 5.dp).background(Brand.Grip, CircleShape))
                    content()
                }
            }
        }
    }
}

/** One for each time the finger goes over the sheet, however far it goes. */
private class Swipes(private val least: Float, private val onSwipe: (isUp: Boolean) -> Unit) : NestedScrollConnection {
    private var moved = 0f
    private var isDone = false

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || isDone) return Offset.Zero
        // Scrolling back to the top is not yet a swipe.
        moved = if (consumed.y != 0f) 0f else moved + available.y
        if (abs(moved) >= least) {
            isDone = true
            onSwipe(moved < 0)
        }
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        moved = 0f
        isDone = false
        return Velocity.Zero
    }
}

private val SWIPE = 40.dp

/** With its name and a round button to close it. */
@Composable
fun TitledSheet(title: String, onClose: () -> Unit, isBusy: Boolean = false, content: @Composable ColumnScope.() -> Unit) = BottomSheet(onClose, isBusy) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        RoundButton(R.drawable.ic_close, stringResource(R.string.close), onClose, color = Brand.Close, iconColor = Brand.Navy)
    }
    content()
}

/** One thing to do in a sheet. */
@Composable
fun SheetAction(@DrawableRes icon: Int, title: String, text: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
    Arrangement.spacedBy(14.dp),
    Alignment.CenterVertically,
) {
    Surface(Modifier.size(44.dp), shape = MaterialTheme.shapes.extraLarge, color = Brand.Close) {
        Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), contentDescription = null, Modifier.size(22.dp), tint = Brand.Navy) }
    }
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        SmallText(text)
    }
}

/** What the user should know before a tap on the button below. */
@Composable
fun InfoBox(@DrawableRes icon: Int, title: String, text: String, color: Color, iconColor: Color) =
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = color) {
        Row(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp), tint = iconColor)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(text, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

/** One of a few choices, with what it means. */
@Composable
fun ChoiceCard(title: String, text: String, isChosen: Boolean, maxLines: Int = 2, /** Something else to tap. */ below: @Composable () -> Unit = {}, onChoose: () -> Unit) =
    PickCard(title, text, isChosen, Modifier.selectable(isChosen, role = Role.RadioButton, onClick = onChoose), maxLines, below) { RadioButton(selected = isChosen, onClick = null) }

/** One of several things, of which any number can be picked. */
@Composable
fun CheckCard(title: String, text: String, isPicked: Boolean, /** Something else to tap. */ below: @Composable () -> Unit = {}, onPick: (Boolean) -> Unit) =
    PickCard(title, text, isPicked, Modifier.toggleable(isPicked, role = Role.Checkbox, onValueChange = onPick), below = below) { Checkbox(checked = isPicked, onCheckedChange = null) }

@Composable
private fun PickCard(title: String, text: String, isPicked: Boolean, modifier: Modifier, maxLines: Int = 2, below: @Composable () -> Unit = {}, mark: @Composable () -> Unit) = Surface(
    Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = if (isPicked) Brand.BlueSoft else Color.White,
    contentColor = Brand.Text,
    border = if (isPicked) BorderStroke(2.dp, Brand.Blue) else BorderStroke(1.dp, Brand.Line),
) {
    Column {
        Row(modifier.fillMaxWidth().padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            mark()
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (text.isNotBlank()) Text(text, color = Brand.SecondText, maxLines = maxLines, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
        below()
    }
}
