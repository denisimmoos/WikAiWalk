package app.wikaiwalk.core.voice

enum class VoiceGender { Woman, Man }

/** One of the speakers of Google Chirp 3 HD. All of them speak every language. */
data class GoogleSpeaker(val name: String, val gender: VoiceGender)

/** The list of Google's documentation of December 2026. */
val GOOGLE_SPEAKERS: List<GoogleSpeaker> =
    listOf(
        "Kore", "Achernar", "Aoede", "Autonoe", "Callirrhoe", "Despina", "Erinome", "Gacrux", "Laomedeia", "Leda",
        "Pulcherrima", "Sulafat", "Vindemiatrix", "Zephyr",
    ).map { GoogleSpeaker(it, VoiceGender.Woman) } +
        listOf(
            "Charon", "Achird", "Algenib", "Algieba", "Alnilam", "Enceladus", "Fenrir", "Iapetus", "Orus", "Puck",
            "Rasalgethi", "Sadachbia", "Sadaltager", "Schedar", "Umbriel", "Zubenelgenubi",
        ).map { GoogleSpeaker(it, VoiceGender.Man) }

/** The voices for a [language], or none when Google doesn't speak it. */
fun googleOptions(language: String, phoneCountry: String): List<VoiceOption> {
    val locales = LOCALES[language] ?: return emptyList()
    val locale = locales.firstOrNull { it.endsWith("-$phoneCountry") } ?: locales.first()
    return GOOGLE_SPEAKERS.map {
        VoiceOption("$locale$MARK${it.name}", locale.substringAfter('-'), BEST, needsInternet = true, speaker = it)
    }
}

fun isGoogleVoice(name: String): Boolean = MARK in name

/** A voice of Google would read another language with a strong accent. The phone itself checks its own ones. */
fun speaks(voice: String, language: String): Boolean = !isGoogleVoice(voice) || voice.substringBefore(MARK) in LOCALES[language].orEmpty()

/** Null for the voices of the phone, because Android doesn't say it. */
fun genderOf(voice: String): VoiceGender? =
    if (isGoogleVoice(voice)) GOOGLE_SPEAKERS.firstOrNull { it.name == voice.substringAfter(MARK) }?.gender else null

/** What there is to choose from after the user has chosen a [gender]. The voices of the phone stay. */
fun List<VoiceOption>.of(gender: VoiceGender?): List<VoiceOption> =
    filter { gender == null || it.speaker == null || it.speaker.gender == gender }

/** The voice for somebody who has not chosen one. Null means that the phone chooses. */
fun List<VoiceOption>.usual(gender: VoiceGender?): String? = of(gender).firstOrNull { it.speaker != null }?.name

private const val MARK = "-Chirp3-HD-"
private const val BEST = 500

/** The first one is used in all other countries. */
private val LOCALES = listOf(
    "ar-XA", "bn-IN", "bg-BG", "hr-HR", "cs-CZ", "da-DK", "nl-NL", "nl-BE", "en-US", "en-GB", "en-AU", "en-IN", "et-EE", "fi-FI",
    "fr-FR", "fr-CA", "de-DE", "el-GR", "gu-IN", "he-IL", "hi-IN", "hu-HU", "id-ID", "it-IT", "ja-JP", "kn-IN", "ko-KR", "lv-LV",
    "lt-LT", "ml-IN", "mr-IN", "nb-NO", "pl-PL", "pt-BR", "ro-RO", "ru-RU", "sr-RS", "sk-SK", "sl-SI", "es-ES", "es-US", "sw-KE",
    "sv-SE", "ta-IN", "te-IN", "th-TH", "tr-TR", "uk-UA", "ur-IN", "vi-VN",
).groupBy { it.substringBefore('-') }.let { it + mapOf("no" to it.getValue("nb"), "zh" to listOf("cmn-CN")) }
