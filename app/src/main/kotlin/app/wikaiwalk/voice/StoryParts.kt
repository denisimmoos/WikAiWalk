package app.wikaiwalk.voice

import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import app.wikaiwalk.core.voice.QuestionState
import app.wikaiwalk.core.voice.Quiet
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.TopicPhase
import app.wikaiwalk.core.walk.TourPhase
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.map.ActionButton
import app.wikaiwalk.settings.Page
import app.wikaiwalk.settings.SettingsRow
import app.wikaiwalk.settings.Toast
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.OnHold
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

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
        val current by app.questions.state.collectAsStateWithLifecycle()
        // Never the words about another place.
        val talk = current.takeIf { it.article?.key == article.key } ?: QuestionState(article)
        val topics = app.questions.topics
        fun tell(one: ReadArticle) = speak { app.questions.tell(one) }
        QuestionSection(
            name, talk, activity.touch.collectAsStateWithLifecycle().value.count, { ask(article, it) }, app.questions::cancel, { options.open(SettingsRow.AiSearch) }, questionReport(article), example,
            TopicActions(
                onTell = ::tell,
                onOpen = { apps.openLink(it.url) },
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

    /** The same words, large and moving along with the voice. */
    @Composable
    fun ReadAlong(story: StoryState.About, name: String, onSmaller: () -> Unit) {
        val parts by model.teller.parts.collectAsStateWithLifecycle()
        val part by model.teller.part.collectAsStateWithLifecycle()
        ReadAlongText(name, StoryWords(parts, part, model.teller::progress), isSpeaking = story is StoryState.Speaking, model.teller::repeat, onSmaller, if (story.article.isVoyage) { { read(story.article) } } else null)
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
            onRead = ::read,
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

    /** The key of what the questions are about that are still open: an answer is coming or spoken right now, or the story waits for a question. */
    fun answered(): String? = app.questions.state.value
        .takeIf { !it.isGoingBack && (it.phase != AnswerPhase.None || app.questions.isInterrupted.value) }?.article?.key

    /** Null while there is no place for reports. */
    fun storyReport(article: Article, ai: AiState): ((List<String>) -> Unit)? = if (!reports.isPossible) null else {
        { reports.open(isAnswer = false, it.joinToString(" "), article.title, ai.writer) }
    }

    fun questionReport(article: Article): ((Exchange) -> Unit)? = if (!reports.isPossible) null else {
        { reports.open(isAnswer = true, it.answer, article.title, it.writer) }
    }

    fun ask(article: Article, question: String) {
        app.questions.ask(question, article)
        StoryService.start(activity)
    }

    fun read(article: Article) = apps.openLink(article.url)

    fun tell(article: Article) = speak { model.teller.tell(article) }

    /** About the whole town or country, so it is no stop of a tour that runs. */
    fun tellGuide(article: Article) {
        app.questions.stop()
        tell(article)
    }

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
    fun Asking(isAsking: Boolean, playing: StoryState, scroll: ScrollState, isOnTour: Boolean = false, onLeave: () -> Unit) {
        DisposableEffect(isAsking) {
            app.isAsking.value = isAsking
            onDispose { app.isAsking.value = false }
        }
        val accessibility = LocalAccessibilityManager.current
        fun recommended(millis: Long) = accessibility?.calculateRecommendedTimeoutMillis(millis, containsText = true, containsControls = true) ?: millis
        val waits = app.settings.user.collectAsStateWithLifecycle().value.global.askWaits
        // How often the user has touched the screen, and null while nobody may be disturbed. A list that was thrown still moves without the finger, and nothing goes on meanwhile (Denis).
        val calm = remember(scroll) {
            // The sheet for a report gets its touches for itself. With the screen off, a list stands still, but says that it moves.
            combine(activity.touch, activity.isWriting, snapshotFlow { scroll.isScrollInProgress to (reports.report != null) }, app.notice.visible) { touch, isWriting, (isScrolling, isReporting), isVisible ->
                if (isWriting || isVisible && (touch.isDown || isScrolling || isReporting)) null else touch.count
            }
        }
        // Also while the phone is in the pocket, when nothing is drawn.
        LaunchedEffect(isAsking, waits, calm) {
            if (isAsking) combine(app.questions.quiet, app.questions.state, calm) { quiet, talk, touches ->
                if (quiet == Quiet.No || talk.phase == AnswerPhase.Thinking || talk.phase == AnswerPhase.Speaking || touches == null) null else quiet to touches
            }.distinctUntilChanged().collectLatest {
                if (it == null) return@collectLatest
                delay(recommended(waits.millis(it.first, app.questions.state.value.hasNews) ?: return@collectLatest))
                app.questions.onSilence()
            }
        }
        // The questions interrupt a story. When it goes on, its text is shown again at once (Denis), but not while the user writes or speaks.
        val talk by app.questions.state.collectAsStateWithLifecycle()
        val isInterrupted by app.questions.isInterrupted.collectAsStateWithLifecycle()
        val isAnswering = talk.phase != AnswerPhase.None || talk.talk.isEmpty()
        var hasGoneOn by remember(isAsking) { mutableStateOf(false) }
        // It may end before the user lets go. The next question makes it wait again.
        if (isInterrupted || playing is StoryState.Paused) hasGoneOn = false else if (playing is StoryState.Speaking) hasGoneOn = true
        val isBack = talk.isGoingBack || hasGoneOn
        // The next place of a tour waits for the questions, also when the last story is over. In a pause nothing waits, so the answer stays.
        val quiet by app.questions.quiet.collectAsStateWithLifecycle()
        val isNextWaiting = isOnTour && waits.goesOn && app.tour.state.collectAsStateWithLifecycle().value.phase == TourPhase.Running && quiet == Quiet.No && !isAnswering && (playing is StoryState.Finished || playing is StoryState.Idle)
        val isOver = isAsking && (isBack || isNextWaiting)
        // Between two stories there is nothing to go back to yet, so the answer stays for a moment too.
        val rest = if (isBack) 0 else recommended(waits.millis(Quiet.Answered, talk.hasNews) ?: 0)
        // The questions can be about another place than the story that goes on now.
        val goesOn = (playing as? StoryState.About)?.takeIf { isBack && it !is StoryState.Finished && it !is StoryState.Failed }?.article?.takeIf { it.key != talk.article?.key }
        val toStory by rememberUpdatedState(goesOn)
        LaunchedEffect(isOver, rest, calm) {
            if (isOver) calm.distinctUntilChanged().collectLatest {
                if (it == null) return@collectLatest
                delay(rest)
                val story = toStory
                onLeave()
                story?.let(::openStory)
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

/** It came just now, and nobody has heard it, so the user has to have time to read it. */
private val QuestionState.hasNews get() = problem != null || searchFailure != null || isSearchMissing || isUnheard
