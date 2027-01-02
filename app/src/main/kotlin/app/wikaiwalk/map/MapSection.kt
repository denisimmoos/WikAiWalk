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
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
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
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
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
import app.wikaiwalk.core.sights.AmenityKind
import app.wikaiwalk.core.walk.Way
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.FloatingPill
import app.wikaiwalk.ui.LimitedFont
import app.wikaiwalk.ui.LocalNames
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.softShadow
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * The map with the own position and the places. A tap on a symbol selects its place in the [model]. At the
 * [bottom], something else lies over it. Names are as on the signs, or in a [language]. While it [isCovered], nobody
 * sees it yet. After a tap on a [photo], its spot has a sign.
 */
@Composable
fun MapSection(model: MapViewModel, profile: String, bottom: Dp, turnsMap: Boolean, language: String?, onTurn: () -> Unit, onSearch: () -> Unit, onOpenLicence: (String) -> Unit, modifier: Modifier, isCovered: Boolean = false, photo: PhotoOnMap? = null, /** Drawn just now. */ way: Way? = null, /** Null without the key for it. */ onAmenities: (() -> Unit)? = null, /** Above the search. */ weather: @Composable () -> Unit = {}, /** Only a strip of the map is left, with room for one button. */ isLow: Boolean = false) {
    val density = LocalDensity.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    val screen = with(density) { MapScreen(size.width.toDouble(), size.height.toDouble(), TILE.toPx().toDouble()) }
    Box(modifier.clipToBounds().background(Brand.Bubble).onSizeChanged { size = it }) {
        val corner = Modifier.align(Alignment.BottomStart).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
            .padding(bottom = bottom)
        // An open place has three buttons at the same height, and a long name would lie below them.
        val nameWidth = if (model.openCard == null) WIDTH_OF_NAME else (with(density) { size.width.toDp() } - WIDTH_OF_ACTIONS - CORNER_WIDTH).coerceIn(48.dp, WIDTH_OF_NAME)
        /** At the same height as the round buttons on the other side. */
        @Composable
        fun TopButtons() {
            val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Top)
            val height = with(density) { size.height.toDp() } - bottom
            // In a very low window, not even one has room above the others. Then it stands next to them.
            val start = if (height > HEIGHT_OF_ONE) 10.dp else 62.dp
            if (!isLow) Box(Modifier.align(Alignment.TopStart).windowInsetsPadding(sides).padding(start = start + 2.dp, top = 4.dp)) { weather() }
            Column(Modifier.align(Alignment.TopStart).windowInsetsPadding(sides).padding(start = if (isLow) 10.dp else start, top = if (isLow) 4.dp else 34.dp, bottom = 12.dp), Arrangement.spacedBy(6.dp)) {
                if (photo != null && !isLow) FloatingPill(R.drawable.ic_back, stringResource(R.string.map_back_to_photo), photo.onBack)
                val search = @Composable { RoundButton(R.drawable.ic_search, stringResource(R.string.place_search), onSearch, iconColor = Brand.Navy, isRaised = true) }
                val backToMe = @Composable { if (!model.isFollowing) RoundButton(R.drawable.ic_back_to_me, stringResource(R.string.map_back_to_me), model::follow, iconColor = Brand.BlueText, isRaised = true) }
                val amenities = @Composable {
                    if (onAmenities != null) RoundButton(
                        R.drawable.ic_info, stringResource(R.string.amenities_open), onAmenities,
                        color = if (model.amenities == null) Color.White else Brand.Black, iconColor = if (model.amenities == null) Brand.Black else Color.White,
                        border = 3.dp, isRaised = true, iconSize = 24.dp,
                    )
                }
                if (isLow) amenities() else if (height > if (onAmenities != null && photo != null) HEIGHT_OF_BUTTONS + HEIGHT_OF_MORE else HEIGHT_OF_BUTTONS) {
                    search()
                    amenities()
                    backToMe()
                } else {
                    // They would lie on the buttons below them.
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        search()
                        amenities()
                        backToMe()
                    }
                }
            }
        }
        val view = model.view
        if (view == null) {
            Text(
                stringResource(R.string.map_waiting),
                Modifier.align(Alignment.Center).padding(horizontal = 80.dp),
                color = Brand.SecondText,
            )
            ProfileName(profile, nameWidth, corner.padding(start = CORNER_START, bottom = 6.dp))
            TopButtons()
            return@Box
        }
        // In its first moment the map has no size yet, and everything would lie in the corner.
        if (size == IntSize.Zero) return@Box
        SideEffect { model.screen = screen }
        val lifecycle = LocalLifecycleOwner.current
        LaunchedEffect(lifecycle, model) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { model.followCompass() } }
        val languageMap = language?.let { languageMap(model, it) }
        Drawing(model, view, screen, language, languageMap, photo, way)
        val credits = if (languageMap == null) MapCredits.Pictures else MapCredits.Drawn
        Column(corner) {
            if (!isLow) Column(Modifier.padding(start = CORNER_START), Arrangement.spacedBy(4.dp)) {
                TurnButton(turnsMap, onTurn)
                ZoomButtons({ model.zoom { zoomed(2.0, screen) } }, { model.zoom { zoomed(0.5, screen) } })
            }
            CornerCredits(
                credits, credits in model.seenCredits, { model.seenCredits += credits }, onOpenLicence,
                lineWidth = (with(density) { size.width.toDp() } - CORNER_START - CORNER_WIDTH - WIDTH_OF_CAMERA).coerceAtLeast(WIDTH_OF_NAME),
                cardBottom = if (bottom > 0.dp) CARD_ABOVE_PANEL else CARD_ABOVE_ACTIONS,
                isCovered,
                untilMoved = { snapshotFlow { model.isFollowing to model.openCard }.drop(1).first() },
            ) { ProfileName(profile, nameWidth) }
        }
        // After the other buttons, so that it lies on top where a small screen has no room for all.
        TopButtons()
    }
}

