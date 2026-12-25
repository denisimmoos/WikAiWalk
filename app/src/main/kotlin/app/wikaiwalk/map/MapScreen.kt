package app.wikaiwalk.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.PlacedTile
import app.wikaiwalk.core.map.Point
import app.wikaiwalk.core.map.TileId
import app.wikaiwalk.core.map.tapped
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** The map, and below or beside it what is playing ([story]) and the tapped place. */
@Composable
fun MapPage(
    model: MapViewModel,
    onListen: (Article) -> Unit,
    onOpenArticle: (Article) -> Unit,
    onOpenLicence: () -> Unit,
    onBack: () -> Unit,
    story: @Composable () -> Unit,
) {
    Scaffold { innerPadding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(innerPadding)) {
            val details: @Composable ColumnScope.() -> Unit = {
                if (model.isMapMissing) Text(stringResource(R.string.map_missing))
                story()
                model.card?.let { Card(it, onListen, onOpenArticle, model::closeCard) }
                OutlinedButton(onBack) { Text(stringResource(R.string.map_list)) }
            }
            val gap = Arrangement.spacedBy(8.dp)
            if (maxWidth > maxHeight) {
                Row {
                    Map(model, onOpenLicence, Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), gap, content = details)
                }
            } else {
                val limit = maxHeight * 0.55f
                Column {
                    Map(model, onOpenLicence, Modifier.weight(1f).fillMaxWidth())
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = limit).verticalScroll(rememberScrollState()).padding(16.dp),
                        gap,
                        content = details,
                    )
                }
            }
        }
    }
}

@Composable
private fun Map(model: MapViewModel, onOpenLicence: () -> Unit, modifier: Modifier) {
    val density = LocalDensity.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    val screen = with(density) { MapScreen(size.width.toDouble(), size.height.toDouble(), TILE.toPx().toDouble()) }
    Box(modifier.clipToBounds().background(MaterialTheme.colorScheme.surfaceVariant).onSizeChanged { size = it }) {
        val view = model.view
        if (view == null) {
            Text(stringResource(R.string.location_searching), Modifier.align(Alignment.Center))
            return@Box
        }
        Drawing(model, view, screen)
        Column(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalAlignment = Alignment.End) {
            val closer = stringResource(R.string.map_closer)
            val further = stringResource(R.string.map_further)
            FilledTonalButton({ model.zoom { zoomed(2.0, screen) } }, Modifier.semantics { contentDescription = closer }) { Text("+") }
            FilledTonalButton({ model.zoom { zoomed(0.5, screen) } }, Modifier.semantics { contentDescription = further }) { Text("−") }
            FilledTonalButton(model::toPosition) { Text(stringResource(R.string.map_position)) }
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
    val reach = with(LocalDensity.current) { 24.dp.toPx().toDouble() }
    val chosen = model.card?.place?.article?.key
    val description = stringResource(R.string.map_description, model.places.size)
    val colors = MaterialTheme.colorScheme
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
                            it.article.key to shown.onScreen(it.article.latitude, it.article.longitude, now)
                        }
                        val key = tapped(symbols, Point(at.x.toDouble(), at.y.toDouble()), reach, model.card?.place?.article?.key)
                        model.places.firstOrNull { it.article.key == key }?.let(model::select)
                    },
                )
            },
    ) {
        for (tile in tiles) drawTile(tile, pictures[tile.id], model::picture)
        model.position?.let {
            val at = view.onScreen(it.latitude, it.longitude, screen).offset()
            val accuracy = view.pixels(it.accuracyMeters, it.latitude, screen).toFloat()
            drawCircle(colors.tertiary, accuracy, at, alpha = 0.2f)
            drawCircle(Color.White, 10.dp.toPx(), at)
            drawCircle(colors.tertiary, 10.dp.toPx(), at, style = Stroke(3.dp.toPx()))
            drawCircle(colors.tertiary, 4.dp.toPx(), at)
        }
        // The chosen one comes last, on top of the others.
        for (place in model.places.sortedBy { it.article.key == chosen }) {
            val key = place.article.key
            val at = view.onScreen(place.article.latitude, place.article.longitude, screen).offset()
            val radius = (if (key == chosen) 13.dp else 9.dp).toPx()
            // Heard places are hollow, so that the difference isn't only a colour.
            drawCircle(if (key in heard) Color.White else colors.primary, radius, at)
            drawCircle(if (key in heard) colors.primary else Color.White, radius, at, style = Stroke(3.dp.toPx()))
        }
    }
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

@Composable
private fun Card(state: CardState, onListen: (Article) -> Unit, onOpenArticle: (Article) -> Unit, onClose: () -> Unit) {
    val article = state.place.article
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(article.title, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.nearby_distance, state.place.distanceMeters.roundToInt()))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ onListen(article) }) { Text(stringResource(R.string.listen)) }
            OutlinedButton({ onOpenArticle(article) }) { Text(stringResource(R.string.read)) }
            OutlinedButton(onClose) { Text(stringResource(R.string.map_close)) }
        }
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
    }
}

private val TILE = 256.dp
private const val TRY_AGAIN_MILLIS = 15_000L
