package app.wikaiwalk.photo

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.photo.Album
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.LimitedFont
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.momentText
import kotlinx.coroutines.launch

/** The photos of the user by place, for "Your places". */
@Composable
fun Gallery(albums: List<Album>, thumbnail: suspend (Photo) -> ShownPhoto, onOpen: (Photo) -> Unit, onAdd: (YourPlace) -> Unit) =
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp)) {
        SmallText(stringResource(R.string.photo_private))
        for (album in albums) key(album.place?.article?.key) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        album.place?.article?.title ?: stringResource(R.string.photo_no_place),
                        Modifier.weight(1f).alignByBaseline().semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    SmallText(pluralStringResource(R.plurals.photos, album.photos.size, album.photos.size), Modifier.alignByBaseline())
                }
                // Behind the last photo of a place is room for the next one.
                val tiles: List<Photo?> = album.photos + if (album.place == null) emptyList() else listOf(null)
                for (row in tiles.chunked(IN_A_ROW)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (photo in row) {
                        val tile = Modifier.weight(1f).aspectRatio(1f).clip(MaterialTheme.shapes.medium)
                        if (photo == null) album.place?.let { AddTile(it, tile) { onAdd(it) } } else key(photo.id) { Tile(photo, thumbnail, tile) { onOpen(photo) } }
                    }
                    repeat(IN_A_ROW - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

@Composable
private fun Photo.label() = stringResource(R.string.photo_label, place?.article?.title ?: stringResource(R.string.photo_no_place), momentText(takenAtMillis))

/** A small photo. Only what is on the screen is loaded. */
@Composable
private fun Tile(photo: Photo, thumbnail: suspend (Photo) -> ShownPhoto, modifier: Modifier, onOpen: () -> Unit) {
    var isSeen by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(ShownPhoto()) }
    if (isSeen) LaunchedEffect(photo.address) { shown = thumbnail(photo) }
    val label = photo.label()
    Box(
        modifier.background(Brand.Bubble).onVisibilityChanged(minFractionVisible = 0.01f) { if (it) isSeen = true }
            .clickable(role = Role.Button, onClick = onOpen).semantics { contentDescription = label },
        Alignment.Center,
    ) {
        shown.picture?.let { Image(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (shown.isGone) Icon(painterResource(R.drawable.ic_off), contentDescription = null, Modifier.size(28.dp), tint = Brand.SecondText)
        if (photo.place == null) LimitedFont {
            Box(Modifier.size(40.dp).background(Color.White, CircleShape), Alignment.Center) { Text("?", color = Brand.Navy, style = MaterialTheme.typography.headlineSmall) }
        }
    }
}

@Composable
private fun AddTile(place: YourPlace, modifier: Modifier, onAdd: () -> Unit) {
    val label = stringResource(R.string.photo_add, place.article.title)
    Box(
        modifier.clickable(role = Role.Button, onClick = onAdd).semantics { contentDescription = label }.drawBehind {
            val line = Stroke(3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
            drawRoundRect(Brand.Blue, cornerRadius = CornerRadius(16.dp.toPx()), style = line)
        },
        Alignment.Center,
    ) { Icon(painterResource(R.drawable.ic_camera), contentDescription = null, Modifier.size(28.dp), tint = Brand.BlueText) }
}

class PhotoActions(
    val onShown: (Photo) -> Unit,
    val onOpenPlace: (YourPlace) -> Unit,
    /** For the first time, or because it was wrong. */
    val onFindPlace: (Photo) -> Unit,
    val onRemove: (Photo) -> Unit,
    val onClose: () -> Unit,
)

/** One photo on a dark screen. A swipe shows the others of the same place. */
@Composable
fun PhotoScreen(
    /** All of one place, with [current] in it. */
    photos: List<Photo>,
    current: Photo,
    picture: suspend (Photo) -> ShownPhoto,
    actions: PhotoActions,
) = Column(Modifier.fillMaxSize().background(Brand.Dark).safeDrawingPadding()) {
    val index = photos.indexOfFirst { it.id == current.id }.coerceAtLeast(0)
    val pager = rememberPagerState(index) { photos.size }
    val scope = rememberCoroutineScope()
    // The last one was removed, or another one was chosen elsewhere.
    LaunchedEffect(index, photos.size) { if (!pager.isScrollInProgress && pager.currentPage != index) pager.scrollToPage(index) }
    LaunchedEffect(photos) { snapshotFlow { pager.settledPage }.collect { page -> photos.getOrNull(page)?.let(actions.onShown) } }
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                current.place?.article?.title ?: stringResource(R.string.photo_no_place),
                Modifier.semantics { heading() },
                color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineSmall,
            )
            val moment = momentText(current.takenAtMillis)
            Text(
                if (photos.size > 1) stringResource(R.string.photo_number, moment, index + 1, photos.size) else moment,
                color = Brand.DarkText, style = MaterialTheme.typography.bodySmall,
            )
        }
        RoundButton(R.drawable.ic_close, stringResource(R.string.close), actions.onClose, color = Brand.DarkButton)
    }
    Box(Modifier.fillMaxWidth().weight(1f)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { photos.getOrNull(it)?.id ?: it }) { page ->
            photos.getOrNull(page)?.let { photo ->
                val shown by produceState(ShownPhoto(), photo.address) { value = picture(photo) }
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    shown.picture?.let { Image(it, photo.label(), Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                    if (shown.isGone) Text(stringResource(R.string.photo_gone), Modifier.padding(horizontal = 70.dp), color = Color.White, textAlign = TextAlign.Center)
                }
            }
        }
        fun turn(to: Int): () -> Unit = { scope.launch { pager.animateScrollToPage(to) } }
        if (index > 0) RoundButton(R.drawable.ic_back, stringResource(R.string.photo_before), turn(index - 1), Modifier.align(Alignment.CenterStart).padding(start = 10.dp), iconColor = Brand.Navy)
        if (index < photos.lastIndex) RoundButton(R.drawable.ic_next, stringResource(R.string.photo_next), turn(index + 1), Modifier.align(Alignment.CenterEnd).padding(end = 10.dp), iconColor = Brand.Navy)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
        val place = current.place
        if (place == null) DarkButton(R.drawable.ic_search, stringResource(R.string.photo_find_place), Modifier.weight(1f)) { actions.onFindPlace(current) } else {
            DarkButton(R.drawable.ic_place, stringResource(R.string.photo_open_place), Modifier.weight(1f)) { actions.onOpenPlace(place) }
            DarkButton(R.drawable.ic_swap, stringResource(R.string.photo_change_place), Modifier.weight(1f)) { actions.onFindPlace(current) }
        }
        DarkButton(R.drawable.ic_delete, stringResource(R.string.photo_remove), Modifier.weight(1f)) { actions.onRemove(current) }
    }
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
