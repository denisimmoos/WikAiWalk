package app.wikaiwalk

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.wikaiwalk.core.stepAfterDrop
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.RoundButton
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** What lies on the edge between the map and the panel, and what stays at the bottom of the panel. */
class StartActions(
    /** Takes the whole panel, and scrolls by itself. */
    val reading: (@Composable () -> Unit)? = null,
    /** In the lower right corner of the panel, above its text. */
    val floating: (@Composable () -> Unit)? = null,
    /** In the upright phone, there is room for a small one below them, on the panel. */
    val buttons: @Composable (hasRoomBelow: Boolean) -> Unit = {},
    /** Doesn't scroll away. */
    val footer: (@Composable () -> Unit)? = null,
    /** Below the round buttons at the top. */
    val below: @Composable () -> Unit = {},
)

/** The steps of the panel in the upright phone. */
enum class PanelStep { Folded, Half, Reading }

/** How the content of the panel shows itself. */
class PanelFold(
    /** Only what matters most, in one low piece. */
    val isFolded: Boolean,
    /** From 0 for folded to 1 for open. It changes with the finger, so read it only while laying out. */
    val open: () -> Float,
)

/**
 * The [map] fills the upper half, or the left one when the phone is turned. A white panel with round corners
 * lies over its edge, and its content scrolls. In the upright phone, the panel folds down to a low piece. To read
 * a place or its story, it is high, and only a strip of the map stays.
 */
@Composable
fun StartScreen(
    map: @Composable (Modifier, covered: Dp) -> Unit,
    onSettings: () -> Unit,
    onProfiles: () -> Unit,
    onPlaces: () -> Unit,
    actions: StartActions,
    step: PanelStep,
    /** Whether there is something to read in the high panel. */
    canRise: Boolean,
    onStep: (PanelStep) -> Unit,
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.(PanelFold) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize().background(Color.White).imePadding()) {
    val isFolded = step == PanelStep.Folded
    val isUpright = maxWidth <= maxHeight
    val top: @Composable BoxScope.() -> Unit = {
        // The strip of the map has no room for them.
        if (step != PanelStep.Reading || !isUpright) Column(
            Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 12.dp),
            Arrangement.spacedBy(6.dp),
            Alignment.End,
        ) {
            RoundButton(R.drawable.ic_global_settings, stringResource(R.string.settings_title), onSettings, color = Brand.Red, border = 3.dp, isRaised = true)
            RoundButton(R.drawable.ic_profiles, stringResource(R.string.profiles_title), onProfiles, color = Brand.Green, border = 3.dp, isRaised = true)
            RoundButton(R.drawable.ic_star, stringResource(R.string.places_title), onPlaces, color = Brand.Yellow, iconColor = Brand.Navy, border = 3.dp, isRaised = true)
            actions.below()
        }
    }
    @Composable
    fun Panel(modifier: Modifier, top: Dp, fold: PanelFold, onHeight: (Int) -> Unit = {}) = Column(modifier.padding(top = top)) {
        Box(Modifier.weight(1f)) {
            val reading = actions.reading
            val floating = actions.floating.takeIf { !fold.isFolded }
            if (reading != null) reading() else Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                // The last lines can be scrolled out from under the button.
                val bottom = if (fold.isFolded) 10.dp else if (floating != null) FLOATING_ROOM else 20.dp
                Column(Modifier.onSizeChanged { onHeight(it.height) }.padding(bottom = bottom), Arrangement.spacedBy(12.dp)) {
                    content(fold)
                }
            }
            if (floating != null) Box(Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 12.dp)) { floating() }
        }
        actions.footer?.invoke()
    }
    if (!isUpright) {
        Row {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                map(Modifier.fillMaxSize(), 0.dp)
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    top()
                    Box(Modifier.align(Alignment.BottomEnd).padding(12.dp)) { actions.buttons(false) }
                }
            }
            Panel(
                Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)),
                top = 10.dp,
                PanelFold(isFolded = false) { 1f },
            )
        }
    } else {
        val density = LocalDensity.current
        val whole by rememberUpdatedState(constraints.maxHeight.toFloat())
        val open = remember { Animatable(step.ordinal.toFloat()) }
        // What is folded says how high it is, so nothing is cut off with large text.
        var foldedHeight by remember { mutableFloatStateOf(with(density) { USUAL_FOLDED.toPx() }) }
        val folded = animateFloatAsState(foldedHeight)
        val half = { whole * MAP_PART }
        val lowest = { maxOf(half(), whole - folded.value) }
        // Read only while laying out, so that a moving edge doesn't build the screen again for every picture.
        val statusBar = WindowInsets.statusBars.getTop(density)
        // One round button and the way to the three on the edge still have room.
        val high = { maxOf(whole * READING_MAP_PART, statusBar + with(density) { READING_MAP_MIN.toPx() }).coerceAtMost(half()) }
        val edgeAt = { at: Float -> if (at <= 1f) lerp(lowest(), half(), at) else lerp(half(), high(), at - 1f) }
        val edge = { edgeAt(open.value) }
        LaunchedEffect(step) {
            if (isFolded) launch { scroll.animateScrollTo(0) }
            open.animateTo(step.ordinal.toFloat(), tween(FOLD_MILLIS))
        }
        map(
            Modifier.fillMaxWidth().layout { map, limits ->
                val height = (edge() + OVERLAP.toPx()).roundToInt()
                val placeable = map.measure(limits.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, height) { placeable.place(0, 0) }
            },
            OVERLAP,
        )
        Box(Modifier.fillMaxWidth().statusBarsPadding(), content = top)
        Surface(
            Modifier.fillMaxSize().layout { panel, limits ->
                val from = edge().roundToInt()
                val height = (limits.maxHeight - from).coerceAtLeast(0)
                val placeable = panel.measure(limits.copy(minHeight = height, maxHeight = height))
                layout(limits.maxWidth, limits.maxHeight) { placeable.place(0, from) }
            },
            shape = RoundedCornerShape(topStart = OVERLAP, topEnd = OVERLAP),
            color = Color.White,
            shadowElevation = 8.dp,
        ) {
            // While the finger moves it, the panel shows what is in it when it is open.
            val isLow by remember { derivedStateOf { open.value == 0f } }
            val navigation = WindowInsets.navigationBars.getBottom(density)
            Panel(Modifier.navigationBarsPadding(), GRIP_ROOM, remember(isLow) { PanelFold(isLow) { open.value.coerceAtMost(1f) } }) {
                if (isLow) foldedHeight = it + navigation + with(density) { GRIP_ROOM.toPx() }
            }
        }
        Grip(
            step,
            canRise,
            onStep,
            onDrag = { delta ->
                val at = open.value
                // Below the middle step the way is another one than above it.
                val isAbove = at > 1f || at == 1f && delta < 0
                val way = if (isAbove) half() - high() else lowest() - half()
                open.snapTo((at - delta / way.coerceAtLeast(1f)).coerceIn(0f, if (canRise) 2f else 1f))
            },
            onDrop = { velocity ->
                val edges = PanelStep.entries.take(if (canRise) 3 else 2).map { edgeAt(it.ordinal.toFloat()) }
                val to = with(density) { stepAfterDrop(step.ordinal.coerceAtMost(edges.lastIndex), edges, edge(), velocity, FAR_ENOUGH.toPx(), THROWN.toPx()) }
                if (to != step.ordinal) onStep(PanelStep.entries[to]) else open.animateTo(to.toFloat(), tween(FOLD_MILLIS))
            },
            Modifier.align(Alignment.TopCenter).offset { IntOffset(0, (edge() - 12.dp.toPx()).roundToInt()) },
        )
        Box(Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (edge() - ABOVE_EDGE.toPx()).roundToInt()) }.padding(end = 14.dp)) { actions.buttons(true) }
    }
}

