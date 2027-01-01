package app.wikaiwalk.photo

import androidx.activity.compose.BackHandler
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.MainActivity
import app.wikaiwalk.Pages
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.PhotoGroup
import app.wikaiwalk.core.photo.albums
import app.wikaiwalk.core.photo.whereabouts
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.places.namesToChoose
import app.wikaiwalk.core.search.MapsLink
import app.wikaiwalk.core.search.webSearch
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.legal.README
import app.wikaiwalk.legal.ReportSheet
import app.wikaiwalk.map.ActionButton
import app.wikaiwalk.map.GroupMap
import app.wikaiwalk.map.PhotoMap
import app.wikaiwalk.settings.Page
import app.wikaiwalk.settings.SettingsRow
import app.wikaiwalk.settings.Toast
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.FullPicture
import app.wikaiwalk.ui.LocalNames
import app.wikaiwalk.voice.QuestionField
import app.wikaiwalk.voice.StoryBar
import app.wikaiwalk.wiki.whereabouts
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

/** The gallery, one photo, the question what it shows, and the card of an object. */
internal class PhotoPages(activity: MainActivity) : Pages(activity) {
    @Composable
    fun Photos(all: List<Photo>) {
        val user by options.user.collectAsStateWithLifecycle()
        val actions = GalleryActions(photos::sort, photos::open, photos::select) { photos.openSheet(PhotoSheet.Add(it)) }
        val close = closeTogether(all)
        val groups = groupsOf(all, close)
        Gallery(
            groups, photos.isCloseTogether, photos::thumbnail, actions,
            map = close?.takeIf { groups != null && it.first().spot != null }?.let { spots ->
                { onGroup ->
                    GroupMap(
                        map, spots, groups.orEmpty().map { it.title }, user.effective(options.phoneLanguage()).mapLanguage, apps::openLink, onGroup,
                        Modifier.fillMaxWidth().height(200.dp),
                    )
                }
            },
        )
    }

    /**
     * Null while the photos are sorted by place, or as long as it is being found out. The position of now counts, so that
     * the groups don't change places while the user walks and looks at them.
     */
    @Composable
    private fun closeTogether(all: List<Photo>): List<PhotoGroup>? = if (!photos.isCloseTogether) null else {
        produceState<List<PhotoGroup>?>(null, all, LocalNames.current) {
            val known = (map.places + model.state.value.places).map { it.article } + map.saved.value.map { it.article }
            value = photos.groups(all, map.position, known)
        }.value
    }

    @Composable
    private fun groupsOf(all: List<Photo>, close: List<PhotoGroup>?): List<GalleryGroup>? =
        if (photos.isCloseTogether) close?.asGroups() else remember(all) { all.albums() }.asGroups()

    /** Lies over "Your places", which is as before when the user comes back. */
    @Composable
    fun SelectPhotos() {
        BackHandler(onBack = photos::stopSelecting)
        val all by photos.all.collectAsStateWithLifecycle()
        SelectPhotosScreen(
            groupsOf(all, closeTogether(all)).orEmpty(), photos.chosen.orEmpty(), photos.isPreparing, photos::thumbnail,
            SelectActions(photos::tick, photos::tickAll, photos::share, photos::preparePostcards, { photos.openSheet(PhotoSheet.Remove(it)) }, photos::stopSelecting),
        )
    }

