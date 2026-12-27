package app.wikaiwalk.photo

import android.net.Uri
import android.util.LruCache
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.R
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiException
import app.wikaiwalk.core.ai.Picture
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.photo.Guess
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.PhotoFinder
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.photo.asText
import app.wikaiwalk.core.photo.yourPlaceOf
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.settings.Toast
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A page about one photo. It lies over the page from which it was opened. */
data class PhotoPage(val id: Long, /** Asks for its place. Otherwise it shows the photo. */ val isAsking: Boolean)

/** How far the search for the place on a photo is. */
sealed interface Look {
    data object NotAsked : Look

    /** The user knows better than the AI. */
    data object ChooseYourself : Look
    data object Looking : Look
    data class Done(val guess: Guess) : Look
    data class Failed(val why: AiException) : Look

    /** The photo is gone, or no photo at all. */
    data object NoPicture : Look
}

/** Null [picture] with [isGone] means that the photo was deleted outside of the app. */
data class ShownPhoto(val picture: ImageBitmap? = null, val isGone: Boolean = false)

sealed interface PhotoSheet {
    /** Camera or gallery. The new photo is for [place], or for one that is still to be found. */
    data class Add(val place: YourPlace?) : PhotoSheet
    data class Remove(val photo: Photo) : PhotoSheet
    data class Problem(@param:StringRes val title: Int, @param:StringRes val text: Int) : PhotoSheet
}

