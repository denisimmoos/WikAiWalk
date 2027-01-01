package app.wikaiwalk.photo

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.photo.Album
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.PhotoGroup
import app.wikaiwalk.core.photo.hasPostcard
import app.wikaiwalk.core.photo.whereabouts
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.weather.Degrees
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.settings.SubScreen
import app.wikaiwalk.sound.Playing
import app.wikaiwalk.sound.SoundBar
import app.wikaiwalk.sound.SoundMark
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.FloatingPill
import app.wikaiwalk.ui.LimitedFont
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.Tick
import app.wikaiwalk.ui.momentText
import app.wikaiwalk.ui.name
import app.wikaiwalk.wiki.distanceText
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Photos that stand together in the gallery. */
class GalleryGroup(
    val key: Any,
    val title: String,
    val photos: List<Photo>,
    /** New photos can be added to it. */
    val place: YourPlace? = null,
    /** From the user, if that is known and of interest. */
    val meters: Double? = null,
)

@Composable
fun List<Album>.asGroups() = map { album ->
    val title = if (album.isOfObjects) stringResource(R.string.objects) else album.place?.article?.name() ?: stringResource(R.string.photo_no_place)
    GalleryGroup(album.place?.article?.key ?: album.isOfObjects, title, album.photos, album.place)
}

@Composable
@JvmName("closeAsGroups")
fun List<PhotoGroup>.asGroups() = map { group ->
    val title = when {
        group.spot == null -> stringResource(R.string.photos_no_location)
        group.name != null -> group.name.orEmpty()
        group.near != null -> stringResource(R.string.photos_near, group.near.orEmpty())
        else -> stringResource(R.string.photos_unnamed)
    }
    GalleryGroup("close ${group.photos.first().id}", title, group.photos, meters = group.meters)
}

class GalleryActions(
    val onSort: (isCloseTogether: Boolean) -> Unit,
    val onOpen: (Photo, group: List<Photo>) -> Unit,
    /** The user wants to share or remove several, and may have held one. */
    val onSelect: (Photo?) -> Unit,
    val onAdd: (YourPlace) -> Unit,
)

/** The photos of the user by place or by where they were taken, for "Your places". */
@Composable
fun Gallery(
    /** Null while they are being sorted. */
    groups: List<GalleryGroup>?,
    isCloseTogether: Boolean,
    thumbnail: suspend (Photo) -> ShownPhoto,
    actions: GalleryActions,
    /** Shows where the groups are. The function gets the number of the one that was tapped. */
    map: (@Composable (onGroup: (Int) -> Unit) -> Unit)? = null,
) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp)) {
    val hold = stringResource(R.string.photos_select)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            for (isClose in listOf(false, true)) Pill(
                stringResource(if (isClose) R.string.photos_close else R.string.photos_by_place),
                { actions.onSort(isClose) },
                Modifier.semantics { selected = isClose == isCloseTogether },
                color = if (isClose == isCloseTogether) Brand.AskOpen else Brand.Bubble,
            )
            Spacer(Modifier.weight(1f))
            TextButton({ actions.onSelect(null) }) { Text(hold) }
        }
        SmallText(stringResource(if (isCloseTogether) R.string.photos_close_text else R.string.photo_private))
    }
    if (groups == null) return@Column
    val scope = rememberCoroutineScope()
    val sights = remember(groups) { groups.map { BringIntoViewRequester() } }
    map?.invoke { scope.launch { sights[it].bringIntoView(Rect(0f, 0f, 1f, MORE_THAN_A_SCREEN)) } }
    for ((index, group) in groups.withIndex()) PhotoGrid(
        group,
        aside = { SmallText(group.count(), it) },
        // Behind the last photo of a place is room for the next one.
        addTile = group.place?.let { place -> { tile -> AddTile(place, tile) { actions.onAdd(place) } } },
        Modifier.bringIntoViewRequester(sights[index]),
    ) { photo, tile ->
        Tile(photo, thumbnail, tile.combinedClickable(role = Role.Button, onLongClickLabel = hold, onLongClick = { actions.onSelect(photo) }) { actions.onOpen(photo, group.photos) })
    }
}

@Composable
private fun GalleryGroup.count(): String {
    val count = pluralStringResource(R.plurals.photos, photos.size, photos.size)
    return if (meters == null) count else stringResource(R.string.photos_away, count, distanceText(meters))
}

