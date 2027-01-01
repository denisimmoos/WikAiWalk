package app.wikaiwalk.photo

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.MainActivity
import app.wikaiwalk.Pages
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.voice.about

/** The postcard of a place, from the share button on its picture to the share menu of the phone. */
internal class PlacePostcardPages(activity: MainActivity) : Pages(activity) {
    /** The questions and the progress. They lie over the place or the postcard. */
    @Composable
    fun Sheets() {
        val wish = placeCards.wish
        val all by photos.all.collectAsStateWithLifecycle()
        if (wish != null) {
            val stories by app.toldStories.all.collectAsStateWithLifecycle()
            val places by app.yourPlaces.places.collectAsStateWithLifecycle()
            // Whoever takes a place out of "Heard" has no story of it any more, and neither has a tour that skipped it.
            val isHeard = places.any { it.heardAtMillis != null && it.isAbout(wish.place.article) }
            val user by app.settings.user.collectAsStateWithLifecycle()
            val story = if (isHeard) stories.about(wish.place.article, user.chosen.id) else null
            val isFromOther = isHeard && story == null && stories.any { it.isAbout(wish.place.article) }
            LaunchedEffect(all, story, isFromOther, wish.place) { placeCards.onNews(all, story, isFromOther) }
            // The question comes back when the user leaves the camera without a photo.
            if (placeCards.isAsking) PictureSheet(
                wish, remember(all, wish.place) { all.filter { it.isOf(wish.place) } }, photos::thumbnail,
                PictureActions(placeCards::choose, { apps.takePhoto(wish.place) }, { apps.choosePhoto(wish.place) }, placeCards::leaveQuestion),
            )
            placeCards.making?.takeIf { placeCards.isShown }?.let { MakingSheet(it, placeCards::cancel) }
        }
        LaunchedEffect(photos.added) {
            if (photos.added.isNotEmpty()) placeCards.onAdded(photos.added)
            photos.added = emptyList()
        }
        LaunchedEffect(placeCards.outgoing) {
            placeCards.outgoing?.let {
                placeCards.outgoing = null
                apps.open(AndroidPhotoFiles.shareIntent(listOf(it.address), it.text, videos = if (it.isVideo) 1 else 0))
            }
        }
    }

    /** What will be sent. */
    @Composable
    fun Postcard() {
        val wish = placeCards.wish ?: return
        BackHandler(onBack = placeCards::close)
        val names by app.ownNames.names.collectAsStateWithLifecycle()
        var tries by remember { mutableIntStateOf(0) }
        // While it is made, that draws it itself.
        val spoken = placeCards.seconds.takeIf { placeCards.making == null }
        LaunchedEffect(wish, names, spoken, tries) { placeCards.draw(activity) { view, width, height, density -> map.picture(activity, view, width, height, density) } }
        val tour by app.tour.state.collectAsStateWithLifecycle()
        PlaceCardScreen(
            wish, names.of(wish.place.article), PlaceCardState(placeCards.card, placeCards.hasFailed, placeCards.isReady, placeCards.hasLostVoice, placeCards.isPlaying, placeCards.seconds),
            PlaceCardActions(
                onPicture = placeCards::ask,
                onStory = placeCards::tickStory,
                onListen = placeCards::listen,
                // A tour chooses its places itself.
                onListenNow = if (tour.isOn) null else { { listenNow(wish.place) } },
                onSend = { placeCards.share(activity) },
                onAgain = {
                    placeCards.forgetFailure()
                    tries++
                },
                onClose = placeCards::close,
            ),
        )
    }

    /** Back at the place, where the story begins. */
    private fun listenNow(place: YourPlace) {
        placeCards.close()
        app.questions.stop()
        if (map.card?.place?.article?.key != place.article.key) map.show(place)
        map.forgetPicked()
        if (stories.visit(map.placeOf(place))) return
        if (place.article.facts == null) stories.tell(place.article) else stories.askGuide(map.placeOf(place))
    }
}
