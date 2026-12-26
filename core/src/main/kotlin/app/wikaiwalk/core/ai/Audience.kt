package app.wikaiwalk.core.ai

/** Who is listening. [Mixed] is no step of the slider, but a switch next to it. */
enum class Ages { Kids, Teens, YoungAdults, Adults, Seniors, Mixed }

enum class GroupSize { One, Two, Group }

/** For whom the AI tells its stories. Both are building blocks of the prompt. */
data class Audience(val ages: Ages = Ages.Adults, val size: GroupSize = GroupSize.One) {
    val agesText: String
        get() = when (ages) {
            Ages.Kids -> "The listeners are children of about 6 to 12 years. Use easy words, short sentences and comparisons from " +
                "their daily life. Explain every difficult word. Be gentle about cruel events. Let them look for something that can be seen here, if the facts allow it."
            Ages.Teens -> "The listeners are teenagers of about 13 to 17 years. Get to the point and pick what is surprising. Take them " +
                "seriously, and do not force youth slang."
            Ages.YoungAdults -> "The listeners are young adults of about 18 to 30 years. Keep it lively, and show what it has to do with today, if the facts allow it."
            Ages.Adults -> "The listeners are adults. Tell it the way you would tell it to a curious adult."
            Ages.Seniors -> "The listeners are older adults. Speak calmly and clearly, one thought after the other, and give history its " +
                "room. Never talk down to them, and do not mention their age."
            Ages.Mixed -> "People of all ages are listening together, from children to grandparents. Use words that children understand, " +
                "with details that adults find interesting too."
        }

    val sizeText: String
        get() = when (size) {
            GroupSize.One -> "One person is listening. Speak to this person directly."
            GroupSize.Two -> "Two people are listening. Speak to both of them, in the plural where the language has one."
            GroupSize.Group -> "A group of three or more people is listening. Speak to all of them, in the plural where the language has one."
        }
}