class SelectActions(
    val onTick: (Photo) -> Unit,
    val onTickAll: (List<Photo>) -> Unit,
    val onShare: (List<Photo>) -> Unit,
    /** Shows first what will be sent. */
    val onPostcard: (List<Photo>) -> Unit,
    /** Asks first. */
    val onRemove: (List<Photo>) -> Unit,
    val onClose: () -> Unit,
)

/** The same photos with ticks, to share or remove several at once. */
@Composable
fun SelectPhotosScreen(groups: List<GalleryGroup>, chosen: Set<Long>, isPreparing: Boolean, thumbnail: suspend (Photo) -> ShownPhoto, actions: SelectActions) {
    val wanted = groups.flatMap { it.photos }.filter { it.id in chosen }
    // The photo that was held stays in sight.
    val held = remember { chosen.singleOrNull() }
    SubScreen(
        if (wanted.isEmpty()) stringResource(R.string.photos_select_title) else pluralStringResource(R.plurals.photos, wanted.size, wanted.size),
        actions.onClose,
        icon = null,
        footer = {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    BigButton(
                        when {
                            isPreparing -> stringResource(R.string.photos_preparing)
                            wanted.isEmpty() -> stringResource(R.string.share)
                            else -> pluralStringResource(R.plurals.photos_share, wanted.size, wanted.size)
                        },
                        { actions.onShare(wanted) },
                        Modifier.weight(1f), Brand.Yellow, Brand.Navy, enabled = wanted.isNotEmpty() && !isPreparing, icon = R.drawable.ic_share,
                    )
                    // Grey instead of gone, so that nothing moves below the finger.
                    val mayRemove = wanted.isNotEmpty() && !isPreparing
                    RoundButton(
                        R.drawable.ic_delete,
                        if (wanted.isEmpty()) stringResource(R.string.photo_remove) else pluralStringResource(R.plurals.photos_remove, wanted.size, wanted.size),
                        { if (mayRemove) actions.onRemove(wanted) }, Modifier.semantics { if (!mayRemove) disabled() },
                        color = if (mayRemove) Brand.Red else Brand.Bubble, iconColor = if (mayRemove) Color.White else Brand.SecondText, size = 52.dp,
                    )
                }
                val hasPostcard = wanted.any { it.hasPostcard() }
                BigButton(
                    stringResource(R.string.postcard_share), { actions.onPostcard(wanted) }, Modifier.fillMaxWidth(),
                    Brand.BlueSoft, Brand.BlueText, enabled = hasPostcard && !isPreparing, icon = R.drawable.ic_photos,
                )
                if (wanted.isNotEmpty() && !hasPostcard) SmallText(stringResource(R.string.postcard_none))
            }
        },
    ) {
        SmallText(stringResource(R.string.photos_select_text))
        for (group in groups) PhotoGrid(
            group,
            aside = {
                val isAll = group.photos.all { photo -> photo.id in chosen }
                TextButton({ actions.onTickAll(group.photos) }, it) { Text(stringResource(if (isAll) R.string.photos_select_none else R.string.photos_select_all)) }
            },
        ) { photo, tile ->
            val isChosen = photo.id in chosen
            val sight = remember { BringIntoViewRequester() }
            if (photo.id == held) LaunchedEffect(Unit) { sight.bringIntoView() }
            Tile(
                photo, thumbnail,
                tile.bringIntoViewRequester(sight).toggleable(isChosen, role = Role.Checkbox) { actions.onTick(photo) }
                    .then(if (isChosen) Modifier.border(4.dp, Brand.Blue, MaterialTheme.shapes.medium) else Modifier),
            ) {
                Tick(isChosen, Modifier.align(Alignment.TopEnd).padding(9.dp), Brand.Shade, Color.White)
            }
        }
    }
}