    /** One photo, or the question where it was taken. */
    @Composable
    fun Page() {
        val page = photos.page ?: return
        val all by photos.all.collectAsStateWithLifecycle()
        val photo = all.firstOrNull { it.id == page.id }
        if (photo == null) {
            LaunchedEffect(page) { photos.closeIfGone() }
            return
        }
        if (page.part == PhotoPart.Object) return ObjectPage(photo)
        if (page.part == PhotoPart.Photo) {
            BackHandler(onBack = photos::close)
            LightIcons()
            // Not again when the user has said how the place is called.
            val isNamed = photo.place?.let { LocalNames.current.given(it.article) } != null
            val newName by key(photo.place?.article?.key) { produceState<String?>(null) { value = photos.newNameOf(photo) } }
            // A swipe to the next photo, or another page.
            DisposableEffect(photo.address) { onDispose(sounds::stopPlaying) }
            PhotoScreen(
                remember(all, photo) { photos.besides(photo) },
                photo,
                photos::picture,
                photos.isPreparing,
                newName.takeUnless { isNamed },
                options.user.collectAsStateWithLifecycle().value.global.degrees,
                sounds.playing?.takeIf { it.address == photo.address },
                PhotoActions(
                    onShare = { photos.share(listOf(it)) },
                    onPostcard = { photos.preparePostcards(listOf(it)) },
                    onShown = photos::onShown,
                    onHold = photos::openFull,
                    onOpenPlace = ::openPlaceOfPhoto,
                    onOpenObject = photos::openObject,
                    onFindPlace = photos::askForPlace,
                    onRemove = { photos.openSheet(PhotoSheet.Remove(listOf(it))) },
                    onRecord = activity::askForSound,
                    onPlay = sounds::toggle,
                    onRemoveSound = { photos.openSheet(PhotoSheet.RemoveSound(it)) },
                    onShowOnMap = ::showOnMap,
                    onChangeName = { photos.openSheet(PhotoSheet.Name(it, newName)) },
                    onName = photos::giveName,
                    onNameByHand = { photos.openSheet(PhotoSheet.OwnName(it)) },
                    onChangeDate = { photos.openSheet(PhotoSheet.Date(it)) },
                    onClose = photos::close,
                ),
            )
            photos.full?.takeIf { it.id == photo.id }?.let { FullPicture(it.picture, photo.title(), photo.dateText(), { photos.sharpPicture(photo) }, photos::closeFull) }
            return
        }
        fun back() = photos.leaveQuestion(photo)
        BackHandler(onBack = ::back)
        val state by model.state.collectAsStateWithLifecycle()
        val user by options.user.collectAsStateWithLifecycle()
        val storyActions = stories.storyActions(user.chosen)
        val spot = remember(photo) { photos.spotOf(photo) }
        val around by remember(spot) { spot?.let(photos::around) ?: flowOf(AroundPhoto(isSearching = false)) }.collectAsStateWithLifecycle(AroundPhoto())
        // Around the photo, or else around the user and where the user has looked on the map.
        val near = remember(state.places, map.places) { (state.places + map.places).distinctBy { it.article.key } }
        val places = if (spot != null) around.places else near
        val shown by produceState(ShownPhoto(), photo.address) { value = photos.picture(photo) }
        // The place whose card is open on the map, because the photo is probably of it.
        val open = map.card?.takeIf { options.page == Page.Start && photo.isOpen }?.let(map::placeOf)
        fun choose(place: Place) {
            val isTappedPoint = map.card?.takeIf { it.place.article.key == place.article.key }?.isTappedPoint
                ?: (place.article.facts != null && places.none { it.article.key == place.article.key })
            val chosen = YourPlace(place.article, place.sight, isTappedPoint)
            photos.give(photo, chosen)
            if (photo.isOpen) openPlaceOfPhoto(chosen)
        }
        WhichPlaceScreen(
            shown, photos.look, open, places,
            when {
                spot != null -> PhotoSpot.Known(around) {
                    PhotoMap(map, spot, around.places, user.effective(options.phoneLanguage()).mapLanguage, apps::openLink, { showOnMap(photo) }, it)
                }
                photo.isOwn -> PhotoSpot.NotNeeded
                else -> PhotoSpot.Unknown
            },
            photos.service, hasKey(photos.service), photo.ownName, photo.weather, user.global.degrees, map::thumbnail,
            WhichPlaceActions(
                onAsk = { photos.askAi(photo, places, activity.foundPosition()) },
                onChooseYourself = photos::chooseYourself,
                onChoose = ::choose,
                onObject = { photos.give(photo, it) },
                onSomethingElse = photos::somethingElse,
                onKeepObject = { photos.keepWithoutName(photo, it) },
                onBack = ::back,
                onKeep = photos::keep.takeIf { photo.isOpen },
                onTakeAnother = { photos.takeAnother(photo) },
                onOpenMaps = { apps.openLink(MapsLink.search(it.words)) },
                onWebSearch = { apps.openLink(webSearch(it.words, user.effective(options.phoneLanguage())).url) },
                onOpenKey = storyActions.onOpenKey,
                onOpenUsage = storyActions.onOpenUsage,
                onOpenSettings = { options.open(if ((photos.look as? Look.Failed)?.why?.problem == AiProblem.OnlyWifi) SettingsRow.Network else SettingsRow.Service) },
                onShowOnMap = wayToMap(photo),
            ),
        )
    }

