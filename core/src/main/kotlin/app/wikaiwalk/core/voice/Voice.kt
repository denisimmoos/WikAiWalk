package app.wikaiwalk.core.voice

import java.io.File

enum class VoiceResult {
    Done,

    /** The phone has no voice for this language. The user can install one. */
    NoVoice,
    Failed,
}

/** Turns text into a sound file. */
interface Voice {
    suspend fun speakToFile(text: String, language: String, file: File): VoiceResult
}
