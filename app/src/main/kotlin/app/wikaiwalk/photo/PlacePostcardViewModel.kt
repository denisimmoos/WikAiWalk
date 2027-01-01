package app.wikaiwalk.photo

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.R
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.asText
import app.wikaiwalk.core.photo.mapLinkOf
import app.wikaiwalk.core.photo.postcardOf
import app.wikaiwalk.core.photo.readLinkOf
import app.wikaiwalk.core.photo.spotOf
import app.wikaiwalk.core.photo.yourPlaceOf
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.voice.StoryOrigin
import app.wikaiwalk.core.voice.ToldStory
import app.wikaiwalk.core.weather.Weather
import app.wikaiwalk.legal.README
import app.wikaiwalk.map.MapCredits
import app.wikaiwalk.sound.lengthText
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the user has chosen for the postcard of a place. */
data class PlaceWish(
    val place: YourPlace,
    /** Null for the guide who waves. */
    val photo: Photo? = null,
    /** The guide tells the story. */
    val hasStory: Boolean = true,
    /** What the guide tells. Null until the user has listened to the place. */
    val story: ToldStory? = null,
    /** There is no [story], but another profile has told one. */
    val isFromOther: Boolean = false,
) {
    val told: ToldStory? get() = story?.takeIf { hasStory }
}

/** How far the voice or the video is. */
sealed interface Making {
    data class Voice(val part: Int, val of: Int) : Making
    data class Video(val percent: Int) : Making
}

class OutgoingPlace(val address: Uri, val isVideo: Boolean, val text: String)

/** Makes a postcard of a place: asks for a picture, shows what will be sent, and lets the guide tell the story once more. */
class PlacePostcardViewModel(private val app: WikAiWalkApplication, private val memory: SavedStateHandle) : ViewModel() {
    /** Null while no postcard is made. Android may end the app while the camera is open, so most of it is saved. */
    var wish by mutableStateOf(memory.get<String>(PLACE)?.let(::yourPlaceOf)?.let { place -> PlaceWish(place, photo = app.photos.all.value.firstOrNull { it.id == memory[PHOTO] }) })
        private set

    /** The question for a picture is open. Behind it is the place, or the postcard when it was there before. */
    var isAsking by mutableStateOf(memory[IS_ASKING] ?: false)
        private set

    /** The user has answered the question once, so there is a postcard to look at. */
    var isShown by mutableStateOf(memory[IS_SHOWN] ?: false)
        private set

    /** Exactly what is sent. */
    var card by mutableStateOf<Bitmap?>(null)
        private set
    var hasFailed by mutableStateOf(false)
        private set
    var making by mutableStateOf<Making?>(null)
        private set

    /** The guide can't tell it now, or the phone can't make a video. The picture alone still works. */
    var hasLostVoice by mutableStateOf(false)
        private set
    var isPlaying by mutableStateOf(false)
        private set

    /** The length of the story, once it is spoken. */
    var seconds by mutableStateOf<Int?>(null)
        private set
    var outgoing by mutableStateOf<OutgoingPlace?>(null)

    private var work: Job? = null
    private var map: Bitmap? = null
    private var text: PostcardText? = null
    private var openedAtMillis = memory[OPENED_AT] ?: 0L
    private var weather: Weather? = null
    private var hasAskedWeather = false

    /** What [card] shows. */
    private var drawn by mutableStateOf<Any?>(null)
    val isReady: Boolean get() = card != null && !hasFailed && making == null && drawn == wish?.looks()

    /** Here, and not only on the phone's list of files. */
    private val folder = File(app.cacheDir, "postcard")
    private val sound = File(folder, "story.wav")

    /** Of which story and which voice [sound] is. */
    private var spoken: ToldStory? = null

    /** All that changes the picture. */
    private fun PlaceWish.looks() = listOf(photo, told, seconds.takeIf { told != null }, app.ownNames.names.value)

    fun open(place: YourPlace) {
        close()
        wish = PlaceWish(place)
        openedAtMillis = app.wallClock.epochMillis()
        memory[PLACE] = place.asText()
        memory[OPENED_AT] = openedAtMillis
        ask()
    }

    fun ask() {
        stopPlaying()
        keepAsking(true)
    }

    private fun keepAsking(isAsking: Boolean) {
        this.isAsking = isAsking
        memory[IS_ASKING] = isAsking
    }

    /** Without an answer. If there is a postcard already, it stays as it is. */
    fun leaveQuestion() = if (isShown) keepAsking(false) else close()

    /** Null for none. */
    fun choose(photo: Photo?) {
        wish = wish?.copy(photo = photo)
        memory[PHOTO] = photo?.id
        isShown = true
        memory[IS_SHOWN] = true
        keepAsking(false)
    }

