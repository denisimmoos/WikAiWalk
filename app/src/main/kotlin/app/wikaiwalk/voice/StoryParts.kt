package app.wikaiwalk.voice

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.MainActivity
import app.wikaiwalk.Pages
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.Exchange
import app.wikaiwalk.core.ai.KeyStatus
import app.wikaiwalk.core.ai.ReadArticle
import app.wikaiwalk.core.location.LocationPermission
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.search.FactsState
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.sights.HoursState
import app.wikaiwalk.core.voice.AiState
import app.wikaiwalk.core.voice.AnswerPhase
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.TopicPhase
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.map.ActionButton
import app.wikaiwalk.settings.Page
import app.wikaiwalk.settings.SettingsRow
import app.wikaiwalk.settings.Toast
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.OnHold
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.wiki.ArticleButtons
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine

/** What the pages of a place and of an object share: the buttons, the words of the story, its problems, and how it is told. */
internal class StoryParts(activity: MainActivity) : Pages(activity) {
    /** Pause while the story is told, and otherwise the button that [begins] it. That one wraps what its tap does. */
    @Composable
    fun StoryButton(story: StoryState.About?, onTap: () -> Unit, onHold: OnHold? = null, begins: @Composable (wrap: (() -> Unit) -> () -> Unit) -> Unit) {
        fun tap(what: () -> Unit) = {
            onTap()
            app.questions.stop()
            what()
        }
        when (story) {
            is StoryState.Speaking -> ActionButton(stringResource(R.string.story_pause), tap(model.teller::pause), R.drawable.ic_pause, Brand.Yellow, onHold = onHold)
            is StoryState.Paused -> ActionButton(stringResource(R.string.story_resume), tap(model.teller::resume), R.drawable.ic_listen, Brand.Yellow, onHold = onHold)
            is StoryState.Preparing -> ActionButton(stringResource(R.string.story_stop), tap(model.teller::stop), icon = null, Brand.Yellow, onHold = onHold)
            else -> begins(::tap)
        }
    }

    /** The same for another article that is told in the talk. Everything else waits for it. */
    @Composable
    fun TopicButton(phase: TopicPhase) = when (phase) {
        TopicPhase.Speaking -> ActionButton(stringResource(R.string.story_pause), app.questions::pauseTopic, R.drawable.ic_pause, Brand.Yellow)
        TopicPhase.Paused -> ActionButton(stringResource(R.string.story_resume), app.questions::resumeTopic, R.drawable.ic_listen, Brand.Yellow)
        TopicPhase.Preparing -> ActionButton(stringResource(R.string.story_stop), app.questions::stopTopic, icon = null, Brand.Yellow)
    }

    /** What the user has asked about the [article] of this page, and the answers. */
    @Composable
    fun Talk(article: Article, name: String, chosen: Profile, @StringRes example: Int = R.string.question_example) {
        val talk by app.questions.state.collectAsStateWithLifecycle()
        val topics = app.questions.topics
        fun tell(one: ReadArticle) = speak { app.questions.tell(one) }
        QuestionSection(
            name, talk, activity.touch.collectAsStateWithLifecycle().value.count, ::ask, app.questions::cancel, { options.open(SettingsRow.AiSearch) }, questionReport(article), example,
            TopicActions(
                onTell = ::tell,
                onOpen = { apps.openLink(it.url) },
                onPause = app.questions::pauseTopic,
                onResume = app.questions::resumeTopic,
                onRepeat = app.questions::repeatTopic,
                onStop = app.questions::stopTopic,
            ),
        ) {
            if (topics == null) return@QuestionSection
            val story by topics.state.collectAsStateWithLifecycle()
            val ai by topics.ai.collectAsStateWithLifecycle()
            val topic = (story as? StoryState.About)?.article?.takeIf { it.key == talk.topic?.key } ?: return@QuestionSection
            StoryNotices(story, ai, storyActions(chosen) { tell(ReadArticle(topic.title, topic.url, topic)) }, storyReport(topic, ai))
        }
    }

