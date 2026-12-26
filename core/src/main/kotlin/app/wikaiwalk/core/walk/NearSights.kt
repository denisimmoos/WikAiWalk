package app.wikaiwalk.core.walk

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.places.nearestFirst
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.wiki.Article

/**
 * Says when the user comes near a sight from Wikipedia. Each one counts once a day, and in an old town
 * full of sights there is a pause in between. Towns and regions don't count, nobody can stand in front of them.
 */
class NearSights(private val store: TextStore, private val wallClock: WallClock) {
    /** When each sight was near, by [Article.key]. */
    private var seen: Map<String, Long> = store.read(FILE).orEmpty().lines()
        .mapNotNull { line -> line.substringAfterLast(' ').toLongOrNull()?.let { line.substringBeforeLast(' ') to it } }
        .toMap()

    /** The nearest sight that is news, or null. */
    fun at(position: Position, articles: List<Article>): Article? {
        if (position.accuracyMeters > NEAR_METERS) return null // It could be anywhere.
        val now = wallClock.epochMillis()
        // A clock that was set back must not silence a sight for longer.
        val today = seen.filterValues { now - it in 0 until AGAIN_AFTER_MILLIS }
        if (today.values.any { now - it < PAUSE_MILLIS }) return null
        val near = nearestFirst(articles, position.latitude, position.longitude)
            .filter { !it.article.isBroad && it.distanceMeters <= NEAR_METERS }
            .map { it.article }
        val news = near.firstOrNull { it.key !in today } ?: return null
        // One signal is enough for all that stand here together.
        seen = today + near.filter { it.key !in today }.associate { it.key to now }
        store.write(FILE, seen.entries.joinToString("\n") { "${it.key} ${it.value}" })
        return news
    }

    companion object {
        const val NEAR_METERS = 50.0
        const val PAUSE_MILLIS = 60_000L
        const val AGAIN_AFTER_MILLIS = 24 * 3_600_000L
        private const val FILE = "near.txt"
    }
}
