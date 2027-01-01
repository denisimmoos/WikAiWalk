package app.wikaiwalk.photo

import android.content.IntentSender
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
import app.wikaiwalk.core.photo.SoundFiles
import app.wikaiwalk.core.photo.SoundWorkshop
import app.wikaiwalk.core.photo.Sounds
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.photo.PhotoGroup
import app.wikaiwalk.core.photo.Thing
import app.wikaiwalk.core.photo.asText
import app.wikaiwalk.core.photo.closeTogether
import app.wikaiwalk.core.photo.postcardsOf
import app.wikaiwalk.core.photo.yourPlaceOf
import app.wikaiwalk.core.places.LookAround
import app.wikaiwalk.core.places.NameAdvice
import app.wikaiwalk.core.places.NameHelper
import app.wikaiwalk.core.places.NewNames
import app.wikaiwalk.core.places.OwnNames
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.places.nearestFirst
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.settings.Toast
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PhotoPart {
    /** Large, on a dark page. */
    Photo,

    /** "What is this?" */
    Question,

    /** The card of the object on it. */
    Object,
}

/** A page about one photo. It lies over the page from which it was opened. */
data class PhotoPage(val id: Long, val part: PhotoPart, /** The way back leads to the photo first. */ val isFromPhoto: Boolean = false)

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

/** A photo on the full screen, with the [picture] that was already there. */
class FullPhoto(val id: Long, val picture: ImageBitmap)

/** The sights around the spot where a photo was taken, the nearest first. */
data class AroundPhoto(val places: List<Place> = emptyList(), val isSearching: Boolean = true, val isFailed: Boolean = false)

/** From the user. Null while it has none. */
internal val Photo.ownName get() = thing?.takeIf { isUnknown }?.name?.ifEmpty { null }

/** What the AI says about the name of a place. */
sealed interface NameHelp {
    data object NotAsked : NameHelp
    data object Asking : NameHelp
    data class Done(val advice: NameAdvice) : NameHelp
    data class Failed(val why: AiException) : NameHelp
}

sealed interface PhotoSheet {
    /** Camera or gallery. The new photo is for [place], or for one that is still to be found. */
    data class Add(val place: YourPlace?) : PhotoSheet
    /** One, or several that are ticked. */
    data class Remove(val photos: List<Photo>) : PhotoSheet
    /** Asks before the sound of this photo is deleted. */
    data class RemoveSound(val photo: Photo) : PhotoSheet
    /** Which of the sounds go along with the [photos]. */
    data class Sounds(val photos: List<Photo>, val withSound: List<Photo>) : PhotoSheet
    /** Drawn and ready, to look at before they are sent together with the [photos]. */
    data class Postcards(
        val cards: List<ReadyPostcard>,
        /** Empty when the postcard goes alone. */
        val photos: List<Photo>,
        val time: Long,
        /** Those whose sound can go along. For a single postcard, the photo on it. */
        val withSound: List<Photo> = emptyList(),
    ) : PhotoSheet
    /** The [found] name is that of OpenStreetMap, if it has another one. */
    data class Name(val article: Article, val found: String?) : PhotoSheet
    /** The user names a photo that nobody else knows. */
    data class OwnName(val photo: Photo) : PhotoSheet
    /** The user says when it was taken. */
    data class Date(val photo: Photo) : PhotoSheet
    data class Problem(@param:StringRes val title: Int, @param:StringRes val text: Int) : PhotoSheet
}

/** For the share menu of the phone. The links of the [postcard] go along when it is the only picture. */
data class Outgoing(val pictures: List<Uri>, val postcard: ReadyPostcard? = null, /** How many of them are videos. */ val videos: Int = 0)

