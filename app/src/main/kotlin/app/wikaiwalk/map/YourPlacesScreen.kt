package app.wikaiwalk.map

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.RemovedPlaces
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.places.heard
import app.wikaiwalk.core.places.starred
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.settings.SubScreen
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.StarButton
import app.wikaiwalk.ui.UndoLine
import app.wikaiwalk.ui.name
import app.wikaiwalk.wiki.PlaceItem

private enum class Tab(@StringRes val title: Int, @StringRes val empty: Int) {
    Starred(R.string.places_starred, R.string.places_no_star),
    Heard(R.string.places_heard, R.string.places_not_heard),
    Photos(R.string.places_photos, R.string.places_no_photo),
    Tours(R.string.places_tours, R.string.tours_none),
}

/** What the user has starred, what the app has told about, and the photos of the user. */
@Composable
fun YourPlacesScreen(
    places: List<YourPlace>,
    /** With the distance of now. */
    placeOf: (YourPlace) -> Place,
    /** The distance is known. */
    hasPosition: Boolean,
    thumbnail: suspend (Article) -> ImageBitmap?,
    onOpen: (YourPlace) -> Unit,
    onStar: (YourPlace, Boolean) -> Unit,
    onClose: () -> Unit,
    heardActions: HeardActions,
    /** From "Heard", just now. */
    removed: RemovedPlaces? = null,
    /** With the camera or from the phone. */
    onAddPhoto: () -> Unit,
    /** Null while there is no photo. */
    gallery: (@Composable () -> Unit)? = null,
    /** The history of the tours. */
    tours: @Composable () -> Unit = {},
) = Box(Modifier.fillMaxSize()) {
    Places(places, placeOf, hasPosition, thumbnail, onOpen, onStar, onClose, heardActions, onAddPhoto, gallery, tours)
    if (removed != null) key(removed) {
        val gone = removed.places
        UndoLine(
            gone.singleOrNull()?.let { stringResource(R.string.heard_removed, it.article.name()) } ?: pluralStringResource(R.plurals.heard_removed, gone.size, gone.size),
            heardActions.onUndo,
            heardActions.onUndoGone,
        )
    }
}

@Composable
private fun Places(
    places: List<YourPlace>,
    placeOf: (YourPlace) -> Place,
    hasPosition: Boolean,
    thumbnail: suspend (Article) -> ImageBitmap?,
    onOpen: (YourPlace) -> Unit,
    onStar: (YourPlace, Boolean) -> Unit,
    onClose: () -> Unit,
    heardActions: HeardActions,
    onAddPhoto: () -> Unit,
    gallery: (@Composable () -> Unit)?,
    tours: @Composable () -> Unit,
) = SubScreen(stringResource(R.string.places_title), onClose, R.drawable.ic_star, Brand.Navy, Brand.YellowSoft) {
    var tab by rememberSaveable { mutableStateOf(Tab.Starred) }
    Row(Modifier.fillMaxWidth().background(Brand.Bubble, CircleShape).padding(4.dp).selectableGroup()) {
        for (one in Tab.entries) {
            Text(
                stringResource(one.title),
                Modifier.weight(1f).clip(CircleShape).background(if (one == tab) Color.White else Color.Transparent)
                    .selectable(one == tab, role = Role.Tab) { tab = one }.heightIn(min = 48.dp).wrapContentHeight().padding(horizontal = 4.dp),
                color = if (one == tab) Brand.Text else Brand.SecondText,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }
    if (tab == Tab.Tours) {
        tours()
        return@SubScreen
    }
    if (tab == Tab.Photos) {
        Pill(stringResource(R.string.photo_add_any), onAddPhoto)
        if (gallery == null) Text(stringResource(tab.empty)) else gallery()
        return@SubScreen
    }
    val star = @Composable { row: YourPlace ->
        StarButton(places.any { it.isStarred && it.isAbout(row.article) }, row.article.name(), { onStar(row, it) })
    }
    if (tab == Tab.Heard) {
        val heard = remember(places) { places.heard() }
        if (heard.isEmpty()) Text(stringResource(tab.empty)) else HeardPlacesList(heard, placeOf, thumbnail, onOpen, heardActions, star)
        return@SubScreen
    }
    // A place stays in the list when its star is taken away, so that a wrong tap can be undone.
    val rows = remember { places.starred() }
    if (rows.isEmpty()) Text(stringResource(tab.empty))
    for (row in rows) {
        key(row.article.key) {
            PlaceItem(
                placeOf(row),
                { onOpen(row) },
                thumbnail,
                note = "".takeUnless { hasPosition },
                imageSize = DpSize(76.dp, 56.dp),
            ) { star(row) }
        }
    }
}