/** The photos of one group in rows. */
@Composable
private fun PhotoGrid(
    group: GalleryGroup,
    aside: @Composable (Modifier) -> Unit,
    addTile: (@Composable (Modifier) -> Unit)? = null,
    modifier: Modifier = Modifier,
    tile: @Composable (Photo, Modifier) -> Unit,
) = key(group.key) {
    Column(modifier, Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(group.title, Modifier.weight(1f).alignByBaseline().semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            aside(Modifier.alignByBaseline())
        }
        val tiles: List<Photo?> = group.photos + if (addTile == null) emptyList() else listOf(null)
        for (row in tiles.chunked(IN_A_ROW)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (photo in row) {
                val place = Modifier.weight(1f).aspectRatio(1f).clip(MaterialTheme.shapes.medium)
                if (photo == null) addTile?.invoke(place) else key(photo.id) { tile(photo, place) }
            }
            repeat(IN_A_ROW - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** Of its object or its place. */
@Composable
internal fun Photo.title() = thing?.let { it.name.ifEmpty { stringResource(R.string.object_no_name) } } ?: place?.article?.name() ?: stringResource(R.string.photo_no_place)

@Composable
private fun Photo.label() = stringResource(R.string.photo_label, title(), dateText())

/** When it was taken, or that nobody knows it. */
@Composable
internal fun Photo.dateText() = if (isUndated) stringResource(R.string.photo_no_date) else momentText(takenAtMillis)

/** A small photo. Only what is on the screen is loaded. What a tap does is in the [modifier]. */
@Composable
private fun Tile(photo: Photo, thumbnail: suspend (Photo) -> ShownPhoto, modifier: Modifier, above: @Composable BoxScope.() -> Unit = {}) {
    var isSeen by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(ShownPhoto()) }
    if (isSeen) LaunchedEffect(photo.address) { shown = thumbnail(photo) }
    val label = photo.label()
    Box(
        Modifier.onVisibilityChanged(minFractionVisible = 0.01f) { if (it) isSeen = true }.then(modifier)
            .semantics { contentDescription = label }.background(Brand.Bubble),
        Alignment.Center,
    ) {
        shown.picture?.let { Image(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (shown.isGone) Icon(painterResource(R.drawable.ic_off), contentDescription = null, Modifier.size(28.dp), tint = Brand.SecondText)
        if (photo.thing != null) LimitedFont {
            Surface(Modifier.align(Alignment.BottomCenter).padding(6.dp).fillMaxWidth(), shape = RoundedCornerShape(8.dp), color = Color.White) {
                Text(
                    photo.title(), Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, maxLines = 2, style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        if (photo.isOpen) LimitedFont {
            Box(Modifier.size(40.dp).background(Color.White, CircleShape), Alignment.Center) { Text("?", color = Brand.Navy, style = MaterialTheme.typography.headlineSmall) }
        }
        // The name of a thing already stands at the lower edge.
        photo.sound?.let { SoundMark(it, Modifier.align(if (photo.thing == null) Alignment.BottomStart else Alignment.TopStart).padding(7.dp)) }
        above()
    }
}

@Composable
private fun AddTile(place: YourPlace, modifier: Modifier, onAdd: () -> Unit) {
    val label = stringResource(R.string.photo_add, place.article.name())
    Box(
        modifier.clickable(role = Role.Button, onClick = onAdd).semantics { contentDescription = label }.drawBehind {
            val line = Stroke(3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
            drawRoundRect(Brand.Blue, cornerRadius = CornerRadius(16.dp.toPx()), style = line)
        },
        Alignment.Center,
    ) { Icon(painterResource(R.drawable.ic_camera), contentDescription = null, Modifier.size(28.dp), tint = Brand.BlueText) }
}

class PhotoActions(
    val onShare: (Photo) -> Unit,
    /** Only for one with a place or a named object. Shows first what will be sent. */
    val onPostcard: (Photo) -> Unit,
    val onShown: (Photo) -> Unit,
    /** Shows it on the full screen. */
    val onHold: (Photo, ImageBitmap) -> Unit,
    val onOpenPlace: (YourPlace) -> Unit,
    /** The card of the object on it. */
    val onOpenObject: (Photo) -> Unit,
    /** For the first time, or because it was wrong. */
    val onFindPlace: (Photo) -> Unit,
    val onRemove: (Photo) -> Unit,
    val onRecord: (Photo) -> Unit,
    val onPlay: (Photo) -> Unit,
    /** Asks first. */
    val onRemoveSound: (Photo) -> Unit,
    /** Only for one with a spot. */
    val onShowOnMap: (Photo) -> Unit,
    /** Opens the sheet for the name of its place. */
    val onChangeName: (Article) -> Unit,
    val onName: (Article, String) -> Unit,
    /** Opens the sheet for the name of a photo that nobody else knows. */
    val onNameByHand: (Photo) -> Unit,
    /** Opens the sheet for its date. */
    val onChangeDate: (Photo) -> Unit,
    val onClose: () -> Unit,
)

/** A tap does nothing here, so it isn't a button. */
@Composable
private fun Modifier.onHold(label: String, action: () -> Unit): Modifier {
    val touch = LocalHapticFeedback.current
    val now by rememberUpdatedState(action)
    return pointerInput(Unit) {
        detectTapGestures(onLongPress = {
            touch.performHapticFeedback(HapticFeedbackType.LongPress)
            now()
        })
    }.semantics {
        onLongClick(label) {
            now()
            true
        }
    }
}

/** One photo on a dark screen. Holding it fills the whole screen with it. A swipe shows the others of the same place or group. */
@Composable
fun PhotoScreen(
    /** All of one place or group, with [current] in it. */
    photos: List<Photo>,
    current: Photo,
    picture: suspend (Photo) -> ShownPhoto,
    /** The copy to share is being made. */
    isPreparing: Boolean,
    /** OpenStreetMap has it, and the user hasn't said yet which one is right. */
    newName: String?,
    /** For the weather. Null means as on the phone. */
    degrees: Degrees?,
    /** Null while its sound is not heard. */
    playing: Playing?,
    actions: PhotoActions,
) = BoxWithConstraints(Modifier.fillMaxSize().background(Brand.Dark).safeDrawingPadding()) {
    val index = photos.indexOfFirst { it.id == current.id }.coerceAtLeast(0)
    val pager = rememberPagerState(index) { photos.size }
    val scope = rememberCoroutineScope()
    // The last one was removed, or another one was chosen elsewhere.
    LaunchedEffect(index, photos.size) { if (!pager.isScrollInProgress && pager.currentPage != index) pager.scrollToPage(index) }
    // Only a change counts. On a slow phone, this can start late, and then the first page is that of a photo that was just deleted.
    LaunchedEffect(photos) { snapshotFlow { pager.settledPage }.drop(1).collect { page -> photos.getOrNull(page)?.let(actions.onShown) } }

    @Composable
    fun top() = Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        val number = if (photos.size > 1) stringResource(R.string.photo_number, index + 1, photos.size) else ""
        Text(number, Modifier.weight(1f), color = Brand.DarkText, style = MaterialTheme.typography.bodyMedium)
        RoundButton(R.drawable.ic_close, stringResource(R.string.close), actions.onClose, color = Brand.DarkButton)
    }

    @Composable
    fun picture(modifier: Modifier) = Box(modifier) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { photos.getOrNull(it)?.id ?: it }) { page ->
            photos.getOrNull(page)?.let { photo ->
                val shown by produceState(ShownPhoto(), photo.address) { value = picture(photo) }
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    shown.picture?.let { Image(it, photo.label(), Modifier.fillMaxSize().onHold(stringResource(R.string.map_image_full)) { actions.onHold(photo, it) }, contentScale = ContentScale.Fit) }
                    if (shown.isGone) Text(stringResource(R.string.photo_gone), Modifier.padding(horizontal = 70.dp), color = Color.White, textAlign = TextAlign.Center)
                }
            }
        }
        fun turn(to: Int): () -> Unit = { scope.launch { pager.animateScrollToPage(to) } }
        if (index > 0) RoundButton(R.drawable.ic_back, stringResource(R.string.photo_before), turn(index - 1), Modifier.align(Alignment.CenterStart).padding(start = 10.dp), iconColor = Brand.Navy)
        if (index < photos.lastIndex) RoundButton(R.drawable.ic_next, stringResource(R.string.photo_next), turn(index + 1), Modifier.align(Alignment.CenterEnd).padding(end = 10.dp), iconColor = Brand.Navy)
    }

    @Composable
    fun below() = Column(Modifier.fillMaxWidth()) {
        val article = current.place?.article?.takeIf { current.thing == null }
        val onPencil: (() -> Unit)? = when {
            article != null -> { { actions.onChangeName(article) } }
            current.isUnknown -> { { actions.onNameByHand(current) } }
            else -> null
        }
        PhotoFacts(current, degrees, onPencil, { actions.onChangeDate(current) }, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp))
        if (article != null && newName != null) NewNameHint(article.title, newName, { actions.onName(article, it) }, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp))
        current.sound?.let { SoundBar(it, playing, { actions.onPlay(current) }, { actions.onRemoveSound(current) }, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)) }
        FlowRow(
            Modifier.align(Alignment.CenterHorizontally).padding(start = 20.dp, end = 20.dp, top = 14.dp),
            Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            Arrangement.spacedBy(8.dp),
        ) {
            if (current.sound == null) FloatingPill(R.drawable.ic_microphone, stringResource(R.string.sound_add), { actions.onRecord(current) })
            if (current.hasPostcard()) FloatingPill(R.drawable.ic_photos, stringResource(R.string.postcard_share), { actions.onPostcard(current) })
            if (current.whereabouts != null) FloatingPill(R.drawable.ic_place, stringResource(R.string.photo_on_map), { actions.onShowOnMap(current) })
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), Arrangement.spacedBy(8.dp)) {
            val place = current.place
            DarkButton(R.drawable.ic_share, stringResource(if (isPreparing) R.string.photos_preparing else R.string.share), Modifier.weight(1f)) { actions.onShare(current) }
            val thing = current.thing
            if (current.isUnknown) {
                DarkButton(R.drawable.ic_search, stringResource(R.string.object_find), Modifier.weight(1f)) { actions.onFindPlace(current) }
            } else if (thing != null) {
                DarkButton(R.drawable.ic_guide_book, stringResource(R.string.object_open), Modifier.weight(1f)) { actions.onOpenObject(current) }
                DarkButton(R.drawable.ic_swap, stringResource(R.string.object_change), Modifier.weight(1f)) { actions.onFindPlace(current) }
            } else if (place != null) {
                DarkButton(R.drawable.ic_place, stringResource(R.string.photo_open_place), Modifier.weight(1f)) { actions.onOpenPlace(place) }
                DarkButton(R.drawable.ic_swap, stringResource(R.string.photo_change_place), Modifier.weight(1f)) { actions.onFindPlace(current) }
            }
            DarkButton(R.drawable.ic_delete, stringResource(R.string.photo_remove), Modifier.weight(1f)) { actions.onRemove(current) }
        }
    }

    // On a turned phone, the photo would have no room above all this.
    if (maxWidth > maxHeight) Row(Modifier.fillMaxSize()) {
        picture(Modifier.weight(1f).fillMaxHeight())
        Column(Modifier.width(340.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
            top()
            below()
        }
    } else Column(Modifier.fillMaxSize()) {
        top()
        picture(Modifier.fillMaxWidth().weight(1f))
        // With a large font, a hint and a sound, this could push the photo away.
        Column(Modifier.heightIn(max = this@BoxWithConstraints.maxHeight * MOST_BELOW).verticalScroll(rememberScrollState())) { below() }
    }
}

/** What is known about the photo. The rest is left out. */
@Composable
private fun PhotoFacts(photo: Photo, degrees: Degrees?, /** Null for what the AI has named. */ onChangeName: (() -> Unit)?, onChangeDate: () -> Unit, modifier: Modifier) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(3.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            photo.title(), Modifier.weight(1f, fill = false).semantics { heading() },
            color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineSmall,
        )
        if (onChangeName != null) RoundButton(R.drawable.ic_pencil, stringResource(if (photo.isUnknown) photo.nameAction else R.string.name_change), onChangeName, color = Brand.DarkButton, size = 40.dp)
    }
    // So that nobody wonders why the article has another title.
    val title = photo.place?.article?.takeIf { photo.thing == null && it.facts == null }?.title
    if (title != null && title != photo.title()) Text(stringResource(R.string.name_wikipedia, title), color = Brand.DarkText, style = MaterialTheme.typography.bodyMedium)
    // The title is the thing, or else the place itself.
    val where = if (photo.thing != null) photo.place?.article?.name() else photo.place?.sight?.let { listOfNotNull(it.address, it.town).joinToString(", ").ifEmpty { null } }
    if (where != null) Text(where, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(photo.dateText(), Modifier.weight(1f, fill = false), color = Brand.DarkText, style = MaterialTheme.typography.bodyMedium)
        if (photo.mayChangeDate) RoundButton(R.drawable.ic_calendar, stringResource(R.string.photo_date_change), onChangeDate, color = Brand.DarkButton, size = 40.dp)
    }
    photo.weather?.let { WeatherLine(it, degrees, Modifier.padding(top = 3.dp), color = Color.White, sourceColor = Brand.DarkText) }
}

@Composable
private fun DarkButton(@DrawableRes icon: Int, text: String, modifier: Modifier, onClick: () -> Unit) =
    Surface(onClick, modifier, shape = MaterialTheme.shapes.medium, color = Brand.DarkButton, contentColor = Color.White) {
        Column(Modifier.heightIn(min = 72.dp).padding(horizontal = 6.dp, vertical = 10.dp), Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(24.dp), tint = Color.White)
            LimitedFont { Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium) }
        }
    }

private const val IN_A_ROW = 3

/** Of the screen, for all that stands below an open photo. */
private const val MOST_BELOW = 0.65f

/** So that the beginning of a group moves to the top. */
private const val MORE_THAN_A_SCREEN = 10_000f
