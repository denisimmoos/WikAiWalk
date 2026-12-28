package app.wikaiwalk.map

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withStarted
import app.wikaiwalk.R
import app.wikaiwalk.core.location.turn
import app.wikaiwalk.core.map.MapScreen
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.PlacedTile
import app.wikaiwalk.core.map.Point
import app.wikaiwalk.core.map.TileId
import app.wikaiwalk.core.map.nameAt
import app.wikaiwalk.core.map.tapped
import app.wikaiwalk.core.photo.PhotoGroup
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.photo.markers
import app.wikaiwalk.core.photo.view
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.FloatingPill
import app.wikaiwalk.ui.LimitedFont
import app.wikaiwalk.ui.softShadow
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map

/**
 * The map with the own position and the places. A tap on a symbol selects its place in the [model]. At the
 * [bottom], something else lies over it. Names are as on the signs, or in a [language].
 */
@Composable
fun MapSection(model: MapViewModel, profile: String, bottom: Dp, turnsMap: Boolean, language: String?, onTurn: () -> Unit, onOpenLicence: (String) -> Unit, modifier: Modifier) {
    val density = LocalDensity.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    val screen = with(density) { MapScreen(size.width.toDouble(), size.height.toDouble(), TILE.toPx().toDouble()) }
    Box(modifier.clipToBounds().background(Brand.Bubble).onSizeChanged { size = it }) {
        val corner = Modifier.align(Alignment.BottomStart).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
            .padding(start = 12.dp, bottom = bottom + 6.dp)
        val view = model.view
        if (view == null) {
            Text(
                stringResource(R.string.map_waiting),
                Modifier.align(Alignment.Center).padding(start = 24.dp, end = 80.dp),
                color = Brand.SecondText,
            )
            ProfileName(profile, corner)
            return@Box
        }
        // In its first moment the map has no size yet, and everything would lie in the corner.
        if (size == IntSize.Zero) return@Box
        SideEffect { model.screen = screen }
        val lifecycle = LocalLifecycleOwner.current
        LaunchedEffect(lifecycle, model) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { model.followCompass() } }
        val languageMap = language?.let { languageMap(model, it) }
        Drawing(model, view, screen, language, languageMap)
        Column(corner, Arrangement.spacedBy(4.dp)) {
            TurnButton(turnsMap, onTurn)
            ZoomButtons({ model.zoom { zoomed(2.0, screen) } }, { model.zoom { zoomed(0.5, screen) } })
            ProfileName(profile)
            // The licence wants this to be always visible on the map.
            LimitedFont {
                Licence(if (languageMap == null) USUAL_LICENCE else LANGUAGE_LICENCE, onOpenLicence, (with(density) { size.width.toDp() } - BIG_BUTTONS).coerceIn(96.dp, 150.dp))
            }
        }
        // After the other buttons, so that it lies on top where a small screen has no room for all.
        val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Top)
        if (!model.isFollowing) {
            FloatingPill(
                R.drawable.ic_back_to_me,
                stringResource(R.string.map_back_to_me),
                model::follow,
                Modifier.align(Alignment.TopStart).windowInsetsPadding(sides).padding(12.dp),
                textColor = Brand.BlueText,
            )
        }
    }
}

/** Every name in it opens its own page. */
@Composable
private fun Licence(parts: List<Pair<String, String>>, onOpen: (String) -> Unit, widest: Dp) = Text(
    buildAnnotatedString {
        for ((index, part) in parts.withIndex()) {
            if (index > 0) append("\n")
            withLink(LinkAnnotation.Clickable(part.second, TextLinkStyles(SpanStyle())) { onOpen(part.second) }) { append(part.first) }
        }
    },
    Modifier.widthIn(max = widest).clip(MaterialTheme.shapes.small).background(Color.White.copy(alpha = 0.8f)).padding(horizontal = 6.dp, vertical = 2.dp),
    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal),
)

/** Null when this phone can't draw it. */
@Composable
private fun languageMap(model: MapViewModel, language: String): DrawnMap? {
    val context = LocalContext.current
    val map = remember(model) { model.openLanguageMap(context) }
    DisposableEffect(map) {
        onDispose {
            map?.close()
            model.closeLanguageMap()
        }
    }
    if (map == null) return null
    LifecycleStartEffect(map) {
        map.start()
        onStopOrDispose { map.stop() }
    }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(map, language) {
        while (true) {
            // Nothing is asked for while the screen is off.
            lifecycle.withStarted {}
            val style = model.loadStyle(language)
            if (style != null) {
                map.show(style)
                break
            }
            delay(TRY_AGAIN_MILLIS)
        }
        model.followLanguageMap()
    }
    return map
}