    /** While the questions are open, it leads back from them. */
    @Composable
    fun AskButton(isOpen: Boolean, onClick: () -> Unit) {
        // The button that leaves the place is called "Back" too.
        val leave = stringResource(R.string.question_close)
        if (isOpen) {
            ActionButton(stringResource(R.string.back), onClick, R.drawable.ic_back, Brand.AskOpen, Modifier.semantics { contentDescription = leave })
        } else {
            ActionButton(stringResource(R.string.question_open), onClick, R.drawable.ic_ask, Color.White)
        }
    }

    /** The words of a story, with the sentence that is spoken now. */
    @Composable
    fun Told(story: StoryState.About, ai: AiState, chosen: Profile, hours: HoursState?, facts: FactsState?, onReport: ((List<String>) -> Unit)?) {
        val speed by model.speed.collectAsStateWithLifecycle()
        val parts by model.teller.parts.collectAsStateWithLifecycle()
        val part by model.teller.part.collectAsStateWithLifecycle()
        StorySection(
            story, ai, chosen, speed, StoryWords(parts, part, model.teller::progress), storyActions(chosen), hours, facts,
            onReport = onReport?.let { { it(parts) } },
        )
    }

    /** What went wrong with the current story, also when the user already looks at another place. */
    @Composable
    fun StoryProblems(story: StoryState.About, chosen: Profile) {
        val ai by model.ai.collectAsStateWithLifecycle()
        val googleFailure by app.googleVoice.failure.collectAsStateWithLifecycle()
        StoryNotices(story, ai, storyActions(chosen), storyReport(story.article, ai))
        googleFailure?.let { GoogleVoiceProblem(it) }
    }

    @Composable
    fun storyActions(
        chosen: Profile,
        onTellAgain: (Article) -> Unit = {
            model.teller.tellAgain()
            StoryService.start(activity)
        },
    ): StoryActions {
        val service = options.user.collectAsStateWithLifecycle().value.global.aiService
        val savedKeys by keysOf(service).state.collectAsStateWithLifecycle()
        return StoryActions(
            onPause = model.teller::pause,
            onResume = model.teller::resume,
            onRepeat = model.teller::repeat,
            onStop = model.teller::stop,
            onSpeed = model::onSpeed,
            onTellAgain = onTellAgain,
            onOpenKey = {
                // The key that was used is the profile's own one, if it has one.
                if (savedKeys.status(chosen.id) == KeyStatus.None) options.open(SettingsRow.Key) else options.edit(chosen)
            },
            onOpenSettings = {
                options.open(if (model.ai.value.problem == AiProblem.OnlyWifi) SettingsRow.Network else SettingsRow.Service)
            },
            onOpenUsage = { options.open(Page.Usage) },
            onInstallVoice = apps::installVoice,
            onOpenGoogleTranslate = { apps.openLink("https://translate.google.com") },
        )
    }

    /** The place or the object that the story is about. */
    fun openStory(article: Article) {
        if (!article.isObject) {
            photos.close()
            if (options.page == Page.Places) options.close()
            map.show(article)
        } else if (!photos.openObject(article)) {
            options.toast = Toast(R.string.photo_gone)
        }
    }

    /** The key of what an answer is about that is coming or spoken right now. */
    fun answered(): String? = app.questions.state.value.takeIf { it.phase != AnswerPhase.None && it.says == null }?.article?.key

    /** Null while there is no place for reports. */
    fun storyReport(article: Article, ai: AiState): ((List<String>) -> Unit)? = if (!reports.isPossible) null else {
        { reports.open(isAnswer = false, it.joinToString(" "), article.title, ai.writer) }
    }

    fun questionReport(article: Article): ((Exchange) -> Unit)? = if (!reports.isPossible) null else {
        { reports.open(isAnswer = true, it.answer, article.title, it.writer) }
    }

    fun ask(question: String) {
        app.questions.ask(question)
        StoryService.start(activity)
    }

    fun read(article: Article) = apps.openLink(article.url)

    fun tell(article: Article) = speak { model.teller.tell(article) }

    fun tellObject(article: Article) = speak { model.teller.tell(article, if (article.facts == null) null else { { app.stories.aboutObject(article) } }) }

    fun askGuide(place: Place) {
        val neighbours = map.neighboursOf(place)
        speak { model.teller.tell(place.article) { app.placeGuide.about(place, neighbours) } }
    }