/** Takes photos, finds out which place they show, and keeps them with that place. */
class PhotoViewModel(
    private val photos: Photos,
    private val files: PhotoFiles,
    private val finder: PhotoFinder,
    private val clock: WallClock,
    private val background: CoroutineContext,
    private val memory: SavedStateHandle,
) : ViewModel() {
    val all: StateFlow<List<Photo>> = photos.all
    val service get() = finder.service

    var page by mutableStateOf(memory.get<Long>(PAGE)?.let { PhotoPage(it, memory[IS_ASKING] ?: false) })
        private set
    var sheet by mutableStateOf<PhotoSheet?>(null)
        private set
    var look by mutableStateOf<Look>(Look.NotAsked)
        private set

    /** For the line at the bottom of the screen. */
    var news by mutableStateOf<Toast?>(null)

    private fun show(next: PhotoPage?) {
        looking?.cancel()
        look = Look.NotAsked
        page = next
        memory[PAGE] = next?.id
        memory[IS_ASKING] = next?.isAsking
    }

    fun open(photo: Photo) = show(PhotoPage(photo.id, isAsking = false))

    /** The user swipes to another one of the same place. */
    fun onShown(photo: Photo) {
        if (page?.isAsking == false && page?.id != photo.id) open(photo)
    }

    fun askForPlace(photo: Photo) = show(PhotoPage(photo.id, isAsking = true))

    fun close() = show(null)

    /** For example after a restart, when its file could not be read. */
    fun closeIfGone() {
        if (page != null && all.value.none { it.id == page?.id }) close()
    }

    /** From the place of a photo back to the photo, if it has one already. */
    fun leaveQuestion(photo: Photo) {
        when {
            look != Look.NotAsked -> {
                looking?.cancel()
                look = Look.NotAsked
            }
            photo.place != null -> open(photo)
            else -> keep()
        }
    }

    /** Without a place, or with the one it had. It waits in the gallery of the app. */
    fun keep() {
        close()
        news = Toast(R.string.toast_photo_kept)
    }

    fun openSheet(next: PhotoSheet) {
        memory[REPLACED] = null
        sheet = next
    }

    fun closeSheet() {
        memory[REPLACED] = null
        sheet = null
    }

    /** Null when the phone can't do it, and then a message says so. */
    fun forCamera(place: YourPlace?): Uri? {
        expect(place)
        return files.forCamera().also { if (it == null) onFailed() }
    }

    /** Android may end the app while the camera or the photo picker is open, so this is saved. */
    fun expect(place: YourPlace?) {
        sheet = null
        memory[TARGET] = place?.asText()
    }

    fun onNoCamera() {
        sheet = PhotoSheet.Problem(R.string.photo_no_camera_title, R.string.photo_no_camera)
    }

    private fun onFailed() {
        sheet = PhotoSheet.Problem(R.string.photo_failed_title, R.string.photo_failed)
    }

    /** The user has come back from the camera, with a photo if it [isTaken]. */
    fun onCamera(isTaken: Boolean) {
        if (isTaken) add { listOfNotNull(files.keep()) } else memory[REPLACED] = null
    }

    /** Empty when the user has chosen none. */
    fun onChosen(chosen: List<Uri>) {
        if (chosen.isNotEmpty()) add { files.hold(chosen) } else memory[REPLACED] = null
    }

    private fun add(find: () -> List<NewPhoto>) {
        val place = memory.get<String>(TARGET)?.let(::yourPlaceOf)
        val replaced = memory.get<Long>(REPLACED)
        memory[REPLACED] = null
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { find() }
            val added = withContext(background) {
                if (found.isEmpty()) emptyList() else photos.add(found, place).also { new -> replaced?.takeIf { old -> new.none { it.id == old } }?.let(photos::remove) }
            }
            when {
                added.isEmpty() -> onFailed()
                place != null -> news = Toast(if (added.size == 1) R.string.toast_photo_saved else R.string.toast_photos_saved)
                // It can be a photo that has its place already.
                else -> added.first().let { if (it.place == null) askForPlace(it) else open(it) }
            }
        }
    }

    /** The one before showed nothing. It stays in the gallery of the phone. */
    fun takeAnother(photo: Photo) {
        openSheet(PhotoSheet.Add(null))
        memory[REPLACED] = photo.id.takeIf { photo.place == null }
    }

    private var looking: Job? = null

    /** The only way for a photo to leave the phone, and only after a tap. [position] itself stays here. */
    fun askAi(photo: Photo, places: List<Place>, position: Position?) {
        looking?.cancel()
        look = Look.Looking
        val here = position?.takeIf { photo.isOwn && clock.epochMillis() - photo.takenAtMillis in 0..JUST_NOW_MILLIS }
        looking = viewModelScope.launch {
            val jpeg = withContext(Dispatchers.IO) { files.load(photo.address, AI_SIDE)?.asJpeg() }
            look = if (jpeg == null) Look.NoPicture else try {
                Look.Done(withContext(background) { finder.find(Picture(jpeg), places, here) })
            } catch (e: AiException) {
                Look.Failed(e)
            }
        }
    }

    fun chooseYourself() {
        looking?.cancel()
        look = Look.ChooseYourself
    }

    /** A photo without a place leads to its new one. One that had a place stays open, wherever the user came from. */
    fun give(photo: Photo, place: YourPlace) {
        photos.move(photo.id, place)
        if (photo.place == null) close() else open(photo)
        news = Toast(R.string.toast_photo_saved)
    }

    /** Only one that was taken with the app can be deleted from the phone too. */
    fun remove(photo: Photo, isDeletedFromPhone: Boolean) {
        sheet = null
        viewModelScope.launch {
            if (isDeletedFromPhone && !withContext(Dispatchers.IO) { files.delete(photo.address) }) {
                sheet = PhotoSheet.Problem(R.string.photo_not_deleted_title, R.string.photo_not_deleted)
                return@launch
            }
            // The next one of the same place, or back to where the user came from.
            val same = all.value.filter { it.isOf(photo.place) }
            val next = same.getOrNull(same.indexOfFirst { it.id == photo.id } + 1) ?: same.lastOrNull { it.id != photo.id }
            if (page?.id == photo.id) if (next == null) close() else open(next)
            withContext(background) { photos.remove(photo.id) }
            small.remove(photo.address)
            news = Toast(if (isDeletedFromPhone) R.string.toast_photo_deleted else R.string.toast_photo_removed)
        }
    }

    private val small = LruCache<String, ImageBitmap>(MOST_SMALL)

    /** For the lists. */
    suspend fun thumbnail(photo: Photo): ShownPhoto = small[photo.address]?.let { ShownPhoto(it) }
        ?: load(photo, SMALL_SIDE).also { shown -> shown.picture?.let { small.put(photo.address, it) } }

    /** For the whole screen. */
    suspend fun picture(photo: Photo): ShownPhoto = load(photo, SCREEN_SIDE)

    private suspend fun load(photo: Photo, side: Int): ShownPhoto =
        withContext(Dispatchers.IO) { files.load(photo.address, side) }?.asImageBitmap().let { ShownPhoto(it, isGone = it == null) }

    companion object {
        private const val PAGE = "photo"
        private const val IS_ASKING = "photo-asking"
        private const val TARGET = "photo-target"
        private const val REPLACED = "photo-replaced"

        /** Enough to recognise a building, and small enough for a slow network. */
        private const val AI_SIDE = 1024
        private const val SMALL_SIDE = 360
        private const val SCREEN_SIDE = 1600
        private const val MOST_SMALL = 60

        /** Within this time, the user is still where the photo was taken. */
        private const val JUST_NOW_MILLIS = 10 * 60_000L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as WikAiWalkApplication
                PhotoViewModel(app.photos, app.photoFiles, app.photoFinder, app.wallClock, app.background, createSavedStateHandle())
            }
        }
    }
}
