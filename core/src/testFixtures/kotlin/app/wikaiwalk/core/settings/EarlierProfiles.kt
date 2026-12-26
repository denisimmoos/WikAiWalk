package app.wikaiwalk.core.settings

import app.wikaiwalk.core.ai.Ages
import app.wikaiwalk.core.ai.GroupSize
import app.wikaiwalk.core.storage.MemoryTextStore

/** The examples of the versions before 0.34. Whoever has them keeps them. */
val EARLIER_PROFILES = listOf(
    Profile(1, "Surfer dude", "Laid back. Tell me about the city, the waves and the best surfing spots."),
    Profile(2, "History fan", "I love history. Tell me what happened at the place where I am standing."),
    Profile(3, "Mit Kindern", "Kurze, lustige Geschichten für zwei Kinder, mit einer kleinen Aufgabe.", language = "de", ages = Ages.Kids, groupSize = GroupSize.Two),
)

/** A phone where an earlier version was used. The surfer is chosen. */
fun storeOfEarlierVersion() = MemoryTextStore().apply {
    val profiles = EARLIER_PROFILES.joinToString {
        fun text(value: Any?) = if (value == null) "null" else "\"$value\""
        """{"id":${it.id},"name":${text(it.name)},"words":${text(it.words)},"language":${text(it.language)},"ages":${text(it.ages)},"groupSize":${text(it.groupSize)}}"""
    }
    write(SettingsKeeper.FILE, """{"profiles":[$profiles],"chosenId":1,"nextId":4}""")
}
