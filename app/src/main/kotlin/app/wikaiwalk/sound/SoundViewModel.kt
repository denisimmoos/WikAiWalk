package app.wikaiwalk.sound

import androidx.annotation.StringRes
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
import app.wikaiwalk.core.Clock
import app.wikaiwalk.core.photo.Loudness
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.RecordingEnd
import app.wikaiwalk.core.photo.Sound
import app.wikaiwalk.core.photo.SoundFiles
import app.wikaiwalk.core.photo.SoundPlayer
import app.wikaiwalk.core.photo.SoundRecorder
import app.wikaiwalk.core.photo.SoundWorkshop
import app.wikaiwalk.core.photo.Sounds
import app.wikaiwalk.settings.Toast
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The [wave] shows the last moments, from 0 to 100. */
data class Recording(val seconds: Int = 0, val wave: List<Int> = emptyList())

/** The sound of the photo at this [address] is heard. */
data class Playing(val address: String, val seconds: Int)

/** With a way to the settings of the phone when only that helps. */
data class SoundProblem(@param:StringRes val title: Int, @param:StringRes val text: Int, val needsSettings: Boolean = false)

/** Records the sound of a photo, and plays it. */
class SoundViewModel(
    private val sounds: Sounds,
    private val files: SoundFiles,
    private val recorder: SoundRecorder,
    private val player: SoundPlayer,
    private val workshop: SoundWorkshop,
    private val clock: Clock,
    /** Lives longer than the page. */
    private val scope: CoroutineScope,
    private val memory: SavedStateHandle,
    /** Nothing of the app may be heard in a recording. */
    private val silenceApp: () -> Unit,
) : ViewModel() {
    var recording by mutableStateOf<Recording?>(null)
        private set
    var playing by mutableStateOf<Playing?>(null)
        private set
    var problem by mutableStateOf<SoundProblem?>(null)
        private set

    /** For the line at the bottom of the screen. */
    var news by mutableStateOf<Toast?>(null)

    private var loudness = Loudness()
    private var listening: Job? = null
    private var following: Job? = null

    /** Android asks for the microphone now, and may end the app meanwhile. */
    fun expect(photo: Photo) {
        memory[TARGET] = photo.address
    }

    /** [mayAskAgain] is false when Android doesn't show its question any more. */
    fun onPermission(isGranted: Boolean, mayAskAgain: Boolean) {
        val address = memory.remove<String>(TARGET) ?: return
        if (isGranted) record(address) else problem = SoundProblem(R.string.sound_not_allowed_title, R.string.sound_not_allowed, needsSettings = !mayAskAgain)
    }

    fun closeProblem() {
        problem = null
    }

    /** For the photo at this [address]. */
    fun record(address: String) {
        if (recording != null) return
        stopPlaying()
        silenceApp()
        val file = sounds.begin(address)
        if (file == null || !recorder.start(file, ::onEnd)) {
            sounds.throwAway()
            problem = SoundProblem(R.string.sound_failed_title, R.string.sound_failed)
            return
        }
        recording = Recording()
        loudness = Loudness()
        val start = clock.nowMillis()
        listening = viewModelScope.launch {
            var wave = emptyList<Int>()
            while (isActive) {
                delay(Loudness.STEP_MILLIS)
                val peak = recorder.peak()
                loudness.add(peak)
                // Quiet sounds are to be seen too.
                wave = (wave + (sqrt(peak / LOUDEST) * 100).toInt().coerceIn(0, 100)).takeLast(SHOWN_PARTS)
                recording = Recording(((clock.nowMillis() - start) / 1_000).toInt().coerceAtMost(Sounds.LONGEST_SECONDS), wave)
            }
        }
    }

    private fun onEnd(why: RecordingEnd) = keep(
        when (why) {
            RecordingEnd.LongEnough -> R.string.toast_sound_long
            RecordingEnd.Interrupted -> R.string.toast_sound_interrupted
            RecordingEnd.Failed -> R.string.toast_sound_broken
        },
    )

    fun stopAndKeep() = keep(R.string.toast_sound_saved)

    /** Android gives no sound to an app that nobody sees. */
    fun onLeave() {
        stopPlaying()
        keep(R.string.toast_sound_left)
    }

    private fun keep(@StringRes said: Int) {
        if (recording == null) return
        silence()
        val heard = loudness
        val address = sounds.recordedFor
        val sound = sounds.finish(heard.wave(PARTS))
        if (sound == null || address == null) {
            problem = SoundProblem(R.string.sound_empty_title, R.string.sound_empty)
            return
        }
        news = Toast(said)
        if (heard.isWorthIt) scope.launch { makeLouder(address, sound, heard.gain) }
    }

    /** The recording is safe already, so this may fail. */
    private suspend fun makeLouder(address: String, sound: Sound, gain: Float) {
        val better = withContext(Dispatchers.IO) { files.new(SoundFiles.FINISHED) } ?: return
        if (workshop.louder(files.of(sound.file), gain, better)) sounds.replace(address, sound, better) else better.delete()
    }

    fun throwAway() {
        if (recording == null) return
        silence()
        sounds.throwAway()
    }

    private fun silence() {
        listening?.cancel()
        recorder.stop()
        recording = null
    }

    /** Plays the sound of this photo, or stops it. */
    fun toggle(photo: Photo) {
        val isThisOne = playing?.address == photo.address
        stopPlaying()
        val sound = photo.sound ?: return
        if (isThisOne) return
        if (!files.isThere(sound.file)) {
            problem = SoundProblem(R.string.sound_gone_title, R.string.sound_gone)
            return
        }
        playing = Playing(photo.address, 0)
        player.play(files.of(sound.file)) { couldBeHeard ->
            stopPlaying()
            if (!couldBeHeard) problem = SoundProblem(R.string.sound_gone_title, R.string.sound_gone)
        }
        following = viewModelScope.launch {
            while (isActive) {
                delay(FOLLOW_MILLIS)
                playing = playing?.copy(seconds = player.seconds)
            }
        }
    }

    fun stopPlaying() {
        following?.cancel()
        if (playing != null) player.stop()
        playing = null
    }

    override fun onCleared() {
        stopPlaying()
        if (recording != null) {
            silence()
            sounds.finish(loudness.wave(PARTS))
        }
    }

    companion object {
        private const val TARGET = "sound-target"
        private const val LOUDEST = 32_767f
        private const val SHOWN_PARTS = 36
        private const val FOLLOW_MILLIS = 200L

        /** Of the picture of a finished sound. */
        const val PARTS = 26

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as WikAiWalkApplication
                SoundViewModel(app.sounds, app.soundFiles, app.soundRecorder, app.soundPlayer, app.soundWorkshop, app.clock, app.scope, createSavedStateHandle(), app::silence)
            }
        }
    }
}
