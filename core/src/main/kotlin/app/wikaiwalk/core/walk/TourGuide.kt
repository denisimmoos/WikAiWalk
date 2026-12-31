package app.wikaiwalk.core.walk

import app.wikaiwalk.core.wiki.Article

/** What the guide says between the stories of an automatic tour. */
data class GuideLine(val kind: Kind, val leftMinutes: Int = 0, val moreMinutes: Int = 0) {
    enum class Kind {
        /** The tour is nearly over. Does the user want more time? */
        Ask,

        /** The same, and nothing new is near. */
        AskNothingNear,

        /** A story has taken all the time that was left. */
        AskLast,

        /** The user has added time. */
        Nice,
        Bye,
    }

    val isQuestion: Boolean get() = kind == Kind.Ask || kind == Kind.AskNothingNear || kind == Kind.AskLast
}

interface TourGuide {
    /** Comes back when it was said, or when it can't be said. A cancelled one is silent at once. */
    suspend fun say(line: GuideLine)

    /** The end is near, but a story is running. */
    fun knock()

    object Silent : TourGuide {
        override suspend fun say(line: GuideLine) = Unit
        override fun knock() = Unit
    }
}

/** For a tour that nobody keeps. */
internal object NoLog : TourLog {
    override fun onStart() = Unit
    override fun onRun() = Unit
    override fun onRest() = Unit
    override fun onStory(article: Article) = Unit
    override fun onTold(article: Article) = Unit
    override fun onEnd(): Long? = null
    override fun onMore(id: Long) = Unit
}
