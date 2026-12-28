package app.wikaiwalk.voice

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.wikaiwalk.MainActivity
import app.wikaiwalk.Pages
import app.wikaiwalk.R
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.voice.VoiceSound

/** The voice in the global settings and in a profile. */
internal class VoicePages(activity: MainActivity) : Pages(activity) {
    @Composable
    fun GlobalVoice(global: GlobalSettings, languages: List<String>) {
        val sound = VoiceSound(global.speakingSpeed, global.voicePitch)
        GenderSetting(voices, global.voiceGender, global = null, isProfile = false) { options.changeGlobal(global.withGender(it)) }
        for (language in languages) {
            VoiceSetting(
                model = voices,
                language = language,
                own = global.voices[language],
                global = null,
                isInherited = false,
                gender = global.voiceGender,
                sound = sound,
                onChange = { options.changeGlobalVoice(language, it) },
                onMore = apps::installVoice,
            )
        }
    }

    @Composable
    fun GlobalPitch(global: GlobalSettings, language: String) = PitchSetting(
        voices,
        language,
        voice = global.voices[language] ?: voices.usual(language, global.voiceGender),
        speed = global.speakingSpeed,
        own = global.voicePitch,
        onChange = { options.changeGlobal(global.copy(voicePitch = it)) },
    )

    @Composable
    fun profileVoiceName(draft: Profile, global: GlobalSettings, language: String): String {
        val gender = draft.voiceGender ?: global.voiceGender
        val name = shortVoiceName(voices, language, draft.voiceFor(language) ?: global.voicesFor(draft.voiceGender)[language], gender)
        return if (draft.voiceFor(language) == null && draft.voiceGender == null) stringResource(R.string.setting_global, name) else name
    }

    /** What is heard and shown is the [draft], also before it is saved. */
    @Composable
    fun ProfileVoice(draft: Profile, global: GlobalSettings, language: String) {
        val gender = draft.voiceGender ?: global.voiceGender
        val globalVoice = global.voicesFor(draft.voiceGender)[language]
        val speed = draft.speakingSpeed ?: global.speakingSpeed
        GenderSetting(voices, draft.voiceGender, global.voiceGender, isProfile = true) { options.draft = draft.withGender(it) }
        VoiceSetting(
            model = voices,
            language = language,
            own = draft.voiceFor(language),
            global = globalVoice,
            isInherited = draft.voiceGender == null || globalVoice != null,
            gender = gender,
            sound = VoiceSound(speed, draft.voicePitch ?: global.voicePitch),
            onChange = { options.draft = draft.copy(voice = it) },
            onMore = apps::installVoice,
        )
        PitchSetting(
            voices,
            language,
            voice = draft.voiceFor(language) ?: globalVoice ?: voices.usual(language, gender),
            speed = speed,
            own = draft.voicePitch,
            global = global.voicePitch,
            onChange = { options.draft = draft.copy(voicePitch = it) },
        ) { options.draft = draft.copy(voicePitch = null) }
    }
}