/** Who guides, near the edge. The map shines through a little. */
@Composable
private fun ProfileName(profile: String, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.profile_current, profile)
    Text(
        profile,
        modifier.widthIn(max = 160.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.55f)).padding(horizontal = 6.dp, vertical = 2.dp)
            .semantics { contentDescription = description },
        color = Brand.Navy.copy(alpha = 0.8f),
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        style = MaterialTheme.typography.labelSmall,
    )
}

/** Shows what is at the top of the map: an arrow for the user's direction, or an N for north. */
@Composable
private fun TurnButton(turnsMap: Boolean, onClick: () -> Unit) {
    val state = stringResource(if (turnsMap) R.string.map_turns else R.string.map_north)
    val label = stringResource(R.string.map_top)
    Surface(
        Modifier.softShadow(4.dp).size(44.dp).clip(CircleShape).clickable(onClick = onClick).clearAndSetSemantics {
            contentDescription = label
            stateDescription = state
            role = Role.Button
            onClick { onClick(); true }
        },
        shape = CircleShape,
        color = Color.White,
    ) {
        Icon(painterResource(if (turnsMap) R.drawable.ic_map_turns else R.drawable.ic_map_north), null, Modifier.padding(10.dp), tint = Color.Unspecified)
    }
}

/** For everyone who can't move two fingers on the map. */
@Composable
private fun ZoomButtons(onCloser: () -> Unit, onFurther: () -> Unit) {
    @Composable
    fun button(sign: String, label: String, onClick: () -> Unit) = Box(
        Modifier.size(44.dp).clickable(onClick = onClick).clearAndSetSemantics {
            contentDescription = label
            role = Role.Button
            onClick { onClick(); true }
        },
        contentAlignment = Alignment.Center,
    ) { Text(sign, color = Brand.Navy, style = MaterialTheme.typography.headlineSmall) }
    Surface(Modifier.softShadow(4.dp), shape = CircleShape, color = Color.White) {
        Column {
            button("+", stringResource(R.string.map_closer), onCloser)
            button("−", stringResource(R.string.map_further), onFurther)
        }
    }
}

@Composable
private fun Drawing(model: MapViewModel, view: MapView, screen: MapScreen, language: String?, languageMap: DrawnMap?) {
    // Only the tiles for the end of a turn are loaded. On the way there, the saved ones show.
    val pictures = loadedTiles(model, if (languageMap == null) view.tiles(screen) else emptyList())
    val turn = remember { Animatable(view.turn.toFloat()) }
    LaunchedEffect(view.turn) { turn.animateTo(turn.value + turn(turn.value.toDouble(), view.turn).toFloat(), spring(stiffness = Spring.StiffnessMediumLow)) }
    // Read only while drawing or tapping, so that a turn doesn't build the screen again for every picture.
    val drawn by rememberUpdatedState { view.copy(turn = turn.value.toDouble().mod(360.0)) }

    if (languageMap != null) {
        // Below the pins, and it moves with them.
        AndroidView({ languageMap.view }, Modifier.fillMaxSize())
        LaunchedEffect(languageMap) { snapshotFlow { drawn() }.collect(languageMap::moveTo) }
    }

    var hadTwoFingers by remember { mutableStateOf(false) }
    val heard by model.heard.collectAsStateWithLifecycle()
    val now by rememberUpdatedState(screen)
    val reach = with(LocalDensity.current) { REACH.toPx().toDouble() }
    val nameReach = with(LocalDensity.current) { NAME_REACH.toPx().toDouble() }
    val chosen = model.card?.place?.article?.key
    val description = stringResource(R.string.map_description, model.places.size)
    val writer = rememberTextMeasurer(cacheSize = 2)
    val label = MaterialTheme.typography.labelMedium
    Canvas(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = description }
            .pointerInput(model) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    hadTwoFingers = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } > 1) hadTwoFingers = true
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(model) {
                detectTransformGestures { centre, pan, zoom, _ ->
                    model.zoomAt(zoom.toDouble(), Point(centre.x.toDouble(), centre.y.toDouble()), now)
                    // Two fingers never move exactly against each other. Whoever zooms still wants to be followed.
                    if (!(model.isFollowing && hadTwoFingers)) model.move { moved(pan.x.toDouble(), pan.y.toDouble(), now) }
                }
            }
            .pointerInput(model, language, languageMap) {
                detectTapGestures(
                    onDoubleTap = { at -> model.zoomAt(2.0, Point(at.x.toDouble(), at.y.toDouble()), now) },
                    onTap = { at ->
                        val shown = drawn()
                        val symbols = model.places.map {
                            val tip = shown.onScreen(it.article.latitude, it.article.longitude, now)
                            it.article.key to tip.copy(y = tip.y - headHeight(SIGHT_WIDTH).toPx())
                        }
                        val key = tapped(symbols, Point(at.x.toDouble(), at.y.toDouble()), reach, model.card?.place?.article?.key)
                        val place = model.places.firstOrNull { it.article.key == key }
                        if (place != null) model.select(place) else {
                            val tap = shown.level(Point(at.x.toDouble(), at.y.toDouble()), now)
                            if (languageMap != null && language != null) {
                                val finger = Point(at.x.toDouble(), at.y.toDouble())
                                val name = nameAt(languageMap.spotsAt(finger, reach), finger, language)
                                model.tapAt(shown.level, tap, nameReach, now) { name?.copy(point = shown.level(name.point, now)) }
                            } else {
                                val seen = shown.tiles(now).mapNotNull { tile -> (pictures[tile.id] ?: model.picture(tile.id))?.let { tile to it } }
                                model.tapAt(shown.level, tap, nameReach, now, TapPicture(seen, tap)::name)
                            }
                        }
                    },
                )
            },
    ) {
        val shown = drawn()
        if (languageMap == null) rotate(-shown.turn.toFloat()) {
            for (tile in shown.tiles(screen)) drawTile(tile, pictures[tile.id], model::picture)
        }
        // The chosen one comes last, on top of the others.
        val pins = model.places + listOfNotNull(model.card?.place?.takeIf { it.article.key !in model.places.map { place -> place.article.key } })
        for (place in pins.sortedBy { it.article.key == chosen }) {
            val key = place.article.key
            val at = shown.onScreen(place.article.latitude, place.article.longitude, screen).offset()
            if (key == chosen) {
                drawPin(at, CHOSEN_WIDTH, Brand.Navy, Brand.Yellow, symbol = place.article.symbol)
                drawName(writer, place.article.title, label, at)
            } else {
                drawSight(at, place.article.symbol, isHeard = key in heard)
            }
        }
        // The user is always on top.
        model.position?.let {
            val at = shown.onScreen(it.latitude, it.longitude, screen).offset()
            drawCircle(Brand.You, view.pixels(it.accuracyMeters, it.latitude, screen).toFloat(), at, alpha = 0.15f)
            drawYou(at, model.way?.let { way -> way - shown.turn })
        }
    }
}