    /** The sheet behind the pencil. */
    @Composable
    fun Name(sheet: PhotoSheet.Name) {
        val user by options.user.collectAsStateWithLifecycle()
        val storyActions = stories.storyActions(user.chosen)
        fun leaveTo(open: () -> Unit) = {
            photos.closeSheet()
            open()
        }
        NameSheet(
            sheet.article, remember(sheet, photos.otherNames) { namesToChoose(sheet.article, sheet.found, photos.otherNames) },
            photos.nameHelp, photos.service, hasKey(photos.service), photos.searchesNames,
            NameActions(
                onAsk = { photos.askForName(sheet.article, it) },
                onSave = { photos.giveName(sheet.article, it) },
                onOpenPage = apps::openLink,
                onOpenKey = leaveTo(storyActions.onOpenKey),
                onOpenUsage = leaveTo(storyActions.onOpenUsage),
                onOpenSettings = leaveTo { options.open(if ((photos.nameHelp as? NameHelp.Failed)?.why?.problem == AiProblem.OnlyWifi) SettingsRow.Network else SettingsRow.Service) },
                onClose = photos::closeSheet,
            ),
        )
    }

    /** Null when nobody knows where it was taken. */
    private fun wayToMap(photo: Photo): (() -> Unit)? = if (photo.whereabouts == null) null else { { showOnMap(photo) } }

    /** Its page waits, with all that the AI has said. */
    private fun showOnMap(photo: Photo) {
        val spot = photo.whereabouts ?: return
        val isFromGallery = options.page == Page.Places
        if (isFromGallery) options.close()
        photos.goToMap(isFromGallery)
        map.showPhoto(spot, photo.place.takeIf { photo.thing == null })
    }

    fun backToPhoto() {
        map.leavePhoto()
        if (photos.leaveMap()) options.open(Page.Places)
    }

