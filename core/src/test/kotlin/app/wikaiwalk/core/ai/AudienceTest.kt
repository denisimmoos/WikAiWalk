package app.wikaiwalk.core.ai

import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AudienceTest {
    private val article = Article(1, "en", "Tower", 0.0, 0.0, "https://x", 1)
    private val profile = Profile(1, "x", "Tell me about waves.")
    private val kids = Audience(Ages.Kids, GroupSize.Two)

    @Test
    fun `stories, answers and the guide are told for the listeners`() {
        val prompts = listOf(
            StoryPrompt.of(article, listOf("Text."), profile, "en", 150, audience = kids),
            StoryPrompt.guide(article, "Town", emptyList(), profile, "en", 150, audience = kids),
            StoryPrompt.question(article, listOf("Text."), profile, "en", "", emptyList(), "Why?", WayOn.GoesOn(null), audience = kids),
        )
        for (prompt in prompts) {
            assertTrue(kids.agesText in prompt.rules && kids.sizeText in prompt.rules)
            assertTrue(prompt.rules.indexOf("Tell me about waves.") < prompt.rules.indexOf(kids.agesText), "the own words come first")
            assertEquals(prompt.rules, prompt.blocks.joinToString("\n\n") { it.text }, "the user sees all of it")
        }
    }

    @Test
    fun `every choice says something else`() {
        assertEquals(Ages.entries.size, Ages.entries.map { Audience(it).agesText }.toSet().size)
        assertEquals(GroupSize.entries.size, GroupSize.entries.map { Audience(size = it).sizeText }.toSet().size)
    }

    @Test
    fun `a profile can have its own listeners, and old settings mean one adult`() {
        val store = MemoryTextStore()
        store.write("settings.json", """{"profiles":[{"id":1,"name":"Old"}],"chosenId":1,"nextId":2}""")
        val settings = SettingsKeeper(store) { "en" }
        assertEquals(Audience(Ages.Adults, GroupSize.One), settings.effective.value.audience)
        settings.change { copy(global = global.copy(ages = Ages.Mixed, groupSize = GroupSize.Group)) }
        assertEquals(Audience(Ages.Mixed, GroupSize.Group), settings.effective.value.audience)
        settings.change { save(chosen.copy(ages = Ages.Seniors)) }
        assertEquals(Audience(Ages.Seniors, GroupSize.Group), settings.effective.value.audience)
        settings.change { save(chosen.withoutOwnValues()) }
        assertEquals(Audience(Ages.Mixed, GroupSize.Group), settings.effective.value.audience)
    }

    /** An AI said "Give me a moment." to a German profile, because this stood in its prompt as an example. */
    @Test
    fun `no prompt gives the AI an English sentence to say, and each short sentence names the language`() {
        val article = Article(1, "fr", "Tour", 0.0, 0.0, "", 1)
        val ways = listOf(WayOn.Nothing, WayOn.Begins, WayOn.GoesOn("Hier."), WayOn.Ends("Hier.")) + WayOn.GoesBack("Turm")
        val rules = ways.flatMap { way ->
            WikiHelp.entries.flatMap { wiki ->
                SearchHelp.entries.flatMap { help ->
                    (WayBack.entries.map { it.text } zip Moment.entries.map { it.text }).map { (back, moment) ->
                        StoryPrompt.question(
                            article, listOf("Texte."), Profile(), "de", "", emptyList(), "Warum?", way, back, help = help, wiki = wiki, moment = moment,
                        ).rules
                    }
                }
            }
        }
        for (rule in rules) {
            val quoted = Regex("\"[^\"]+\"").findAll(rule).map { it.value }.toList() - "\"Turm\""
            assertTrue(quoted.isEmpty(), "$quoted")
            val short = rule.lines().flatMap { it.split(". ") }.filter { Regex("one (very )?(short|plain),?( friendly)? sentence") in it }
            assertTrue(short.isNotEmpty() && short.all { "in German" in it }, "$short")
        }
    }
}
