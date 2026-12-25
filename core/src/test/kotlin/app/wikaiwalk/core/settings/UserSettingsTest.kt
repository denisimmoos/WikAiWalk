package app.wikaiwalk.core.settings

import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.voice.VoiceGender
import app.wikaiwalk.core.voice.VoiceSound
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UserSettingsTest {
    private val store = MemoryTextStore()
    private var phone = "en"
    private fun keeper() = SettingsKeeper(store) { phone }

    @Test
    fun `starts with the three examples and the language of the phone`() {
        phone = "fr"
        val keeper = keeper()
        assertEquals(listOf("Surfer dude", "History fan", "Mit Kindern"), keeper.user.value.profiles.map { it.name })
        assertEquals(Settings(language = "fr"), keeper.effective.value)
        phone = "it"
        keeper.refresh()
        assertEquals("it", keeper.effective.value.language)
    }

    @Test
    fun `a value of the profile wins, and clearing it brings the global value back`() {
        val keeper = keeper()
        keeper.change { copy(global = global.copy(language = "es", speakingSpeed = 1.5f)) }
        assertEquals("es" to 1.5f, keeper.effective.value.let { it.language to it.speakingSpeed })
        keeper.change { save(chosen.copy(language = "ja", speakingSpeed = 0.75f)) }
        assertEquals("ja" to 0.75f, keeper.effective.value.let { it.language to it.speakingSpeed })
        keeper.change { save(chosen.withoutOwnValues()) }
        assertEquals("es" to 1.5f, keeper.effective.value.let { it.language to it.speakingSpeed })
        assertEquals("Surfer dude", keeper.user.value.chosen.name)
    }

    @Test
    fun `length and voice follow the same rule, and a voice counts only for its language`() {
        val keeper = keeper()
        assertEquals(150, keeper.effective.value.storySeconds)
        keeper.change { copy(global = global.copy(storySeconds = 300, voices = mapOf("en" to "Ann", "de" to "Uwe"))) }
        assertEquals(300, keeper.effective.value.storySeconds)
        keeper.change { save(chosen.copy(storySeconds = 30, voice = "Bob")) }
        val own = keeper().effective.value
        assertEquals(30 to mapOf("en" to "Bob", "de" to "Uwe"), own.storySeconds to own.voices)
        assertTrue(keeper.user.value.chosen.hasOwnValues)
        keeper.change { save(chosen.withoutOwnValues()) }
        assertEquals(300 to "Ann" as String?, keeper.effective.value.let { it.storySeconds to it.voices["en"] })
        assertFalse(keeper.user.value.chosen.hasOwnValues)
        assertEquals(listOf("fr", "de"), keeper.user.value.languages("fr"))
    }

    @Test
    fun `woman or man replaces the voices that don't fit, for all profiles or for one`() {
        val kore = "en-US-Chirp3-HD-Kore"
        val puck = "de-DE-Chirp3-HD-Puck"
        val keeper = keeper()
        keeper.change { copy(global = global.copy(voices = mapOf("en" to kore, "de" to puck, "fr" to "phone")).withGender(VoiceGender.Man)) }
        assertEquals(VoiceGender.Man to mapOf("de" to puck), keeper.effective.value.let { it.voiceGender to it.voices })
        // A voice that is chosen afterwards counts, also one of the phone.
        keeper.change { copy(global = global.copy(voices = global.voices + ("fr" to "phone"))) }
        assertEquals(mapOf("de" to puck, "fr" to "phone"), keeper.effective.value.voices)
        keeper.change { save(chosen.copy(voice = "en-US-Chirp3-HD-Charon").withGender(VoiceGender.Woman)) }
        assertEquals(VoiceGender.Woman to emptyMap<String, String>(), keeper().effective.value.let { it.voiceGender to it.voices })
        assertEquals(VoiceGender.Man, keeper.user.value.global.voiceGender)
        keeper.change { save(chosen.copy(voice = kore).withGender(null)) }
        assertEquals(kore, keeper.effective.value.voices["en"])
        keeper.change { save(chosen.withoutOwnValues()) }
        assertEquals(VoiceGender.Man, keeper.effective.value.voiceGender)
    }

    @Test
    fun `the pitch of the profile wins, and it stays within its limits`() {
        val keeper = keeper()
        assertEquals(VoiceSound(1f, 0), keeper.effective.value.sound)
        keeper.change { copy(global = global.copy(voicePitch = 3)).save(chosen.copy(voicePitch = 0)) }
        assertEquals(0, keeper().effective.value.voicePitch)
        keeper.change { save(chosen.withoutOwnValues()) }
        assertEquals(3, keeper().effective.value.voicePitch)
        assertEquals(1f, VoiceSound().pitchFactor)
        assertEquals(VoiceSound(pitch = 5).pitchFactor, VoiceSound(pitch = 99).pitchFactor)
        assertTrue(VoiceSound(pitch = -1).pitchFactor in 0.94f..0.95f)
    }

    @Test
    fun `choosing another profile changes what counts`() {
        val keeper = keeper()
        keeper.change { choose(3) }
        assertEquals("de", keeper.effective.value.language)
        keeper.change { choose(99) }
        assertEquals(3, keeper.user.value.chosen.id)
    }

    @Test
    fun `everything survives a restart`() {
        keeper().change {
            save(Profile(name = "Food lover", words = "What do people eat here?", language = "es", speakingSpeed = 1.25f))
                .copy(global = GlobalSettings(language = "de", speakingSpeed = 0.875f))
        }
        val again = keeper().user.value
        assertEquals("Food lover", again.chosen.name)
        assertEquals(4, again.profiles.size)
        assertEquals(GlobalSettings(language = "de", speakingSpeed = 0.875f), again.global)
        assertEquals("es", keeper().effective.value.language)
    }

    @Test
    fun `files of an older and of a newer version can be read`() {
        store.texts[SettingsKeeper.FILE] =
            """{"profiles":[{"id":7,"name":"Old","future":true}],"chosenId":7,"nextId":8,"somethingNew":{"a":1}}"""
        val user = keeper().user.value
        assertEquals(Profile(7, "Old"), user.chosen)
        assertEquals(GlobalSettings(), user.global)
    }

    @Test
    fun `the last profile cannot be deleted`() {
        val one = UserSettings().choose(2).delete(2).delete(3)
        assertEquals(listOf(1L), one.profiles.map { it.id })
        assertEquals(1, one.chosen.id)
        assertFalse(one.canDelete)
        assertEquals(one, one.delete(1))
    }

    @Test
    fun `a deleted number is not used again`() {
        val user = UserSettings().save(Profile(name = "A")).delete(4).save(Profile(name = "B"))
        assertEquals("B", user.chosen.name)
        assertEquals(5, user.chosen.id)
    }

    @Test
    fun `the speed changes where it comes from`() {
        val global = UserSettings().withSpeed(1.5f)
        assertEquals(1.5f, global.global.speakingSpeed)
        assertEquals(null, global.chosen.speakingSpeed)
        val own = global.save(global.chosen.copy(speakingSpeed = 1f)).withSpeed(0.75f)
        assertEquals(0.75f, own.chosen.speakingSpeed)
        assertEquals(1.5f, own.global.speakingSpeed)
    }

    @Test
    fun `reset keeps the profiles`() {
        val user = UserSettings(global = GlobalSettings("es", 2f, 60, mapOf("es" to "Eva"), "https://example.org")).choose(2)
        assertEquals(UserSettings().choose(2), user.withDefaultGlobals())
    }

    @Test
    fun `a broken file is kept, and the app starts with the examples`() {
        for (broken in listOf("{\"profiles\":[{", "{\"profiles\":[]}")) {
            store.texts[SettingsKeeper.FILE] = broken
            assertEquals(UserSettings(), keeper().user.value)
            assertEquals(broken, store.texts[SettingsKeeper.BROKEN_FILE])
        }
        assertTrue(SettingsKeeper.FILE in store.texts)
    }
}
