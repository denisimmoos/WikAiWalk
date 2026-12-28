package app.wikaiwalk.map

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.settings.SubScreen
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.Tick
import app.wikaiwalk.ui.momentText
import app.wikaiwalk.wiki.PlaceItem
import kotlin.math.roundToInt

class HeardActions(
    val onRemove: (List<YourPlace>) -> Unit,
    /** The user wants to remove several, and may have held one. */
    val onSelect: (YourPlace?) -> Unit,
    val onUndo: () -> Unit,
    /** The time for an undo is over. */
    val onUndoGone: () -> Unit,
)

/** The heard places. A swipe to the left removes one, and holding one selects several. */
@Composable
fun HeardPlacesList(
    places: List<YourPlace>,
    placeOf: (YourPlace) -> Place,
    thumbnail: suspend (Article) -> ImageBitmap?,
    onOpen: (YourPlace) -> Unit,
    actions: HeardActions,
    star: @Composable (YourPlace) -> Unit,
) = Column {
    val open = stringResource(R.string.nearby_open)
    val select = stringResource(R.string.photos_select)
    val remove = stringResource(R.string.heard_remove)
    Hint(stringResource(R.string.heard_hint), select) { actions.onSelect(null) }
    for (row in places) key(row.article.key) {
        SwipeToRemove({ actions.onRemove(listOf(row)) }) {
            PlaceItem(
                placeOf(row), {}, thumbnail,
                note = row.heardAtMillis?.let { momentText(it) },
                imageSize = IMAGE_SIZE,
                // Nobody can swipe with TalkBack.
                modifier = Modifier.semantics {
                    customActions = listOf(CustomAccessibilityAction(remove) {
                        actions.onRemove(listOf(row))
                        true
                    })
                },
                tap = Modifier.combinedClickable(onClickLabel = open, role = Role.Button, onLongClickLabel = select, onLongClick = { actions.onSelect(row) }) { onOpen(row) },
            ) { star(row) }
        }
    }
}

class SelectHeardActions(val onTick: (YourPlace) -> Unit, val onTickAll: () -> Unit, val onRemove: (List<YourPlace>) -> Unit, val onClose: () -> Unit)

/** The same places with ticks, to remove several at once. */
@Composable
fun SelectHeardScreen(
    places: List<YourPlace>,
    chosen: Set<String>,
    placeOf: (YourPlace) -> Place,
    thumbnail: suspend (Article) -> ImageBitmap?,
    actions: SelectHeardActions,
) {
    val wanted = places.filter { it.article.key in chosen }
    // The place that was held stays in sight.
    val held = remember { chosen.singleOrNull() }
    SubScreen(
        if (wanted.isEmpty()) stringResource(R.string.heard_select_title) else pluralStringResource(R.plurals.places, wanted.size, wanted.size),
        actions.onClose,
        icon = null,
        footer = {
            BigButton(
                if (wanted.isEmpty()) stringResource(R.string.heard_remove_short) else pluralStringResource(R.plurals.heard_remove, wanted.size, wanted.size),
                { actions.onRemove(wanted) },
                Modifier.fillMaxWidth(), Brand.Red, enabled = wanted.isNotEmpty(), icon = R.drawable.ic_delete,
            )
        },
    ) {
        Column {
            Hint(
                stringResource(R.string.heard_select_text),
                stringResource(if (wanted.size == places.size) R.string.photos_select_none else R.string.photos_select_all),
                actions.onTickAll,
            )
            for (row in places) key(row.article.key) {
                val isChosen = row.article.key in chosen
                val sight = remember { BringIntoViewRequester() }
                if (row.article.key == held) LaunchedEffect(Unit) { sight.bringIntoView() }
                Box(Modifier.bringIntoViewRequester(sight).toTheEdges().background(if (isChosen) Brand.BlueSoft else Color.White).padding(horizontal = SIDE, vertical = GAP)) {
                    PlaceItem(
                        placeOf(row), {}, thumbnail,
                        note = row.heardAtMillis?.let { momentText(it) },
                        imageSize = IMAGE_SIZE,
                        tap = Modifier.toggleable(isChosen, role = Role.Checkbox) { actions.onTick(row) },
                    ) { Tick(isChosen, Modifier.padding(10.dp), Color.White, Brand.FieldBorder) }
                }
            }
        }
    }
}

/** What to do here, and a button beside it. */
@Composable
private fun Hint(text: String, button: String, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        SmallText(text, Modifier.weight(1f))
        TextButton(onClick) { Text(button) }
    }

/** A short swipe springs back, however fast it is. */
@Composable
private fun SwipeToRemove(onRemove: () -> Unit, content: @Composable () -> Unit) {
    var width by remember { mutableIntStateOf(0) }
    var moved by remember { mutableFloatStateOf(0f) }
    /** From 1 to 0 when it goes away. */
    var height by remember { mutableFloatStateOf(1f) }
    var isGoing by remember { mutableStateOf(false) }
    Box(
        Modifier.toTheEdges().layout { measurable, constraints ->
            val row = measurable.measure(constraints)
            layout(row.width, (row.height * height).roundToInt()) { row.place(0, 0) }
        }.clipToBounds().onSizeChanged { width = it.width }.draggable(
            rememberDraggableState { moved = (moved + it).coerceIn(-width.toFloat(), 0f) },
            Orientation.Horizontal,
            enabled = !isGoing,
            onDragStopped = {
                isGoing = -moved > width * FAR_ENOUGH
                animate(moved, if (isGoing) -width.toFloat() else 0f) { value, _ -> moved = value }
                if (isGoing) {
                    animate(1f, 0f) { value, _ -> height = value }
                    onRemove()
                }
            },
        ),
    ) {
        if (moved < 0) Row(
            Modifier.matchParentSize().background(Brand.Red).padding(horizontal = SIDE).clearAndSetSemantics {},
            Arrangement.spacedBy(10.dp, Alignment.End),
            Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.heard_remove_short), color = Color.White, style = MaterialTheme.typography.titleSmall)
            Icon(painterResource(R.drawable.ic_delete), contentDescription = null, Modifier.size(24.dp), tint = Color.White)
        }
        Box(Modifier.graphicsLayer { translationX = moved }.background(Color.White).padding(horizontal = SIDE, vertical = GAP)) { content() }
    }
}

/** Over the margins of the [SubScreen]. */
private fun Modifier.toTheEdges() = layout { measurable, constraints ->
    val side = SIDE.roundToPx()
    val row = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + 2 * side, maxWidth = constraints.maxWidth + 2 * side))
    layout(constraints.maxWidth, row.height) { row.place(-side, 0) }
}

private val SIDE = 20.dp
private val GAP = 6.dp
private val IMAGE_SIZE = DpSize(76.dp, 56.dp)

/** This part of the width. */
private const val FAR_ENOUGH = 0.4f