/** That the map needs for three of the buttons at its left side above the others, and for a fourth one. */
private val HEIGHT_OF_BUTTONS = 380.dp
private val HEIGHT_OF_MORE = 54.dp
private val HEIGHT_OF_ONE = 280.dp

private val WIDTH_OF_NAME = 160.dp

/** Camera, Listen and Ask, with the space around them and around the name. */
private val WIDTH_OF_ACTIONS = 252.dp

/** At the lower right when no place is open. */
private val WIDTH_OF_CAMERA = 70.dp

/** The card about the map lies above the buttons on the edge, or in the corner when the phone is turned. */
private val CARD_ABOVE_PANEL = 60.dp
private val CARD_ABOVE_ACTIONS = 92.dp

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
private fun ProfileName(profile: String, maxWidth: Dp, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.profile_current, profile)
    Text(
        profile,
        modifier.widthIn(max = maxWidth).clip(CircleShape).background(Color.White.copy(alpha = 0.55f)).padding(horizontal = 6.dp, vertical = 2.dp)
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
private fun Drawing(model: MapViewModel, view: MapView, screen: MapScreen, language: String?, languageMap: DrawnMap?, photo: PhotoOnMap?, way: Way?) {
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
    val card = model.openCard
    val chosen = card?.place?.article?.key
    val amenities = model.amenities
    val signs = AmenityKind.entries.associateWith { painterResource(it.icon) }
    val wheelchair = painterResource(R.drawable.ic_wheelchair)
    val baby = painterResource(R.drawable.ic_baby)
    val description = if (amenities == null) stringResource(R.string.map_description, model.places.size) else stringResource(R.string.amenities_map_places, model.amenitiesOnMap().size)
    val writer = rememberTextMeasurer(cacheSize = 2)
    val label = MaterialTheme.typography.labelMedium
    val names = LocalNames.current
    val camera = painterResource(R.drawable.ic_camera)
    val ownPhoto by rememberUpdatedState(photo)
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
                        // A tap beside them closes nothing and asks for nothing, as they are close to each other.
                        if (model.amenities != null) {
                            val all = model.amenitiesOnMap()
                            val middles = all.mapIndexed { index, it -> "$index" to shown.onScreen(it.latitude, it.longitude, now) }
                            tapped(middles, Point(at.x.toDouble(), at.y.toDouble()), reach, null)?.let { model.chooseAmenity(all[it.toInt()]) }
                            return@detectTapGestures
                        }
                        val symbols = model.places.map {
                            val tip = shown.onScreen(it.article.latitude, it.article.longitude, now)
                            it.article.key to tip.copy(y = tip.y - headHeight(SIGHT_WIDTH).toPx())
                        }
                        val sign = ownPhoto?.let {
                            val tip = shown.onScreen(it.spot.latitude, it.spot.longitude, now)
                            PHOTO to tip.copy(y = tip.y - headHeight(CHOSEN_WIDTH).toPx())
                        }
                        val key = tapped(symbols + listOfNotNull(sign), Point(at.x.toDouble(), at.y.toDouble()), reach, model.card?.place?.article?.key)
                        if (key == PHOTO) return@detectTapGestures ownPhoto?.onBack() ?: Unit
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
        way?.let { drawWay(it, shown, screen, model.position?.let { here -> shown.onScreen(here.latitude, here.longitude, screen).offset() }) }
        // The nearest ones on top, and the chosen one above all.
        for (one in model.amenitiesOnMap().asReversed().sortedBy { it == amenities?.chosen }) {
            val at = shown.onScreen(one.latitude, one.longitude, screen).offset()
            drawAmenity(signs.getValue(one.kind), at, one == amenities?.chosen, listOfNotNull(wheelchair.takeIf { _ -> one.isAccessible }, baby.takeIf { _ -> one.isForBabies }))
        }
        // The chosen one comes last, on top of the others.
        val pins = if (amenities != null) emptyList() else model.places + listOfNotNull(card?.place?.takeIf { it.article.key !in model.places.map { place -> place.article.key } })
        val (last, others) = pins.partition { it.article.key == chosen }
        for (place in others + null + last) {
            if (place == null) {
                photo?.let { drawPhotoPin(camera, shown.onScreen(it.spot.latitude, it.spot.longitude, screen).offset()) }
                continue
            }
            val key = place.article.key
            val tip = shown.onScreen(place.article.latitude, place.article.longitude, screen)
            if (!screen.shows(tip.x, tip.y, PIN_MARGIN.toPx().toDouble())) continue
            val at = tip.offset()
            if (key == chosen) {
                drawPin(at, CHOSEN_WIDTH, Brand.Navy, Brand.Yellow, symbol = place.article.symbol)
                drawName(writer, names.of(place.article), label, at)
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

private fun DrawScope.drawAmenity(sign: Painter, at: Offset, isChosen: Boolean, /** At most two, right and left below. */ badges: List<Painter>) {
    val radius = (if (isChosen) 22.dp else 16.dp).toPx()
    drawCircle(Brand.Navy.copy(alpha = 0.18f), radius + 2.dp.toPx(), at)
    drawCircle(if (isChosen) Brand.Yellow else Brand.Navy, radius, at)
    drawCircle(if (isChosen) Brand.Navy else Color.White, radius - (if (isChosen) 3.dp else 2.dp).toPx(), at)
    drawIcon(sign, at, if (isChosen) 26.dp else 20.dp, if (isChosen) Color.White else Brand.Navy)
    for ((badge, side) in badges.zip(listOf(1, -1))) {
        val corner = at + Offset(radius * 0.8f * side, radius * 0.7f)
        drawCircle(Color.White, 10.dp.toPx(), corner)
        drawCircle(Brand.Blue, 8.5.dp.toPx(), corner)
        drawIcon(badge, corner, 13.dp)
    }
}

/** The spot of a photo on the main map, and the way back to the photo. */
class PhotoOnMap(val spot: Spot, val onBack: () -> Unit)

/** Its head is above the spot, so that the user can be seen there too. */
private fun DrawScope.drawPhotoPin(camera: Painter, tip: Offset) {
    drawPin(tip, CHOSEN_WIDTH, Brand.Navy, symbolColor = Brand.Navy)
    drawIcon(camera, tip.copy(y = tip.y - headHeight(CHOSEN_WIDTH).toPx()), 24.dp)
}

private fun DrawScope.drawIcon(camera: Painter, at: Offset, size: Dp, color: Color = Color.White) {
    val icon = size.toPx()
    translate(at.x - icon / 2, at.y - icon / 2) { with(camera) { draw(Size(icon, icon), colorFilter = ColorFilter.tint(color)) } }
}

/** A small map that stands still: where a photo was taken, and the [places] around it. A tap leads to the main map. The list below it says the same. */
@Composable
fun PhotoMap(model: MapViewModel, spot: Spot, places: List<Place>, language: String?, onOpenLicence: (String) -> Unit, onTap: () -> Unit, modifier: Modifier) {
    val camera = painterResource(R.drawable.ic_camera)
    StillMap(
        model, language, onOpenLicence, modifier,
        // The nearest ones are always to be seen, if they are not in the next town.
        viewOf = { screen ->
            places.take(PLACES_IN_SIGHT).filter { it.distanceMeters < FURTHEST_IN_SIGHT }
                .fold(MapView.of(spot.latitude, spot.longitude)) { view, it -> view.showing(it.article.latitude, it.article.longitude, screen) }
        },
    ) { view, screen ->
        Canvas(Modifier.fillMaxSize().clickable(onClickLabel = stringResource(R.string.photo_on_map), onClick = onTap)) {
            // The nearest one on top.
            for (place in places.asReversed()) drawSight(view.onScreen(place.article.latitude, place.article.longitude, screen).offset(), place.article.symbol, isHeard = false)
            drawCircle(Color.White, 19.dp.toPx())
            drawCircle(Brand.Navy, 16.dp.toPx())
            drawIcon(camera, center, 18.dp)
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

/** A map that the user moves until the frame in its middle shows the right area. [onMove] gets every movement, and the size of the frame. Several of them can come before the map is drawn again. */
@Composable
fun FrameMap(model: MapViewModel, view: MapView, language: String?, onOpenLicence: (String) -> Unit, onMove: (how: MapView.() -> MapView, MapScreen, Double, Double) -> Unit, modifier: Modifier) {
    val description = stringResource(R.string.area_map)
    StillMap(model, language, onOpenLicence, modifier, viewOf = { view }) { _, screen ->
        val width = screen.width * FRAME_WIDTH
        val height = screen.height * FRAME_HEIGHT
        fun move(how: MapView.() -> MapView) = onMove(how, screen, width, height)
        LaunchedEffect(screen) { move { this } }
        // For TalkBack, which keeps the gestures for itself. Half a frame each time.
        val ways = listOf(
            stringResource(R.string.area_north) to Point(0.0, height / 2), stringResource(R.string.area_south) to Point(0.0, -height / 2),
            stringResource(R.string.area_west) to Point(width / 2, 0.0), stringResource(R.string.area_east) to Point(-width / 2, 0.0),
        ).map { (label, way) ->
            CustomAccessibilityAction(label) {
                move { moved(way.x, way.y, screen) }
                true
            }
        }
        Canvas(
            Modifier.fillMaxSize().semantics {
                contentDescription = description
                customActions = ways
            }
                .pointerInput(screen) {
                    detectTransformGestures { centre, pan, zoom, _ ->
                        val focus = Point(centre.x.toDouble(), centre.y.toDouble())
                        move { moved(pan.x.toDouble(), pan.y.toDouble(), screen).zoomed(zoom.toDouble(), focus, screen) }
                    }
                }
                .pointerInput(screen) {
                    detectTapGestures(onDoubleTap = { move { zoomed(2.0, Point(it.x.toDouble(), it.y.toDouble()), screen) } })
                },
        ) {
            val corner = CornerRadius(16.dp.toPx())
            val frame = Size(width.toFloat(), height.toFloat())
            val at = Offset((size.width - frame.width) / 2, (size.height - frame.height) / 2)
            val inside = Path().apply { addRoundRect(RoundRect(Rect(at, frame), corner)) }
            clipPath(inside, ClipOp.Difference) { drawRect(Brand.Shade) }
            drawRoundRect(Brand.Blue, at, frame, corner, Stroke(3.dp.toPx()))
        }
        // For everyone who can't move two fingers on the map.
        Column(Modifier.align(Alignment.BottomStart).padding(6.dp)) {
            ZoomButtons({ move { zoomed(1.5, screen) } }, { move { zoomed(1 / 1.5, screen) } })
        }
    }
}

private const val FRAME_WIDTH = 0.66
private const val FRAME_HEIGHT = 0.86

/** Nobody can move it. [content] lies on it. */
@Composable
internal fun StillMap(
    model: MapViewModel,
    language: String?,
    onOpenLicence: (String) -> Unit,
    modifier: Modifier,
    viewOf: (MapScreen) -> MapView,
    /** Something of the page lies in the other corner. */
    creditsStart: Dp = 8.dp,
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
        content(view, screen)
        // Each of these maps is new to the user, so it shows the names again.
        var isSeen by rememberSaveable { mutableStateOf(false) }
        CreditsButton(
            if (languageMap == null) MapCredits.Pictures else MapCredits.Drawn, isSeen, { isSeen = true }, onOpenLicence,
            Modifier.align(Alignment.TopEnd).padding(start = creditsStart),
        )
    }
}

/** Below the pin, with a white edge, so that it can be read on every map. */
private fun DrawScope.drawName(writer: TextMeasurer, name: String, style: TextStyle, tip: Offset) {
    val text = writer.measure(name, style, overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = 180.dp.roundToPx()))
    val at = Offset(tip.x - text.size.width / 2f, tip.y + 2.dp.toPx())
    drawText(text, Color.White, at, drawStyle = Stroke(4.dp.toPx(), join = StrokeJoin.Round))
    drawText(text, Brand.Text, at, drawStyle = Fill) // Without it, the outline stays.
}

internal fun Point.offset() = Offset(x.toFloat(), y.toFloat())

/** Until its own picture is there, a tile shows a part of a coarser one, if there is one. */
internal fun DrawScope.drawTile(tile: PlacedTile, own: ImageBitmap?, saved: (TileId) -> ImageBitmap?) {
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

private val TILE = 256.dp

/** A finger is not exact, so a tap next to a pin counts too. */
private val REACH = 30.dp

/** More than a pin is high, and than half of a name below it is wide. */
private val PIN_MARGIN = 100.dp

/** From the symbol of a restaurant to the end of its name. */
private val NAME_REACH = 56.dp

/** Among the keys of the places. */
private const val PHOTO = "photo"
private const val PLACES_IN_SIGHT = 3
private const val FURTHEST_IN_SIGHT = 3_000
private const val TRY_AGAIN_MILLIS = 15_000L
