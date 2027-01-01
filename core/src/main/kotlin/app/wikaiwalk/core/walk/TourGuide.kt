package app.wikaiwalk.core.walk

import app.wikaiwalk.core.wiki.Article

/** What the guide says between the stories of an automatic tour. */
data class GuideLine(val kind: Kind, val leftMinutes: Int = 0, val moreMinutes: Int = 0, /** Of a [Kind.isHint]. */ val inMinutes: Int = 0, /** The tour begins with it. */ val isStart: Boolean = false) {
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

        /** Likely from [inMinutes] on, or with 0 at any time. */
        Rain,
        Snow,
        Thunderstorm,

        /** The sun sets soon. */
        Sunset,

        /** The same, and there are hardly any clouds. */
        SunsetClear,
        Sunrise,

        /** At the start: likely on the way, but not soon. */
        RainLater,
        SnowLater,
        ThunderstormLater,

        /** At the start: it is or gets hot. */
        Hot,

        /** At the start: it falls already, and goes on or probably ends on the way. */
        RainStays,
        RainEnds,
        SnowFalls,
        ThunderstormNear,

        /** At the start, and dry. By day, in the dark, and while the sun rises or sets. */
        Sunny,
        StarryNight,
        ClearSky,
        Cloudy,
        Foggy,

        /** Smoke, dust or ash. */
        BadAir,
        Windy,

        /** At the start: the same together with the cold or the heat, because the guide says only one thing. */
        ColdRain,
        ColdRainStays,
        ColdRainEnds,
        ColdSunny,
        ColdStarry,
        ColdDry,
        ColdFog,
        ColdWind,
        HotRain,
        HotStorm,

        /** At the start: the same together with a strong wind. */
        WindyRain,
        WindySnow,

        /** At the start: rain that freezes on the ground. */
        Ice,
        ;

        /** A remark about the sky, see [SkyWatch]. */
        val isHint: Boolean get() = this >= Rain

        /** Known from OpenWeather. */
        val usesWeather: Boolean get() = isHint && this != Sunset && this != Sunrise
    }

    val isQuestion: Boolean get() = kind == Kind.Ask || kind == Kind.AskNothingNear || kind == Kind.AskLast
}

interface TourGuide {
    /** Comes back when it was said, or when it can't be said. A cancelled one is silent at once. */
    suspend fun say(line: GuideLine)

    /** Whether it knows its words, or can't get them. They are written at the start of a tour. */
    val isReady: Boolean get() = true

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
