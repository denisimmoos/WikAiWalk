package app.wikaiwalk.core.walk

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.places.nearestFirst
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.wiki.Article

/**
 * Says when the user comes near a sight from Wikipedia. The same one counts again after a while, but only for
 * somebody who has left it, not for somebody who sits next to it. In an old town full of sights there is a pause
 * in between. Towns and regions don't count, nobody can stand in front of them.
 */
class NearSights(private val store: TextStore, private val wallClock: WallClock, private val againAfterMinutes: () -> Int) {
    /** When each sight was near, by its [name]. */
    private var seen: Map<String, Long> = store.read(FILE).orEmpty().lines()
        .mapNotNull { line -> line.substringAfterLast(' ').toLongOrNull()?.let { line.substringBeforeLast(' ') to it } }
        .toMap()

    /** Latitude and longitude of the sights that were told and not left since. Also after the app was closed. */
    private var here: Map<String, Pair<Double, Double>> = store.read(HERE_FILE).orEmpty().lines()
        .mapNotNull { line ->
            val parts = line.split(' ', limit = 3)
            val latitude = parts[0].toDoubleOrNull() ?: return@mapNotNull null
            val longitude = parts.getOrNull(1)?.toDoubleOrNull() ?: return@mapNotNull null
            parts.getOrNull(2)?.let { it to (latitude to longitude) }
        }
        .toMap()

    /** The nearest sight that is news, or null. */
    fun at(position: Position, articles: List<Article>): Article? {
        // Only a position that is surely elsewhere says that the user has left. One that jumps around at the edge, a
        // weak one inside a house, or a list of articles that is still loading does not.
        val stillHere = here.filterValues { (latitude, longitude) ->
            distanceMeters(latitude, longitude, position.latitude, position.longitude) <= NEAR_METERS + position.accuracyMeters
        }
        if (stillHere.size < here.size) remember(stillHere)
        if (position.accuracyMeters > NEAR_METERS) return null // It could be anywhere.
        val now = wallClock.epochMillis()
        // A clock that was set back must not silence a sight for longer.
        val today = seen.filterValues { now - it in 0 until DAY_MILLIS }
        val againAfterMillis = againAfterMinutes() * 60_000L
        if (today.values.any { now - it < PAUSE_MILLIS }) return null
        val near = nearestFirst(articles, position.latitude, position.longitude)
            .filter { !it.article.isBroad && it.distanceMeters <= NEAR_METERS }.map { it.article }
        val news = near.filter { it.name !in here && now - (today[it.name] ?: 0) >= againAfterMillis }
        if (news.isEmpty()) return null
        // One signal is enough for all that stand here together.
        seen = today + news.associate { it.name to now }
        remember(here + news.associate { it.name to (it.latitude to it.longitude) })
        store.write(FILE, seen.entries.joinToString("\n") { "${it.key} ${it.value}" })
        return news.first()
    }

    private fun remember(sights: Map<String, Pair<Double, Double>>) {
        here = sights
        store.write(HERE_FILE, sights.entries.joinToString("\n") { (name, at) -> "${at.first} ${at.second} $name" })
    }

    /** The same in every language, so that another profile is no news. */
    private val Article.name get() = wikidataId ?: key

    companion object {
        const val NEAR_METERS = 50.0
        const val PAUSE_MILLIS = 60_000L

        /** What the user can choose, in minutes. The last one is a day. */
        val AGAIN_AFTER_MINUTES = listOf(5, 15, 30, 60, 24 * 60)
        private const val DAY_MILLIS = 24 * 3_600_000L
        private const val FILE = "near.txt"
        private const val HERE_FILE = "near-here.txt"
    }
}
