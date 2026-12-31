package app.wikaiwalk.map

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.MainActivity
import app.wikaiwalk.Pages
import app.wikaiwalk.core.places.heard
import app.wikaiwalk.photo.PhotoPages
import app.wikaiwalk.photo.PhotoSheet

/** "Your places", and several of them to remove from "Heard". */
internal class YourPlacesPages(activity: MainActivity) : Pages(activity) {
    @Composable
    fun YourPlaces() {
        val places by map.saved.collectAsStateWithLifecycle()
        YourPlacesScreen(
            places,
            map::placeOf,
            hasPosition = map.position != null,
            map::thumbnail,
            onOpen = {
                options.close()
                map.show(it)
            },
            onStar = map::star,
            onClose = options::close,
            HeardActions(heard::remove, heard::select, heard::undo, heard::forgetUndo),
            removed = heard.removed,
            onAddPhoto = { photos.openSheet(PhotoSheet.Add(null)) },
            gallery = photos.all.collectAsStateWithLifecycle().value.takeIf { it.isNotEmpty() }?.let { all -> { activity.photoPages.Photos(all) } },
            tours = { activity.tourPages.History() },
        )
    }

    /** Lies over [YourPlaces], like [app.wikaiwalk.photo.PhotoPages.SelectPhotos]. */
    @Composable
    fun SelectHeard() {
        BackHandler(onBack = heard::stopSelecting)
        val places = map.saved.collectAsStateWithLifecycle().value.heard()
        SelectHeardScreen(
            places, heard.chosen.orEmpty(), map::placeOf, map::thumbnail,
            SelectHeardActions(heard::tick, { heard.tickAll(places) }, heard::remove, heard::stopSelecting),
        )
    }
}
