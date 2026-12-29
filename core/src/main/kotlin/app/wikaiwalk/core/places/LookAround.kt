@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.places

import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.sights.NearbySights
import app.wikaiwalk.core.sights.Sight
import app.wikaiwalk.core.sights.SightsState
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.NearbyArticles
import app.wikaiwalk.core.wiki.NearbyState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.transformLatest
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/** What was found while looking around. The newest comes first. */
data class LookedAt(
    val nearby: NearbyState = NearbyState(),
    val sightsState: SightsState = SightsState(),
    val articles: List<Article> = emptyList(),
    val sights: List<Sight> = emptyList(),
)

/** Finds places where the user looks on the map, far away from where they are. */
class LookAround(
    private val nearbyArticles: NearbyArticles,
    private val nearbySights: NearbySights,
    private val background: CoroutineContext = EmptyCoroutineContext,
    /** Nothing is asked while nobody looks. */
    private val isWatched: StateFlow<Boolean> = MutableStateFlow(true),
) {
    /**
     * Asks only after the map has stood still, so a long way over the map costs no requests. What was
     * found on the way stays.
     */
    fun at(middles: Flow<Position>): Flow<LookedAt> {
        val still = middles.transformLatest {
            delay(STILL_MILLIS)
            while (true) {
                isWatched.first { isWatched -> isWatched }
                emit(it)
                // Costs nothing when the answer is saved. After a failure it is another try.
                delay(TRY_AGAIN_MILLIS)
            }
        }
        return combine(
            nearbyArticles.around(still).onStart { emit(NearbyState()) },
            nearbySights.around(still).onStart { emit(SightsState()) },
            ::Pair,
        ).runningFold(LookedAt()) { all, (nearby, sights) ->
            LookedAt(
                nearby,
                sights,
                (nearby.articles.orEmpty() + all.articles).distinctBy { it.wikidataId ?: it.key }.take(MOST),
                (sights.sights + all.sights).distinctBy { it.id }.take(MOST),
            )
        }.flowOn(background)
    }

    companion object {
        const val STILL_MILLIS = 1000L
        const val TRY_AGAIN_MILLIS = 15_000L
        const val MOST = 300
    }
}

/** With the distance from the user, but sorted by how near they are to the middle of the map. */
fun nearestToMiddle(
    articles: List<Article>,
    sights: List<Sight>,
    userLatitude: Double,
    userLongitude: Double,
    middleLatitude: Double,
    middleLongitude: Double,
): List<Place> = nearestFirst(articles.distinctBy { it.wikidataId ?: it.key }, userLatitude, userLongitude, sights.distinctBy { it.id })
    // What is around the user doesn't belong in the list of a far away town.
    .filter { it.article.distanceFrom(middleLatitude, middleLongitude) < FURTHEST_FROM_MIDDLE_METERS }
    .sortedWith(compareBy({ it.article.isBroad }, { it.article.distanceFrom(middleLatitude, middleLongitude) }, { it.article.id }))

private const val FURTHEST_FROM_MIDDLE_METERS = 50_000