    /** The card of an object on a photo. It has its own page, because it has no point on the map. */
    @Composable
    private fun ObjectPage(photo: Photo) {
        val thing = photo.thing
        val article = thing?.article
        if (thing == null || article == null) {
            LaunchedEffect(photo) { photos.open(photo) }
            return
        }
        val user by options.user.collectAsStateWithLifecycle()
        val playing by model.story.collectAsStateWithLifecycle()
        val ai by model.ai.collectAsStateWithLifecycle()
        val talk by app.questions.state.collectAsStateWithLifecycle()
        val shown by produceState(ShownPhoto(), photo.address) { value = photos.picture(photo) }
        val language = user.effective(options.phoneLanguage()).language
        val scroll = rememberScrollState()
        if (thing.isFromWikipedia) LaunchedEffect(article.key, language) { objects.show(article) }
        val story = (playing as? StoryState.About)?.takeIf { it.article.key == article.key }
        var isAsking by rememberSaveable(photo.id) { mutableStateOf(stories.answered() == article.key) }
        fun closeQuestion() {
            isAsking = false
            app.questions.close()
        }
        LaunchedEffect(isAsking) { scroll.scrollTo(0) }
        LaunchedEffect(article.key) { app.questions.show(article) }
        fun back() {
            if (isAsking) return closeQuestion()
            // Its message belongs to this page.
            if (story is StoryState.Failed) model.teller.stop()
            photos.leaveObject(photo)
        }
        BackHandler(onBack = ::back)
        ReportSheet(reports) { options.toast = Toast(R.string.toast_reported) }
        ObjectScreen(
            shown, thing, objects.text?.takeIf { it.article.key == article.key } ?: ObjectText(article).takeIf { thing.isFromWikipedia }, language,
            ObjectActions(
                onBack = ::back,
                onWebSearch = { apps.openLink(webSearch(listOf(thing.name, thing.line).joinToString(" ").trim(), user.effective(options.phoneLanguage())).url) },
                onRead = { stories.read(article) },
                onOriginal = objects::showOriginal,
                onTranslate = { objects.translate(mayUseMobileData = true) },
                onOpenGoogleTranslate = { apps.openLink("https://translate.google.com") },
                onReport = if (!reports.isPossible) null else {
                    { reports.open(isAnswer = false, listOf(thing.line, thing.about).joinToString("\n"), thing.name, thing.writer) }
                },
                onShowOnMap = wayToMap(photo),
            ),
            buttons = {
                stories.Asking(isAsking, playing) { isAsking = false }
                val topic = talk.topicPhase.takeIf { isAsking }
                if (topic != null) stories.TopicButton(topic) else stories.StoryButton(story, onTap = { isAsking = false }) {
                    ActionButton(stringResource(R.string.listen), it { stories.tellObject(article) }, R.drawable.ic_listen, Brand.Yellow)
                }
                stories.AskButton(isAsking) {
                    if (isAsking) closeQuestion() else {
                        isAsking = true
                        app.questions.open(article)
                    }
                }
            },
            notices = {
                (playing as? StoryState.About)?.let {
                    if (story == null) StoryBar(it, stories.storyActions(user.chosen), stories::openStory)
                    stories.StoryProblems(it, user.chosen)
                }
                stories.Found(article) { isAsking = true }
            },
            story = if (story == null || story is StoryState.Failed) null else {
                { stories.Told(story, ai, user.chosen, hours = null, facts = null, stories.storyReport(article, ai)) }
            },
            talk = if (!isAsking) null else {
                {
                    stories.Talk(article, article.title, user.chosen, R.string.object_question_example)
                }
            },
            footer = if (!isAsking) null else {
                { QuestionField(article.key, language, activity::onWriting, app.questions::listen, stories::ask) }
            },
            scroll,
        )
    }

    private fun openPlaceOfPhoto(place: YourPlace) {
        photos.close()
        if (options.page == Page.Places) options.close()
        options.isPanelFolded = false
        map.show(place)
    }

    /** The icons of the phone are dark on all other pages. */
    @Composable
    private fun LightIcons() = DisposableEffect(Unit) {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = true
            bars.isAppearanceLightNavigationBars = true
        }
    }

    /** The links, because nobody can tap one inside of a picture. */
    private fun textWith(postcard: ReadyPostcard): String = listOfNotNull(
        postcard.title,
        postcard.mapLink?.let { activity.getString(R.string.postcard_on_map, it) },
        activity.getString(R.string.postcard_made_with, README),
    ).joinToString("\n")

    /** Android's question whether photos may be deleted. */
    @Composable
    fun DeleteQuestion() = LaunchedEffect(photos.deleteQuestion) {
        photos.deleteQuestion?.let {
            photos.onDeleteQuestionShown()
            activity.deleteQuestion.launch(IntentSenderRequest.Builder(it).build())
        }
    }

    /** The share menu of the phone, once the copies are ready. */
    @Composable
    fun OutgoingPhotos() = LaunchedEffect(photos.outgoing) {
        photos.outgoing?.let {
            photos.onShared()
            apps.open(AndroidPhotoFiles.shareIntent(it.pictures, it.postcard?.let(::textWith), it.videos))
        }
    }
}