/** Takes photos, finds out which place they show, and keeps them with that place. */
class PhotoViewModel(
    private val photos: Photos,
    private val files: PhotoFiles,
    private val finder: PhotoFinder,
    private val lookAround: LookAround,
    private val clock: WallClock,
    private val background: CoroutineContext,
    private val memory: SavedStateHandle,
    private val postcardTexts: PostcardTexts,
    private val sounds: Sounds,
    private val soundFiles: SoundFiles,
    private val workshop: SoundWorkshop,
    private val names: OwnNames,
    private val newNames: NewNames,
    private val nameHelper: NameHelper,
    /** Finds out the weather for a photo that was just taken there. It goes on when the page is closed. */
    private val noteWeather: (Photo, Spot?) -> Unit = { _, _ -> },
) : ViewModel() {
    val all: StateFlow<List<Photo>> = photos.all
    val service get() = finder.service

    var page by mutableStateOf(memory.get<Long>(PAGE)?.let { PhotoPage(it, memory[PART] ?: PhotoPart.Photo, memory[IS_FROM_PHOTO] ?: false) })
        private set
    var sheet by mutableStateOf<PhotoSheet?>(null)
        private set
    var look by mutableStateOf<Look>(Look.NotAsked)
        private set

    /** For the line at the bottom of the screen. */
    var news by mutableStateOf<Toast?>(null)

    /** The ids of the photos to share or to remove. Null while the user doesn't choose any. */
    var chosen by mutableStateOf(memory.get<LongArray>(CHOSEN)?.toSet())
        private set
    /** What came from the camera or the phone just now, for whoever has asked for it. */
    var added by mutableStateOf(emptyList<Photo>())
    var isPreparing by mutableStateOf(false)
        private set

    /** The ids of the photos whose sound goes along. */
    var tickedSounds by mutableStateOf(emptySet<Long>())
        private set

    /** Of all videos that are being made, from 0 to 100. Null while there are none. */
    var videoProgress by mutableStateOf<Int?>(null)
        private set

    /** Copies that wait for the share menu of the phone. */
    var outgoing by mutableStateOf<Outgoing?>(null)
        private set

    /** The ids of the photos that a swipe shows. Null for all that belong together by themselves. */
    private var group: Set<Long>? = memory.get<LongArray>(GROUP)?.toSet()
        set(value) {
            field = value
            memory[GROUP] = value?.toLongArray()
        }

    /** The user looks at the spot of the photo on the main map. The [page] waits as it is. */
    var isOnMap by mutableStateOf(false)
        private set
    private var isFromGallery = false

    fun goToMap(isFromGallery: Boolean) {
        this.isFromGallery = isFromGallery
        isOnMap = true
    }

    /** Whether the user came from the gallery. */
    fun leaveMap(): Boolean {
        isOnMap = false
        return isFromGallery
    }

    /** Kept here, because a turned phone has another layout. */
    var full by mutableStateOf<FullPhoto?>(null)
        private set

    fun openFull(photo: Photo, picture: ImageBitmap) {
        full = FullPhoto(photo.id, picture)
    }

    fun closeFull() {
        full = null
    }

    private fun show(next: PhotoPage?) {
        isOnMap = false
        full = null
        looking?.cancel()
        if (next == null) group = null
        stopSharing()
        look = Look.NotAsked
        page = next
        memory[PAGE] = next?.id
        memory[PART] = next?.part
        memory[IS_FROM_PHOTO] = next?.isFromPhoto
    }

    fun open(photo: Photo) = show(PhotoPage(photo.id, PhotoPart.Photo))

    /** From the gallery, where it stands in a [group]. */
    fun open(photo: Photo, group: List<Photo>) {
        this.group = if (isCloseTogether) group.map { it.id }.toSet() else null
        open(photo)
    }

    /** The photos beside this one, and the [photo] itself. */
    fun besides(photo: Photo): List<Photo> {
        val ids = group?.takeIf { photo.id in it }
        return all.value.filter { if (ids == null) it.isWith(photo) else it.id in ids }
    }

    /** The user swipes to another one of the same place or group. */
    fun onShown(photo: Photo) {
        if (page?.part == PhotoPart.Photo && page?.id != photo.id) open(photo)
    }

    fun askForPlace(photo: Photo) = show(PhotoPage(photo.id, PhotoPart.Question))

    /** The card of its object. */
    fun openObject(photo: Photo) = show(PhotoPage(photo.id, PhotoPart.Object, isFromPhoto = page?.id == photo.id && page?.part == PhotoPart.Photo))

    /** For the story that is told right now. False when its photo was removed. */
    fun openObject(article: Article): Boolean {
        val photo = all.value.firstOrNull { it.thing?.article?.key == article.key } ?: return false
        openObject(photo)
        return true
    }

    fun leaveObject(photo: Photo) = if (page?.isFromPhoto == true) open(photo) else close()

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
            photo.isOpen -> keep()
            else -> open(photo)
        }
    }

    /** Without a place, or with the one it had. It waits in the gallery of the app. */
    fun keep() {
        close()
        news = Toast(R.string.toast_photo_kept)
    }

    fun openSheet(next: PhotoSheet) {
        memory[REPLACED] = null
        forgetNames()
        sheet = next
        if (next is PhotoSheet.Name) naming = viewModelScope.launch { otherNames = nameHelper.others(next.article) }
    }

    fun closeSheet() {
        if (sheet is PhotoSheet.Postcards || sheet is PhotoSheet.Sounds) stopSharing()
        forgetNames()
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

    /** The user has come back from the camera, with a photo if it [isTaken]. [position] is where the phone is, if that is known. */
    fun onCamera(isTaken: Boolean, position: Position? = null) {
        val at = position?.takeIf { it.accuracyMeters <= EXACT_ENOUGH_METERS }?.let { Spot.of(it.latitude, it.longitude) }
        val nearby = position?.takeIf { it.accuracyMeters <= SAME_WEATHER_METERS }?.let { Spot.of(it.latitude, it.longitude) }
        if (isTaken) add({ photo -> noteWeather(photo, nearby ?: photo.spot) }) { listOfNotNull(files.keep()?.copy(takenAt = at)) } else memory[REPLACED] = null
    }

    /** Empty when the user has chosen none. */
    fun onChosen(chosen: List<Uri>) {
        if (chosen.isNotEmpty()) add { files.hold(chosen) } else memory[REPLACED] = null
    }

    private fun add(onAdded: (Photo) -> Unit = {}, find: () -> List<NewPhoto>) {
        val place = memory.get<String>(TARGET)?.let(::yourPlaceOf)
        val replaced = memory.get<Long>(REPLACED)
        memory[REPLACED] = null
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { find() }
            val added = withContext(background) {
                if (found.isEmpty()) emptyList() else photos.add(found, place).also { new ->
                    photos.all.value.firstOrNull { old -> old.id == replaced && new.none { it.id == old.id } }?.let {
                        photos.remove(it.id)
                        sounds.forget(listOf(it))
                    }
                }
            }
            added.forEach(onAdded)
            this@PhotoViewModel.added = added
            when {
                added.isEmpty() -> onFailed()
                place != null -> news = Toast(if (added.size == 1) R.string.toast_photo_saved else R.string.toast_photos_saved)
                // It can be a photo that has its place already.
                else -> added.first().let { if (it.isOpen) askForPlace(it) else open(it) }
            }
        }
    }

    /** The one before showed nothing. It stays in the gallery of the phone. */
    fun takeAnother(photo: Photo) {
        openSheet(PhotoSheet.Add(null))
        memory[REPLACED] = photo.id.takeIf { photo.isOpen }
    }

    fun select(first: Photo?) = choose(setOfNotNull(first?.id))

    fun tick(photo: Photo) {
        val before = chosen ?: return
        choose(if (photo.id in before) before - photo.id else before + photo.id)
    }

    /** All of one place, or none of them when all are chosen already. */
    fun tickAll(album: List<Photo>) {
        val before = chosen ?: return
        val ids = album.map { it.id }.toSet()
        choose(if (before.containsAll(ids)) before - ids else before + ids)
    }

    fun stopSelecting() = choose(null)

    private fun choose(next: Set<Long>?) {
        stopSharing()
        chosen = next
        memory[CHOSEN] = next?.toLongArray()
    }

    private var sharing: Job? = null

    private fun stopSharing() {
        sharing?.cancel()
        isPreparing = false
        videoProgress = null
    }

    fun tickSound(photo: Photo) {
        if (!isPreparing) tickedSounds = if (photo.id in tickedSounds) tickedSounds - photo.id else tickedSounds + photo.id
    }

    /** All of them, or none when all are ticked already. */
    fun tickAllSounds(withSound: List<Photo>) {
        val ids = withSound.map { it.id }.toSet()
        if (!isPreparing) tickedSounds = if (tickedSounds.containsAll(ids)) emptySet() else ids
    }

    /** If there are sounds, the user first says which of them go along. */
    fun share(wanted: List<Photo>) {
        if (wanted.isEmpty() || isPreparing) return
        val withSound = sounds.of(wanted)
        tickedSounds = withSound.map { it.id }.toSet()
        if (withSound.isEmpty()) send(wanted) else sheet = PhotoSheet.Sounds(wanted, withSound)
    }

    fun shareWithSounds() {
        send((sheet as? PhotoSheet.Sounds)?.photos ?: return)
    }

    /** Makes the copies one by one, because each needs much memory. */
    private fun send(wanted: List<Photo>) {
        if (isPreparing) return
        isPreparing = true
        val time = clock.epochMillis()
        sharing = viewModelScope.launch {
            val copies = copiesOf(wanted, time)
            isPreparing = false
            sheet = null
            if (copies.addresses.isEmpty()) {
                sheet = PhotoSheet.Problem(R.string.photo_not_shared_title, R.string.photo_not_shared)
                return@launch
            }
            tellMissing(copies, wanted.size)
            outgoing = Outgoing(copies.addresses, videos = copies.videos)
        }
    }

    private class Copies(val addresses: List<Uri>, val videos: Int, val hasLostSound: Boolean)

    private fun tellMissing(copies: Copies, wanted: Int) {
        if (copies.addresses.size < wanted) news = Toast(R.string.toast_photos_missing)
        else if (copies.hasLostSound) news = Toast(R.string.toast_sound_not_shared)
    }

    /** A photo whose sound goes along becomes a video. If the phone can't make it, the photo goes alone. */
    private suspend fun copiesOf(wanted: List<Photo>, time: Long, exceptFor: Set<Long> = emptySet()): Copies {
        val withSound = wanted.filter { it.id in tickedSounds && it.id !in exceptFor }
        var videos = 0
        val addresses = wanted.mapIndexedNotNull { index, photo ->
            val video = if (photo !in withSound) null else videoOf(photo, photo.address, time, index + 1) {
                videoProgress = (withSound.indexOf(photo) * 100 + it) / withSound.size
            }
            if (video != null) videos++
            video ?: withContext(Dispatchers.IO) { files.copy(photo.address, time, index + 1) }
        }
        videoProgress = null
        return Copies(addresses, videos, hasLostSound = videos < withSound.size)
    }

    /** Shows the [picture] while the sound of the [photo] plays. */
    private suspend fun videoOf(photo: Photo, picture: String, time: Long, number: Int, onProgress: (Int) -> Unit): Uri? {
        // It can have got a better file since the sheet was opened.
        val sound = all.value.firstOrNull { it.id == photo.id }?.sound?.takeIf { soundFiles.isThere(it.file) } ?: return null
        val video = withContext(Dispatchers.IO) { files.forVideo(time, number) } ?: return null
        onProgress(0)
        return video.address.takeIf { workshop.video(picture, soundFiles.of(sound.file), sound.seconds, video.file, onProgress) }
    }

    /** One for each place, made from the photo that was ticked first there. Then a sheet shows them. */
    fun preparePostcards(wanted: List<Photo>) {
        if (wanted.isEmpty() || isPreparing) return
        isPreparing = true
        val time = clock.epochMillis()
        val order = chosen.orEmpty().withIndex().associate { (index, id) -> id to index }
        val plans = postcardsOf(wanted.sortedBy { order[it.id] ?: Int.MAX_VALUE }, names.names.value)
        sharing = viewModelScope.launch {
            val cards = withContext(background) { postcardTexts.of(plans) }.mapIndexedNotNull { index, (plan, text) ->
                withContext(Dispatchers.IO) {
                    // The first one that is still on the phone.
                    plan.photos.firstNotNullOfOrNull { photo ->
                        files.postcard(photo.address, text.copy(moment = text.moment.copy(millis = photo.takenAtMillis.takeUnless { photo.isUndated }, weather = photo.weather)), time, index + 1)?.let { ReadyPostcard(it, plan.title, plan.mapLink, photo) }
                    }
                }
            }
            isPreparing = false
            val photos = wanted.takeIf { it.size > 1 }.orEmpty()
            val withSound = sounds.of(photos.ifEmpty { cards.map { it.photo } })
            tickedSounds = withSound.map { it.id }.toSet()
            sheet = if (cards.isEmpty()) PhotoSheet.Problem(R.string.postcard_failed_title, R.string.postcard_failed)
            else PhotoSheet.Postcards(cards, photos, time, withSound)
            if (cards.isNotEmpty() && cards.size < plans.size) news = Toast(R.string.toast_postcards_missing)
        }
    }

    /** All that the sheet shows. */
    fun sharePostcards() {
        val ready = sheet as? PhotoSheet.Postcards ?: return
        if (isPreparing) return
        isPreparing = true
        sharing = viewModelScope.launch {
            // The sound plays on the postcard of its photo. Nobody needs it twice, so the photo then stays a picture.
            val onCards = ready.cards.map { it.photo }.filter { it.id in tickedSounds }
            val copies = copiesOf(ready.photos, ready.time, exceptFor = onCards.map { it.id }.toSet())
            val videos = ready.cards.mapIndexed { index, card ->
                if (card.photo !in onCards) null else videoOf(card.photo, card.address.toString(), ready.time, ready.photos.size + index + 1) {
                    videoProgress = (onCards.indexOf(card.photo) * 100 + it) / onCards.size
                }
            }
            videoProgress = null
            isPreparing = false
            sheet = null
            val made = videos.count { it != null }
            tellMissing(Copies(copies.addresses, copies.videos, copies.hasLostSound || made < onCards.size), ready.photos.size)
            outgoing = Outgoing(copies.addresses + ready.cards.mapIndexed { index, card -> videos[index] ?: card.address }, ready.cards.singleOrNull(), copies.videos + made)
        }
    }

    /** For the sheet. */
    suspend fun postcard(card: ReadyPostcard): ShownPhoto =
        withContext(Dispatchers.IO) { files.load(card.address.toString(), SCREEN_SIDE) }?.asImageBitmap().let { ShownPhoto(it, isGone = it == null) }

    /** Another name for its place that OpenStreetMap has. Null for an object, and when nobody knows one. */
    suspend fun newNameOf(photo: Photo): String? = photo.place?.article?.takeIf { photo.thing == null }?.let { newNames.of(it) }

    fun giveName(article: Article, name: String) {
        names.give(article, name)
        closeSheet()
    }

    /** It is saved on the phone, so it works without internet. */
    fun giveName(photo: Photo, name: String) {
        photos.nameByHand(photo.id, name)
        closeSheet()
    }

    fun giveDate(photo: Photo, millis: Long) {
        // The list is sorted by date, and the photo must stay open when it moves there.
        photos.giveDate(photo.id, millis)
        closeSheet()
    }

    /** For the sheet with the name, what Wikidata knows. */
    var otherNames by mutableStateOf(emptyList<String>())
        private set
    var nameHelp by mutableStateOf<NameHelp>(NameHelp.NotAsked)
        private set
    val searchesNames get() = nameHelper.isSearching
    private var naming: Job? = null
    private var askingForName: Job? = null

    /** The AI gets the [known] names and the text about the place, and only after a tap. */
    fun askForName(article: Article, known: List<String>) {
        askingForName?.cancel()
        nameHelp = NameHelp.Asking
        askingForName = viewModelScope.launch {
            nameHelp = try {
                NameHelp.Done(nameHelper.ask(article, known))
            } catch (e: AiException) {
                NameHelp.Failed(e)
            }
        }
    }

    private fun forgetNames() {
        naming?.cancel()
        askingForName?.cancel()
        otherNames = emptyList()
        nameHelp = NameHelp.NotAsked
    }

    /** The share menu is open. */
    fun onShared() {
        outgoing = null
        stopSelecting()
    }

    /** Null for a photo of just now, because then the places around the user are the right ones. */
    fun spotOf(photo: Photo): Spot? = photo.spot?.takeUnless { photo.isOfNow }

    private val Photo.isOfNow get() = isOwn && clock.epochMillis() - takenAtMillis in 0..JUST_NOW_MILLIS

    /** Asks Wikipedia, and again after a failure, as long as somebody looks. */
    fun around(spot: Spot): Flow<AroundPhoto> = lookAround.at(flowOf(spot.position)).map { found ->
        val places = nearestFirst(found.articles, spot.latitude, spot.longitude, found.sights)
        AroundPhoto(places, isSearching = places.isEmpty() && (found.nearby.articles == null && found.nearby.problem == null || found.nearby.searching), isFailed = found.nearby.problem != null)
    }.flowOn(background)

    private var looking: Job? = null

    /** The only way for a photo to leave the phone, and only after a tap. [position] itself stays here. */
    fun askAi(photo: Photo, places: List<Place>, position: Position?) {
        looking?.cancel()
        look = Look.Looking
        // The user may have walked on since then, so where the photo was taken counts first.
        val here = (photo.takenAt ?: photo.spot)?.position ?: position?.takeIf { photo.isOfNow }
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

    /** The AI was wrong, or doesn't know it. */
    fun somethingElse() {
        look = Look.Done(Guess.Unknown(isObject = true))
    }

    /** The user says that it is this [thing], and its card opens. */
    fun give(photo: Photo, thing: Thing) {
        photos.name(photo.id, thing)
        show(PhotoPage(photo.id, PhotoPart.Object))
    }

    /** Among the objects, with [what] the AI has seen. A name from the user stays. */
    fun keepWithoutName(photo: Photo, what: String) {
        photos.name(photo.id, Thing(photo.ownName.orEmpty(), about = what))
        keep()
    }

    /** A photo without a place leads to its new one. One that had a place stays open, wherever the user came from. */
    fun give(photo: Photo, place: YourPlace) {
        photos.move(photo.id, place)
        if (photo.isOpen) close() else open(photo)
        news = Toast(R.string.toast_photo_saved)
    }

    /** Those that can be deleted from the phone too. Android asks the user before it deletes one that another app has made. */
    fun mayDelete(photo: Photo): Boolean = photo.isOwn || files.mayAskToDelete(photo.address)

    /** Android's question whether photos may be deleted. It waits until the screen shows it. */
    var deleteQuestion by mutableStateOf<IntentSender?>(null)
        private set

    fun onDeleteQuestionShown() {
        deleteQuestion = null
    }

    /**
     * Those that can't be deleted from the phone leave just the app. One that the phone doesn't let go stays here as well,
     * and stays ticked.
     */
    fun remove(wanted: List<Photo>, isDeletedFromPhone: Boolean) {
        sheet = null
        viewModelScope.launch {
            // Also one that can't be opened. It may still be on the phone, and nobody should think that it was deleted.
            val asked = if (isDeletedFromPhone) wanted.filter { !it.isOwn && mayDelete(it) } else emptyList()
            if (asked.isEmpty()) return@launch finishRemoving(wanted, isDeletedFromPhone)
            val question = withContext(Dispatchers.IO) { files.deleteQuestion(asked.map { it.address }) } ?: return@launch tellNotDeleted(wanted.size)
            // Nothing leaves before the answer, and Android may end the app while it asks.
            memory[DELETING] = wanted.map { it.id }.toLongArray()
            deleteQuestion = question
        }
    }

    /** The user has answered Android's question. Without a yes, everything stays as it was. */
    fun onDeleteAnswer(isYes: Boolean) {
        val ids = memory.remove<LongArray>(DELETING) ?: return
        val wanted = all.value.filter { it.id in ids }
        if (wanted.isEmpty()) return
        if (isYes) viewModelScope.launch { finishRemoving(wanted, isDeletedFromPhone = true) } else news = Toast(R.string.toast_photo_not_removed)
    }

    /** What is deleted from the phone must leave the list too, also when the user closes the app meanwhile. */
    private suspend fun finishRemoving(wanted: List<Photo>, isDeletedFromPhone: Boolean) = withContext(NonCancellable) {
        val gone = if (!isDeletedFromPhone) wanted else withContext(Dispatchers.IO) { wanted.filter { if (it.isOwn) files.delete(it.address) else !mayDelete(it) || !files.isThere(it.address) } }
        val ids = gone.map { it.id }.toSet()
        gone.firstOrNull { it.id == page?.id }?.let { leave(it, ids) }
        withContext(background) {
            photos.remove(ids)
            sounds.forget(gone)
        }
        gone.forEach { small.remove(it.address) }
        chosen?.let { before -> choose((before - ids).ifEmpty { null }) }
        if (gone.size < wanted.size) tellNotDeleted(wanted.size)
        else news = Toast(if (isDeletedFromPhone && wanted.any(::mayDelete)) R.string.toast_photo_deleted else R.string.toast_photo_removed)
    }

    private fun tellNotDeleted(wanted: Int) {
        sheet = if (wanted == 1) PhotoSheet.Problem(R.string.photo_not_deleted_title, R.string.photo_not_deleted)
        else PhotoSheet.Problem(R.string.photos_not_deleted_title, R.string.photos_not_deleted)
    }

    /** The photos stay, and only what was to be heard goes. */
    fun removeSounds(wanted: List<Photo>) {
        sheet = null
        val withSound = wanted.filter { it.sound != null }
        withSound.forEach(sounds::remove)
        if (chosen != null) stopSelecting()
        news = Toast(if (withSound.size == 1) R.string.toast_sound_removed else R.string.toast_sounds_removed)
    }

    /** To the next one of the same place or group, or back to where the user came from. */
    private fun leave(photo: Photo, gone: Set<Long>) {
        val same = besides(photo)
        val next = same.drop(same.indexOfFirst { it.id == photo.id } + 1).firstOrNull { it.id !in gone } ?: same.lastOrNull { it.id !in gone }
        if (next == null) close() else open(next)
    }

    /** How the gallery is sorted: by place, or by where the photos were taken. */
    var isCloseTogether by mutableStateOf(memory[IS_CLOSE_TOGETHER] ?: false)
        private set

    fun sort(isCloseTogether: Boolean) {
        this.isCloseTogether = isCloseTogether
        memory[IS_CLOSE_TOGETHER] = isCloseTogether
    }

    /** On the phone alone. [known] sights give a name to a group that has none. */
    suspend fun groups(all: List<Photo>, user: Position?, known: List<Article>): List<PhotoGroup> =
        withContext(background) { all.closeTogether(user?.let { Spot(it.latitude, it.longitude) }, known, names.names.value) }

    private val small = LruCache<String, ImageBitmap>(MOST_SMALL)

    /** For the lists. */
    suspend fun thumbnail(photo: Photo): ShownPhoto = small[photo.address]?.let { ShownPhoto(it) }
        ?: load(photo, SMALL_SIDE).also { shown -> shown.picture?.let { small.put(photo.address, it) } }

    /** For the whole screen. */
    suspend fun picture(photo: Photo): ShownPhoto = load(photo, SCREEN_SIDE)

    /** For zooming in. Null when the photo is gone, or when the phone has too little memory for it. */
    suspend fun sharpPicture(photo: Photo): ImageBitmap? = load(photo, SHARP_SIDE).picture

    private suspend fun load(photo: Photo, side: Int): ShownPhoto =
        withContext(Dispatchers.IO) { files.load(photo.address, side) }?.asImageBitmap().let { ShownPhoto(it, isGone = it == null) }

    companion object {
        private const val PAGE = "photo"
        private const val PART = "photo-part"
        private const val IS_FROM_PHOTO = "photo-from-photo"
        private const val GROUP = "photo-group"
        private const val IS_CLOSE_TOGETHER = "photos-close-together"
        private const val CHOSEN = "photos-chosen"
        private const val TARGET = "photo-target"
        private const val REPLACED = "photo-replaced"
        private const val DELETING = "photos-deleting"

        /** Enough to read a sign, and small enough for a slow network. */
        private const val AI_SIDE = 1400

        /** Otherwise the photo could stand with those of another place. */
        private const val EXACT_ENOUGH_METERS = 100.0

        /** For the weather, a rough position is enough. */
        private const val SAME_WEATHER_METERS = 5000.0
        private const val SMALL_SIDE = 360
        private const val SCREEN_SIDE = 1600

        /** Every point of a photo with twelve million of them, as most phones take them. */
        private const val SHARP_SIDE = 4096
        private const val MOST_SMALL = 60

        /** Within this time, the user is still where the photo was taken. */
        private const val JUST_NOW_MILLIS = 10 * 60_000L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as WikAiWalkApplication
                PhotoViewModel(app.photos, app.photoFiles, app.photoFinder, app.lookAround, app.wallClock, app.background, createSavedStateHandle(), app.postcardTexts, app.sounds, app.soundFiles, app.soundWorkshop, app.ownNames, app.newNames, app.nameHelper, app::noteWeather)
            }
        }
    }
}