/** The small bar on the edge of the panel. It can be dragged, and a tap does the same. */
@Composable
private fun Grip(step: PanelStep, canRise: Boolean, onStep: (PanelStep) -> Unit, onDrag: suspend (Float) -> Unit, onDrop: suspend (velocity: Float) -> Unit, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val label = stringResource(
        when (step) {
            PanelStep.Folded -> R.string.panel_unfold
            PanelStep.Half -> R.string.panel_fold
            PanelStep.Reading -> R.string.read_along_smaller
        },
    )
    val larger = stringResource(R.string.panel_larger)
    Box(
        modifier.size(100.dp, 44.dp)
            .draggable(
                rememberDraggableState { scope.launch { onDrag(it) } },
                Orientation.Vertical,
                onDragStopped = { onDrop(it) },
            )
            .clickable(interactionSource = null, indication = null, role = Role.Button) { onStep(if (step == PanelStep.Half) PanelStep.Folded else PanelStep.Half) }
            .semantics {
                contentDescription = label
                // For TalkBack, which can't pull it.
                if (canRise && step != PanelStep.Reading) customActions = listOf(CustomAccessibilityAction(larger) { onStep(PanelStep.Reading).let { true } })
            },
        Alignment.Center,
    ) { Box(Modifier.size(36.dp, 5.dp).background(Brand.Grip, CircleShape)) }
}

/** The name of a list or of a screen part, with something small at its right, or below it when a button stands at the [start]. */
@Composable
fun PanelTitle(title: String, note: String? = null, start: (@Composable () -> Unit)? = null) = if (start != null) Row(
    Modifier.fillMaxWidth().padding(start = 18.dp, end = 20.dp),
    Arrangement.spacedBy(8.dp),
    Alignment.CenterVertically,
) {
    start()
    Column(Modifier.weight(1f)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        note?.let { Text(it, color = Brand.SecondText, style = MaterialTheme.typography.bodySmall) }
    }
} else Row(
    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    Text(title, Modifier.weight(1f).alignByBaseline().semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    note?.let { Text(it, Modifier.alignByBaseline(), color = Brand.SecondText, style = MaterialTheme.typography.bodySmall) }
}

/** Denis wants half of the screen for the panel. */
private const val MAP_PART = 0.5f

/** While somebody reads along, for the text. */
private const val READING_MAP_PART = 0.24f
private val READING_MAP_MIN = 138.dp
private const val FOLD_MILLIS = 350
private val GRIP_ROOM = 24.dp

/** With a picture, until it is measured. */
private val USUAL_FOLDED = 154.dp

/** From here on the panel goes on by itself when the finger lets go. */
private val FAR_ENOUGH = 40.dp

/** In a second. */
private val THROWN = 600.dp
private val FLOATING_ROOM = 76.dp
private val OVERLAP = 28.dp
private val ABOVE_EDGE = 56.dp