    /** The camera and the list of photos save it with the place as always. Here it goes onto the postcard too. */
    fun onAdded(photos: List<Photo>) {
        if (isAsking) photos.firstOrNull()?.let(::choose)
    }

    fun close() {
        cancel()
        stopPlaying()
        for (name in listOf(PLACE, PHOTO, IS_ASKING, IS_SHOWN, OPENED_AT)) memory.remove<Any>(name)
        wish = null
        isAsking = false
        isShown = false
        card = null
        drawn = null
        map = null
        text = null
        weather = null
        hasAskedWeather = false
        hasFailed = false
        forgetSound()
    }

    private fun forgetSound() {
        spoken = null
        seconds = null
        hasLostVoice = false
        app.scope.launch(Dispatchers.IO) { if (spoken == null && making == null) sound.delete() }
    }

    /** Both can come later: the weather of a photo of just now, and the story after listening. */
    fun onNews(all: List<Photo>, story: ToldStory?, isFromOther: Boolean) {
        val before = wish ?: return
        val photo = before.photo?.let { old -> all.firstOrNull { it.id == old.id } }
        if (story != before.story && spoken != null && spoken != story) {
            stopPlaying()
            forgetSound()
        }
        wish = before.copy(photo = photo, story = story, isFromOther = isFromOther)
    }

    fun tickStory(isWanted: Boolean) {
        if (!isWanted) stopPlaying()
        hasLostVoice = false
        wish = wish?.copy(hasStory = isWanted)
    }

    /** Of sending it too, when the picture itself is there. */
    fun forgetFailure() {
        hasFailed = false
    }

    /** Draws what the user wishes now. Cancel it when that changes. */
    suspend fun draw(context: Context, mapPicture: suspend (MapView, Int, Int, Float) -> Bitmap) {
        val wanted = wish ?: return
        if (card != null && drawn == wanted.looks()) return
        hasFailed = false
        trying {
            coroutineScope {
                val found = async { text ?: app.postcardTexts.of(listOf(postcardOf(wanted.place, app.ownNames.names.value))).single().second.also { text = it } }
                val sky = async { if (wanted.photo == null) weatherOf(wanted.place) else null }
                map = map ?: spotOf(wanted.place)?.let { mapPicture(MapView.of(it.latitude, it.longitude, ZOOM), PlaceCardDrawing.MAP_WIDTH, PlaceCardDrawing.MAP_HEIGHT, PlaceCardDrawing.DENSITY) }
                found.await()
                sky.await()
            }
            drawAgain(context, wanted)
        }
    }

    /** Of now at the place itself, and never where the user is. Asked once for each postcard. */
    private suspend fun weatherOf(place: YourPlace) {
        if (hasAskedWeather) return
        val spot = spotOf(place) ?: return
        weather = app.weatherAt(spot)
        hasAskedWeather = true
    }

    /** With what is known already. */
    private suspend fun drawAgain(context: Context, wanted: PlaceWish) {
        val looks = wanted.looks()
        val found = text ?: return
        val photo = wanted.photo
        val moment = if (photo != null) found.moment.copy(millis = photo.takenAtMillis.takeUnless { photo.isUndated }, weather = photo.weather)
        else found.moment.copy(millis = openedAtMillis, weather = weather)
        val picture = withContext(Dispatchers.Default) {
            // Deleted meanwhile somewhere else, or no photo at all. Then the guide waves.
            val shown = photo?.let { withContext(Dispatchers.IO) { app.photoFiles.load(it.address, PHOTO_SIDE) } }
            PlaceCardDrawing(context).draw(
                PlaceCard(
                    shown, map, wanted.place.article.symbol, found.copy(moment = moment),
                    story = wanted.told?.let { context.getString(R.string.place_card_story) + seconds?.let { length -> ", ${lengthText(length)}" }.orEmpty() },
                    sources = sourcesOf(context, wanted, found, hasWeather = moment.weather != null),
                    isTranslated = found.isTranslated || wanted.told?.isTranslated == true,
                ),
            ).also { shown?.recycle() }
        }
        card = picture
        drawn = looks
    }

