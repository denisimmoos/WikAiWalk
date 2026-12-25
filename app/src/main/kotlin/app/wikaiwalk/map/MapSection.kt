package app.wikaiwalk.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.PlacedTile
import app.wikaiwalk.core.map.Point
import app.wikaiwalk.core.map.TileId
import app.wikaiwalk.core.map.tapped
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.TappedState
import app.wikaiwalk.core.search.FactsState
import app.wikaiwalk.core.search.MapsLink
import app.wikaiwalk.core.search.WebLink
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.search.Bubbles
import app.wikaiwalk.search.Summary
import app.wikaiwalk.settings.Page
import app.wikaiwalk.wiki.whereabouts
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.delay

/** The map with the own position and the places. A tap on a symbol selects its place in the [model]. */
@Composable
fun MapSection(model: MapViewModel, onOpenLicence: () -> Unit, modifier: Modifier) {
    val density = LocalDensity.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    val screen = with(density) { MapScreen(size.width.toDouble(), size.height.toDouble(), TILE.toPx().toDouble()) }
    Box(modifier.clipToBounds().background(MaterialTheme.colorScheme.surfaceVariant).onSizeChanged { size = it }) {
        val view = model.view
        if (view == null) {
            Text(stringResource(R.string.map_waiting), Modifier.align(Alignment.Center).padding(16.dp))
            return@Box
        }
        SideEffect { model.screen = screen }
        Drawing(model, view, screen)
        Column(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalAlignment = Alignment.End) {
            val closer = stringResource(R.string.map_closer)
            val further = stringResource(R.string.map_further)
            FilledTonalButton({ model.zoom { zoomed(2.0, screen) } }, Modifier.semantics { contentDescription = closer }) { Text("+") }
            FilledTonalButton({ model.zoom { zoomed(0.5, screen) } }, Modifier.semantics { contentDescription = further }) { Text("−") }
        }
        val colors = SegmentedButtonDefaults.colors(inactiveContainerColor = MaterialTheme.colorScheme.surface)
        SingleChoiceSegmentedButtonRow(Modifier.align(Alignment.TopStart).padding(8.dp).width(240.dp)) {
            // The labels must fit next to the buttons for the zoom, so there is no check mark.
            SegmentedButton(model.isFollowing, model::follow, SegmentedButtonDefaults.itemShape(0, 2), colors = colors, icon = {}) {
                Text(stringResource(R.string.map_follow))
            }
            SegmentedButton(!model.isFollowing, model::look, SegmentedButtonDefaults.itemShape(1, 2), colors = colors, icon = {}) {
                Text(stringResource(R.string.map_look))
            }
        }
        // The licence wants this to be always visible on the map.
        Text(
            stringResource(R.string.map_licence),
            Modifier
                .align(Alignment.BottomEnd)
                .background(MaterialTheme.colorScheme.surface)
                .clickable(onClick = onOpenLicence)
                .padding(4.dp),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun Drawing(model: MapViewModel, view: MapView, screen: MapScreen) {
    val pictures = remember { mutableStateMapOf<TileId, ImageBitmap>() }
    val tiles = view.tiles(screen)
    for (tile in tiles) {
        key(tile.id) {
            // Ends when the tile leaves the screen, so nothing is loaded that nobody sees.
            LaunchedEffect(tile.id) {
                try {
                    while (true) {
                        val picture = model.load(tile.id)
                        if (picture != null) pictures[tile.id] = picture
                        delay(if (picture == null) TRY_AGAIN_MILLIS else Long.MAX_VALUE)
                    }
                } finally {
                    pictures.remove(tile.id)
                }
            }
        }
    }

    val heard by model.heard.collectAsStateWithLifecycle()
    val now by rememberUpdatedState(screen)
    val reach = with(LocalDensity.current) { REACH.toPx().toDouble() }
    val nameReach = with(LocalDensity.current) { NAME_REACH.toPx().toDouble() }
    val chosen = model.card?.place?.article?.key
    val description = stringResource(R.string.map_description, model.places.size)
    Canvas(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = description }
            .pointerInput(model) {
                detectTransformGestures { centre, pan, zoom, _ ->
                    model.move {
                        zoomed(zoom.toDouble(), Point(centre.x.toDouble(), centre.y.toDouble()), now)
                            .moved(pan.x.toDouble(), pan.y.toDouble(), now)
                    }
                }
            }
            .pointerInput(model) {
                detectTapGestures(
                    onDoubleTap = { at -> model.move { zoomed(2.0, Point(at.x.toDouble(), at.y.toDouble()), now) } },
                    onTap = { at ->
                        val shown = model.view ?: return@detectTapGestures
                        val symbols = model.places.map {
                            val tip = shown.onScreen(it.article.latitude, it.article.longitude, now)
                            it.article.key to tip.copy(y = tip.y - HEAD_HEIGHT * SIGHT_RADIUS.toPx())
                        }
                        val key = tapped(symbols, Point(at.x.toDouble(), at.y.toDouble()), reach, model.card?.place?.article?.key)
                        val place = model.places.firstOrNull { it.article.key == key }
                        if (place != null) model.select(place) else {
                            val tap = Point(at.x.toDouble(), at.y.toDouble())
                            val seen = shown.tiles(now).mapNotNull { tile -> (pictures[tile.id] ?: model.picture(tile.id))?.let { tile to it } }
                            model.tapAt(tap, nameReach, now, TapPicture(seen, tap))
                        }
                    },
                )
            },
    ) {
        for (tile in tiles) drawTile(tile, pictures[tile.id], model::picture)
        // The chosen one comes last, on top of the others.
        val pins = model.places + listOfNotNull(model.card?.place?.takeIf { it.article.key !in model.places.map { place -> place.article.key } })
        for (place in pins.sortedBy { it.article.key == chosen }) {
            val key = place.article.key
            val at = view.onScreen(place.article.latitude, place.article.longitude, screen).offset()
            // Heard places are hollow, so that the difference isn't only a colour.
            drawPin(at, if (key == chosen) CHOSEN_RADIUS.toPx() else SIGHT_RADIUS.toPx(), SIGHT_COLOR, isHollow = key in heard)
        }
        // The own position is always on top.
        model.position?.let {
            val at = view.onScreen(it.latitude, it.longitude, screen).offset()
            drawCircle(OWN_COLOR, view.pixels(it.accuracyMeters, it.latitude, screen).toFloat(), at, alpha = 0.15f)
            drawPin(at, OWN_RADIUS.toPx(), OWN_COLOR, isHollow = false)
        }
    }
}

/** A pin whose tip stands on the place at [tip]. [radius] is that of its round head. */
internal fun DrawScope.drawPin(tip: Offset, radius: Float, color: Color, isHollow: Boolean) {
    val head = Offset(tip.x, tip.y - HEAD_HEIGHT * radius)
    // Where a straight line from the tip touches the head, as an angle from straight down.
    val angle = Math.toDegrees(acos(1.0 / HEAD_HEIGHT)).toFloat()
    val pin = Path().apply {
        moveTo(tip.x, tip.y)
        arcTo(Rect(head, radius), 90 + angle, 360 - 2 * angle, forceMoveTo = false)
        close()
    }
    drawPath(pin, Color.White, style = Stroke(4.dp.toPx(), join = StrokeJoin.Round))
    drawPath(pin, color)
    drawCircle(Color.White, radius * if (isHollow) 0.75f else 0.35f, head)
}

private fun Point.offset() = Offset(x.toFloat(), y.toFloat())

/** Until its own picture is there, a tile shows a part of a coarser one, if there is one. */
private fun DrawScope.drawTile(tile: PlacedTile, own: ImageBitmap?, saved: (TileId) -> ImageBitmap?) {
    var id = tile.id
    var picture = own ?: saved(id)
    var parts = 1
    while (picture == null && parts < 8) {
        id = id.parent ?: return
        parts *= 2
        picture = saved(id)
    }
    val image = picture ?: return
    val part = IntSize((image.width / parts).coerceAtLeast(1), (image.height / parts).coerceAtLeast(1))
    val left = floor(tile.left).toInt()
    val top = floor(tile.top).toInt()
    drawImage(
        image,
        srcOffset = IntOffset(tile.id.x % parts * part.width, tile.id.y % parts * part.height),
        srcSize = part,
        dstOffset = IntOffset(left, top),
        dstSize = IntSize(ceil(tile.left + tile.size).toInt() - left, ceil(tile.top + tile.size).toInt() - top),
    )
}

/** What a tap on the map has found where there is no pin. */
@Composable
fun TappedSection(state: TappedState, onChoose: (Place) -> Unit, onOpenMaps: (MapsLink) -> Unit, onOpenSettings: () -> Unit, onClose: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(state.point.name ?: stringResource(R.string.tapped_title), style = MaterialTheme.typography.titleMedium)
        when (state) {
            is TappedState.Asking -> Text(stringResource(R.string.tapped_asking))
            is TappedState.TooFar -> Text(stringResource(R.string.tapped_too_far))
            is TappedState.Nothing -> Text(stringResource(R.string.tapped_nothing))
            is TappedState.Found -> for (place in state.places) {
                OutlinedButton({ onChoose(place) }, Modifier.fillMaxWidth()) {
                    Text(listOfNotNull(place.article.title, place.sight?.kind).joinToString(" · "))
                }
            }
            is TappedState.Failed -> if (state.problem == AiProblem.NoKey) {
                Text(stringResource(R.string.tapped_no_key))
                TextButton(onOpenSettings) { Text(stringResource(R.string.hours_add_key)) }
            } else {
                Text(stringResource(R.string.tapped_failed) + " " + problemText(state.problem, state.detail, AiService.Geoapify))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // It works at once, also when nobody knows what is there.
            Button({ onOpenMaps(MapsLink.of(state.point.latitude, state.point.longitude, state.point.name)) }) {
                Text(stringResource(R.string.link_google_maps))
            }
            OutlinedButton(onClose) { Text(stringResource(R.string.map_close)) }
        }
    }
}

/** The place that was tapped on the map. */
@Composable
fun PlaceCardSection(
    state: CardState,
    /** With the distance of now. */
    place: Place,
    /** Null when nothing was searched. */
    facts: FactsState?,
    link: WebLink,
    onListen: (Article) -> Unit,
    onAskGuide: () -> Unit,
    onOpenArticle: (Article) -> Unit,
    onOpenLink: (String) -> Unit,
    onOpenMaps: () -> Unit,
    /** Null when the internet search is on. */
    onSwitchOnSearch: (() -> Unit)?,
    onOpenSettings: (Page) -> Unit,
    onClose: () -> Unit,
) {
    val article = place.article
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(article.title, style = MaterialTheme.typography.titleMedium)
        Text(whereabouts(place))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // A place without an article has a story only when the internet search has found something.
            if (!state.isTappedPoint || (facts as? FactsState.Found)?.facts?.summary != null) {
                Button({ onListen(article) }) { Text(stringResource(R.string.listen)) }
            }
            // Without a Wikipedia article, the AI looks for more. It costs something, so only a tap asks.
            if (article.facts != null) Button(onAskGuide) { Text(stringResource(R.string.guide_ask)) }
            OutlinedButton({ onOpenArticle(article) }) { Text(stringResource(R.string.read)) }
            OutlinedButton({ onOpenLink(link.url) }) {
                Text(stringResource(if (link.isWebsite) R.string.link_website else R.string.link_search))
            }
            // Google knows hours, photos and reviews of restaurants and shops.
            if (state.isTappedPoint) {
                Button(onOpenMaps) { Text(stringResource(R.string.link_google_maps)) }
            } else {
                OutlinedButton(onOpenMaps) { Text(stringResource(R.string.link_google_maps)) }
            }
            OutlinedButton(onClose) { Text(stringResource(R.string.map_close)) }
        }
        if (state.isTappedPoint) Summary(facts, onSwitchOnSearch)
        // Below the buttons, so that bubbles that come later move none of them.
        Bubbles(article.key, state.hours, facts, onOpenSettings)
        val card = state.card
        when {
            state.isFailed -> Text(stringResource(R.string.map_no_card))
            card == null -> Text(stringResource(R.string.nearby_searching))
            else -> {
                state.image?.let {
                    Image(it, article.title, Modifier.fillMaxWidth().heightIn(max = 220.dp), contentScale = ContentScale.Fit)
                    val source = listOfNotNull(card.author, card.licence).joinToString()
                    Text(stringResource(R.string.map_image_source, source), style = MaterialTheme.typography.bodySmall)
                }
                Text(card.introduction ?: stringResource(R.string.map_no_card))
            }
        }
        if (state.isTappedPoint) Text(stringResource(R.string.tapped_source), style = MaterialTheme.typography.bodySmall)
        if (state.isWithoutImage && !state.isTappedPoint) {
            Text(
                stringResource(R.string.map_no_image),
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(24.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

private val TILE = 256.dp

// Denis's choice: red for the own position, blue for the sights.
private val OWN_COLOR = Color(0xFFD32F2F)
internal val SIGHT_COLOR = Color(0xFF1565C0)
private val OWN_RADIUS = 14.dp
private val SIGHT_RADIUS = 11.dp
private val CHOSEN_RADIUS = 19.dp

/** How far the middle of the head is above the tip, in radiuses. */
private const val HEAD_HEIGHT = 1.7f

/** A finger is not exact, so a tap next to a pin counts too. */
private val REACH = 30.dp

/** From the symbol of a restaurant to the end of its name. */
private val NAME_REACH = 56.dp
private const val TRY_AGAIN_MILLIS = 15_000L