    /** On an automatic tour, a place that the user has chosen comes in between. False when it isn't told. */
    fun visit(place: Place): Boolean {
        val article = place.article
        if (!app.tour.state.value.canVisit(article)) return false
        app.questions.stop()
        val neighbours = map.neighboursOf(place)
        speak { app.tour.visit(article) { model.teller.tell(article, if (article.facts == null) null else { { app.placeGuide.about(place, neighbours) } }) } }
        map.visited = article.key
        return true
    }

    /** No story of an automatic tour begins while the user writes a question. */
    @Composable
    fun Asking(isAsking: Boolean, playing: StoryState, isOnTour: Boolean = false, onLeave: () -> Unit) {
        DisposableEffect(isAsking) {
            app.isAsking.value = isAsking
            onDispose { app.isAsking.value = false }
        }
        // The questions interrupt a story. When it goes on, its text is shown again, but not while the user still reads or scrolls.
        val talk by app.questions.state.collectAsStateWithLifecycle()
        val isAnswering = talk.phase != AnswerPhase.None || talk.talk.isEmpty()
        var hasGoneOn by remember(isAsking) { mutableStateOf(false) }
        // It may end before the user lets go. The next question makes it wait again.
        if (playing is StoryState.Speaking) hasGoneOn = true else if (playing is StoryState.Paused) hasGoneOn = false
        // The next place of a tour waits for the questions, also when the last story is over.
        val isNextWaiting = isOnTour && !isAnswering && (playing is StoryState.Finished || playing is StoryState.Idle)
        val isOver = isAsking && (hasGoneOn || isNextWaiting)
        val wait = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(MILLIS_WITHOUT_TOUCH, containsText = true, containsControls = true) ?: MILLIS_WITHOUT_TOUCH
        LaunchedEffect(isOver) {
            // A message about a problem came just now, and the user has to have time to read it.
            val since = if (talk.problem != null || talk.searchFailure != null || talk.isSearchMissing) SystemClock.uptimeMillis() else 0
            if (isOver) combine(activity.touch, activity.isWriting) { touch, isWriting -> touch to isWriting }.collectLatest { (touch, isWriting) ->
                if (touch.isDown || isWriting) return@collectLatest
                delay(wait - (SystemClock.uptimeMillis() - maxOf(touch.atMillis, since)))
                onLeave()
            }
        }
    }

    /** On the page of the [article], the other articles that were found for the last questions about it. They open with a tap, so that the text stays in view. */
    @Composable
    fun Found(article: Article, /** Its text and its buttons are between the questions. */ onTell: () -> Unit) {
        val talk by app.questions.state.collectAsStateWithLifecycle()
        val found = talk.talk.lastOrNull { it.articles.isNotEmpty() }?.articles.orEmpty().filter { it.article != null }
        if (app.questions.topics == null || talk.article?.key != article.key || found.isEmpty()) return
        var isOpen by rememberSaveable(article.key) { mutableStateOf(false) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(pluralStringResource(if (isOpen) R.plurals.topics_hide else R.plurals.topics_found, found.size, found.size), { isOpen = !isOpen }, color = Brand.YellowSoft)
            if (isOpen) {
                ArticleButtons(found, talk.heard, { one ->
                    onTell()
                    speak { app.questions.tell(one) }
                }) { apps.openLink(it.url) }
            }
        }
    }

    /** At the place of the open card, which has an article or not. Without a card, where the user is. False when it can't start. */
    fun startTour(place: Place?): Boolean {
        if (model.state.value.permission != LocationPermission.Precise) {
            options.toast = Toast(R.string.tour_needs_location)
            activity.askForLocation()
            return false
        }
        app.questions.stop()
        if (place == null) speak(app.tour::start) else speak {
            val article = place.article
            val neighbours = map.neighboursOf(place)
            app.tour.start(article) {
                model.teller.tell(article, if (article.facts == null) null else { { app.placeGuide.about(place, neighbours) } })
            }
        }
        activity.tours.askForSteps()
        return true
    }

    private fun speak(start: () -> Unit) {
        activity.askForWarnings()
        start()
        StoryService.start(activity)
    }
}

/** When the story goes on, the questions close as soon as the last touch is so long ago. */
private const val MILLIS_WITHOUT_TOUCH = 10_000L
