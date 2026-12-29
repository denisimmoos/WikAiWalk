package app.wikaiwalk.core.photo

import java.io.File
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Why a recording has ended by itself. */
enum class RecordingEnd {
    /** It is as long as it may be. */
    LongEnough,

    /** A call, or another app that has the microphone now. */
    Interrupted,

    /** The phone is full, or the microphone broke off. */
    Failed,
}

/** The microphone, with all that is to be heard around the phone. Use it on the main thread only. */
interface SoundRecorder {
    /** False when the phone doesn't let the app record. [onEnd] comes at most once, and not after [stop]. */
    fun start(to: File, onEnd: (RecordingEnd) -> Unit): Boolean

    /** The loudest point since the last question, from 0 to 32,767. */
    fun peak(): Int

    fun stop()
}

/** Plays one recorded sound at a time. Use it on the main thread only. */
interface SoundPlayer {
    /** [onEnd] comes when it is over or something else wants to be heard. It says false when the sound can't be played. */
    fun play(sound: File, onEnd: (couldBeHeard: Boolean) -> Unit)

    val seconds: Int

    fun stop()
}

/** Makes new files of sounds, on the phone alone. Nothing here throws. */
interface SoundWorkshop {
    /** The same sound, [gain] times as loud. */
    suspend fun louder(sound: File, gain: Float, to: File): Boolean

    /** Shows the picture at this [address] while the [sound] plays. [onProgress] counts to 100. */
    suspend fun video(address: String, sound: File, seconds: Int, to: File, onProgress: (Int) -> Unit): Boolean
}

/** Width and height of a video of a picture. Every phone since Android 12 can make this many points, in steps of 16. */
fun videoSize(width: Int, height: Int): Pair<Int, Int> {
    val scale = minOf(1.0, LONGEST_SIDE / maxOf(width, height), sqrt(MOST_POINTS / (width.toDouble() * height)))
    fun fitting(side: Int) = ((side * scale / STEP).roundToInt() * STEP).coerceAtLeast(MIN_SIDE)
    return fitting(width) to fitting(height)
}

private const val LONGEST_SIDE = 1600.0
private const val MOST_POINTS = 1440.0 * 1440
private const val STEP = 16
private const val MIN_SIDE = 160
