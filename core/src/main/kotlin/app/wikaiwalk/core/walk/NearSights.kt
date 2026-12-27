package app.wikaiwalk.core.walk

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.places.nearestFirst
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.wiki.Article

/**
 * Says when the user comes near a sight from Wikipedia. The same one counts again after a while, but only for
 * somebody who has left it, not for somebody who sits next to it. In an old town full of sights there is a pause
 * in between. Towns and regions don't count, nobody can stand in front of them.
 */
class NearSights(private val store: TextStore, private val wallClock: WallClock, private val againAfterMinutes: () -> Int) {
    /** When each sight was near, by [Article.key]. */
    private var seen: Map<String, Long> = store.read(FILE).orEmpty().lines()
        .mapNotNull { line -> line.substringAfterLast(' ').toLongOrNull()?.let { line.substringBeforeLast(' ') to it } }
        .toMap()

    /** The sights that were told and not left since, with the last time the user was seen there. */
    private var here = emptyMap<String, Long>()

    /** The nearest sight that is news, or null. */
    fun at(position: Position, articles: List<Article>): Article? {
        if (position.accuracyMeters > NEAR_METERS) return null // It could be anywhere.
        val now = wallClock.epochMillis()
        // A clock that was set back must not silence a sight for longer.
        val today = seen.filterValues { now - it in 0 until DAY_MILLIS }
        val againAfterMillis = againAfterMinutes() * 60_000L
        val places = nearestFirst(articles, position.latitude, position.longitude).filter { !it.article.isBroad }
        // A position that jumps around at the edge is no way back. Nobody looks while the app is off, so it can't stay for ever.
        val around = places.filter { it.distanceMeters <= NEAR_METERS + position.accuracyMeters }.map { it.article.key }.toSet()
        here = here.filter { (key, last) -> key in around && now - last in 0 until againAfterMillis }.mapValues { now }
        if (today.values.any { now - it < PAUSE_MILLIS }) return null
        val near = places.filter { it.distanceMeters <= NEAR_METERS }.map { it.article }
        val news = near.filter { it.key !in here && now - (today[it.key] ?: 0) >= againAfterMillis }
        if (news.isEmpty()) return null
        // One signal is enough for all that stand here together.
        val told = news.associate { it.key to now }
        seen = today + told
        here = here + told
        store.write(FILE, seen.entries.joinToString("\n") { "${it.key} ${it.value}" })
        return news.first()
    }

    companion object {
        const val NEAR_METERS = 50.0
        const val PAUSE_MILLIS = 60_000L

        /** What the user can choose, in minutes. The last one is a day. */
        val AGAIN_AFTER_MINUTES = listOf(5, 15, 30, 60, 24 * 60)
        private const val DAY_MILLIS = 24 * 3_600_000L
        private const val FILE = "near.txt"
    }
}
