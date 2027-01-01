package app.wikaiwalk.walk

import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.voice.Narrator
import app.wikaiwalk.core.voice.NarratorState
import app.wikaiwalk.core.voice.Story
import app.wikaiwalk.core.walk.GuideLine
import app.wikaiwalk.core.walk.GuideWords
import app.wikaiwalk.core.walk.TourGuide
import app.wikaiwalk.core.walk.Vibration
import app.wikaiwalk.core.walk.Vibrator
import app.wikaiwalk.core.wiki.Article
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

/** Says the sentences between the stories with the voice of the stories. When it can't, the phone vibrates, and the screen has the words. */
class SpokenGuide(
    private val words: GuideWords,
    /** Of its own, so that no story is disturbed. */
    narrator: () -> Narrator,
    private val vibrator: () -> Vibrator,
    private val settings: () -> Settings,
    /** For the player, which wants to know what it plays. */
    private val title: String,
) : TourGuide {
    private val narrator by lazy(narrator)
    private val mutableText = MutableStateFlow("")

    /** What was said last. */
    val text: StateFlow<String> = mutableText

    override val isReady: Boolean get() = words.isReady

    suspend fun prepare() = words.prepareTour()

    override suspend fun say(line: GuideLine) {
        val chosen = words.wordsFor(line)
        mutableText.value = chosen.text
        if (!chosen.canBeSaid) return knock()
        narrator.setSound(settings().sound)
        val story = Story(Article(0, chosen.language, title, 0.0, 0.0, "", 0), chosen.language, flowOf(chosen.text))
        try {
            narrator.play(story)
            val end = narrator.state.first { it is NarratorState.Failed || it is NarratorState.Finished }
            if (end is NarratorState.Failed) knock()
        } finally {
            narrator.stop()
        }
    }

    /** Also when the vibration near sights is off, because it is the only sign. */
    override fun knock() = vibrator().vibrate(Vibration.Short)
}