/** What is there already. The rest comes one after the other. */
@Composable
private fun loadedTiles(model: MapViewModel, tiles: List<PlacedTile>): Map<TileId, ImageBitmap> {
    val pictures = remember { mutableStateMapOf<TileId, ImageBitmap>() }
    val lifecycle = LocalLifecycleOwner.current
    for (tile in tiles) {
        key(tile.id) {
            // Ends when the tile leaves the screen, so nothing is loaded that nobody sees.
            LaunchedEffect(tile.id) {
                try {
                    while (true) {
                        // Nothing is asked for while the screen is off.
                        lifecycle.withStarted {}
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
    return pictures
}

/** A small map that stands still: where a photo was taken, and the [places] around it. The list below it says the same. */
@Composable
fun PhotoMap(model: MapViewModel, spot: Spot, places: List<Place>, language: String?, onOpenLicence: (String) -> Unit, modifier: Modifier) {
    val camera = painterResource(R.drawable.ic_camera)
    StillMap(
        model, language, onOpenLicence, modifier,
        // The nearest ones are always to be seen, if they are not in the next town.
        viewOf = { screen ->
            places.take(PLACES_IN_SIGHT).filter { it.distanceMeters < FURTHEST_IN_SIGHT }
                .fold(MapView.of(spot.latitude, spot.longitude)) { view, it -> view.showing(it.article.latitude, it.article.longitude, screen) }
        },
    ) { view, screen ->
        Canvas(Modifier.fillMaxSize()) {
            // The nearest one on top.
            for (place in places.asReversed()) drawSight(view.onScreen(place.article.latitude, place.article.longitude, screen).offset(), place.article.symbol, isHeard = false)
            drawCircle(Color.White, 19.dp.toPx())
            drawCircle(Brand.Navy, 16.dp.toPx())
            val icon = 18.dp.toPx()
            translate(center.x - icon / 2, center.y - icon / 2) { with(camera) { draw(Size(icon, icon), colorFilter = ColorFilter.tint(Color.White)) } }
        }
    }
}

/** A small map that stands still, with the number of photos of each group. A tap leads to it. */
@Composable
fun GroupMap(model: MapViewModel, groups: List<PhotoGroup>, titles: List<String>, language: String?, onOpenLicence: (String) -> Unit, onGroup: (Int) -> Unit, modifier: Modifier) {
    val size = with(LocalDensity.current) { MARKER.toPx().toDouble() }
    StillMap(model, language, onOpenLicence, modifier, viewOf = { groups.view(it) ?: MapView.of(0.0, 0.0) }) { view, screen ->
        val markers = remember(groups, view, screen) { groups.markers(view, screen, size) }
        for (marker in markers) key(marker.group) {
            val label = pluralStringResource(R.plurals.photos, marker.count, marker.count) + ", " + titles[marker.group]
            Surface(
                { onGroup(marker.group) },
                Modifier.offset { IntOffset((marker.at.x - size / 2).roundToInt(), (marker.at.y - size / 2).roundToInt()) }
                    .size(MARKER).semantics { contentDescription = label },
                shape = CircleShape, color = Brand.Navy, contentColor = Color.White, border = BorderStroke(3.dp, Color.White), shadowElevation = 4.dp,
            ) {
                LimitedFont { Box(Modifier.clearAndSetSemantics {}, Alignment.Center) { Text("${marker.count}", maxLines = 1, style = MaterialTheme.typography.titleSmall) } }
            }
        }
    }
}

private val MARKER = 44.dp

/** Nobody can move it. [content] lies on it. */
@Composable
private fun StillMap(
    model: MapViewModel,
    language: String?,
    onOpenLicence: (String) -> Unit,
    modifier: Modifier,
    viewOf: (MapScreen) -> MapView,
    content: @Composable BoxScope.(MapView, MapScreen) -> Unit,
) {
    val density = LocalDensity.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    Box(modifier.clip(MaterialTheme.shapes.large).background(Brand.Bubble).onSizeChanged { size = it }) {
        if (size == IntSize.Zero) return@Box
        val screen = with(density) { MapScreen(size.width.toDouble(), size.height.toDouble(), TILE.toPx().toDouble()) }
        val view = viewOf(screen)
        val languageMap = language?.let { languageMap(model, it) }
        val pictures = loadedTiles(model, if (languageMap == null) view.tiles(screen) else emptyList())
        if (languageMap != null) {
            AndroidView({ languageMap.view }, Modifier.fillMaxSize())
            LaunchedEffect(languageMap, view) { languageMap.moveTo(view) }
        } else {
            Canvas(Modifier.fillMaxSize()) { for (tile in view.tiles(screen)) drawTile(tile, pictures[tile.id], model::picture) }
        }
        Box(Modifier.align(Alignment.BottomStart).padding(6.dp)) {
            LimitedFont { Licence(if (languageMap == null) USUAL_LICENCE else LANGUAGE_LICENCE, onOpenLicence, 150.dp) }
        }
        content(view, screen)
    }
}

/** Below the pin, with a white edge, so that it can be read on every map. */
private fun DrawScope.drawName(writer: TextMeasurer, name: String, style: TextStyle, tip: Offset) {
    val text = writer.measure(name, style, overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = 180.dp.roundToPx()))
    val at = Offset(tip.x - text.size.width / 2f, tip.y + 2.dp.toPx())
    drawText(text, Color.White, at, drawStyle = Stroke(4.dp.toPx(), join = StrokeJoin.Round))
    drawText(text, Brand.Text, at, drawStyle = Fill) // Without it, the outline stays.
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
        // One pixel more, because a turned map shows gaps between its tiles.
        dstSize = IntSize(ceil(tile.left + tile.size).toInt() + 1 - left, ceil(tile.top + tile.size).toInt() + 1 - top),
        colorFilter = PALE,
    )
}

/** The usual map is colourful. Paler, it lets the pins stand out, and its names stay dark. */
private val PALE = ColorFilter.colorMatrix(
    ColorMatrix().apply {
        setToSaturation(0.7f)
        val lighter = ColorMatrix(floatArrayOf(0.88f, 0f, 0f, 0f, 30f, 0f, 0.88f, 0f, 0f, 30f, 0f, 0f, 0.88f, 0f, 30f, 0f, 0f, 0f, 1f, 0f))
        lighter.timesAssign(this)
        set(lighter)
    },
)

/** What is written on the map, and the page about it. Both maps want this to be always visible. */
private val USUAL_LICENCE = listOf("© OpenStreetMap contributors" to "https://www.openstreetmap.org/copyright")
private val LANGUAGE_LICENCE = listOf(
    "OpenFreeMap" to "https://openfreemap.org",
    "© OpenMapTiles" to "https://www.openmaptiles.org",
    "Data from OpenStreetMap" to "https://www.openstreetmap.org/copyright",
)

/** The room for the camera, Listen and Ask next to the licence, with the edges of the screen. */
private val BIG_BUTTONS = 262.dp

private val TILE = 256.dp

/** A finger is not exact, so a tap next to a pin counts too. */
private val REACH = 30.dp

/** From the symbol of a restaurant to the end of its name. */
private val NAME_REACH = 56.dp
private const val PLACES_IN_SIGHT = 3
private const val FURTHEST_IN_SIGHT = 3_000
private const val TRY_AGAIN_MILLIS = 15_000L
