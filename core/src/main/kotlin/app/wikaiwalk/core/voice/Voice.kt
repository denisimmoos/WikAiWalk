package app.wikaiwalk.core.voice

import java.io.File

enum class VoiceResult {
    Done,

    /** The phone has no voice for this language. The user can install one. */
    NoVoice,
    Failed,
}

/** One of the voices to choose from. */
data class VoiceOption(
    val name: String,
    /** For example `AT`, empty when unknown. */
    val country: String,
    /** 100 is very low, 300 normal, 500 very high. */
    val quality: Int,
    val needsInternet: Boolean,
    /** Only for the voices of Google. Those of the phone have no real names. */
    val speaker: GoogleSpeaker? = null,
)

/** Google first, then the best ones, those from the phone's own country before the others. */
fun bestFirst(options: List<VoiceOption>, phoneCountry: String): List<VoiceOption> = options.sortedWith(
    compareBy<VoiceOption> { it.speaker == null }
        .thenByDescending { it.country == phoneCountry }
        .thenByDescending { it.quality }
        .thenBy { it.needsInternet }
        .thenBy { it.country }
        .thenBy { if (it.speaker == null) it.name else "" }, // Google's stay in the order of their list.
)

/** Turns text into a sound file. */
interface Voice {
    /** [voice] is the name of a [VoiceOption]. Without one, the phone chooses. */
    suspend fun speakToFile(text: String, language: String, file: File, voice: String? = null): VoiceResult

    suspend fun options(language: String): List<VoiceOption>
}