    private fun sourcesOf(context: Context, wish: PlaceWish, text: PostcardText, hasWeather: Boolean): String {
        val hasArticle = wish.place.article.facts == null
        return listOfNotNull(
            when (wish.told?.origin) {
                null -> null
                StoryOrigin.Retold -> R.string.place_card_retold
                StoryOrigin.Guide -> R.string.place_card_guide
                StoryOrigin.Plain -> if (hasArticle) R.string.place_card_plain else null
            }?.let(context::getString),
            // The story from Wikipedia names it already.
            when (text.source) {
                TextSource.Wikipedia -> R.string.postcard_from_wikipedia.takeIf { wish.told == null }
                TextSource.OpenStreetMap -> R.string.postcard_from_map.takeIf { map == null }
                null -> null
            }?.let(context::getString),
            if (map == null) null else context.getString(R.string.tour_card_map, (if (app.settings.effective.value.mapLanguage == null) MapCredits.Pictures else MapCredits.Drawn).line),
            if (text.isTranslated || wish.told?.isTranslated == true) context.getString(R.string.postcard_translated) else null,
            if (hasWeather) context.getString(R.string.postcard_weather) else null,
        ).joinToString("\n")
    }

    /** Speaks the story if it isn't there yet. False when that isn't possible. */
    private suspend fun speak(story: ToldStory): Boolean {
        if (spoken == story && sound.exists()) return true
        making = Making.Voice(1, story.parts.size)
        val ready = app.narrator.spoken(story.parts, story.language)
        val length = app.storySound.make(story, sound, ready) { part -> making = Making.Voice(part, story.parts.size) }
        spoken = story.takeIf { length != null }
        seconds = length
        return length != null
    }

    /** Lets the user hear what will be sent, or stops it. */
    fun listen() {
        if (isPlaying) return stopPlaying()
        val story = wish?.told ?: return
        begin {
            if (!speak(story)) return@begin loseVoice()
            app.silence()
            isPlaying = true
            app.soundPlayer.play(sound) { couldBeHeard ->
                isPlaying = false
                if (!couldBeHeard) loseVoice()
            }
        }
    }

    fun stopPlaying() {
        if (isPlaying) app.soundPlayer.stop()
        isPlaying = false
    }

    private fun loseVoice() {
        forgetSound()
        hasLostVoice = true
    }

    fun share(context: Context) {
        val wanted = wish ?: return
        if (!isReady) return
        stopPlaying()
        begin {
            val story = wanted.told
            if (story != null) {
                if (!speak(story)) return@begin loseVoice()
                making = Making.Video(0)
                // Now it says how long the story is.
                drawAgain(context, wanted)
            }
            val picture = card ?: return@begin
            val time = app.wallClock.epochMillis()
            val address = withContext(Dispatchers.IO) { app.photoFiles.share(picture, time, "WikAiWalk-postcard") }
            if (address == null) {
                hasFailed = true
                return@begin
            }
            val words = textOf(context, wanted.place)
            if (story == null) {
                outgoing = OutgoingPlace(address, isVideo = false, words)
                return@begin
            }
            val video = withContext(Dispatchers.IO) { app.photoFiles.forVideo(time, 1) }
            if (video != null && app.soundWorkshop.video(address.toString(), sound, seconds ?: 1, video.file) { making = Making.Video(it) }) {
                outgoing = OutgoingPlace(video.address, isVideo = true, words)
            } else {
                hasLostVoice = true
            }
        }
    }

    private fun begin(what: suspend () -> Unit) {
        if (making != null) return
        hasLostVoice = false
        making = Making.Voice(0, 0)
        work = viewModelScope.launch {
            try {
                trying { what() }
            } finally {
                making = null
            }
        }
    }

    fun cancel() {
        work?.cancel()
        work = null
    }

    private suspend fun trying(what: suspend () -> Unit) {
        try {
            what()
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            fail(e)
        } catch (e: OutOfMemoryError) {
            fail(e)
        }
    }

    private fun fail(e: Throwable) {
        Log.w("PlacePostcard", "The postcard can't be made", e)
        hasFailed = true
    }

    /** The links, because nobody can tap one inside of a picture. */
    private fun textOf(context: Context, place: YourPlace): String = listOfNotNull(
        app.ownNames.names.value.of(place.article),
        mapLinkOf(place)?.let { context.getString(R.string.postcard_on_map, it) },
        readLinkOf(place)?.let { context.getString(R.string.place_card_read, it) },
        context.getString(R.string.postcard_made_with, README),
    ).joinToString("\n\n")

    override fun onCleared() {
        stopPlaying()
        forgetSound()
    }

    companion object {
        private const val PLACE = "placeCardPlace"
        private const val PHOTO = "placeCardPhoto"
        private const val IS_ASKING = "placeCardAsking"
        private const val IS_SHOWN = "placeCardShown"
        private const val OPENED_AT = "placeCardOpenedAt"
        private const val PHOTO_SIDE = 2000

        /** The streets around it, with their names. */
        private const val ZOOM = 15.0

        val Factory = viewModelFactory { initializer { PlacePostcardViewModel(this[APPLICATION_KEY] as WikAiWalkApplication, createSavedStateHandle()) } }
    }
}
