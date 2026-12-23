package app.wikaiwalk.core.ranking

import app.wikaiwalk.core.wiki.Article
import kotlin.math.ln
import kotlin.math.roundToInt

/** How much each part counts. The start values were chosen by Denis. */
data class Weights(
    val visits: Int = 5,
    val profileFit: Int = 3,
    val closeness: Int = 2,
    val detail: Int = 1,
)

/** Every part goes from 0 to 1, or is null when unknown. [total] goes from 0 to 100. */
data class Score(
    val total: Int,
    val visits: Double?,
    val profileFit: Double?,
    val closeness: Double,
    val detail: Double,
)

data class Spot(val article: Article, val distanceMeters: Double, val score: Score)

/** An unknown part is left out, so it neither helps nor hurts a spot. */
fun score(article: Article, distanceMeters: Double, weights: Weights, profileFit: Double? = null): Score {
    val visits = article.visits?.let { onLogScale(it.toDouble(), FEW_VISITS, MANY_VISITS) }
    val closeness = (1 - distanceMeters / FAR_METERS).coerceIn(0.0, 1.0)
    val detail = onLogScale(article.lengthBytes.toDouble(), SHORT_BYTES, LONG_BYTES)
    val known = listOf(
        visits to weights.visits,
        profileFit to weights.profileFit,
        closeness to weights.closeness,
        detail to weights.detail,
    ).mapNotNull { (part, weight) -> part?.let { it to weight } }
    val sum = known.sumOf { it.second }
    val total = if (sum == 0) NEUTRAL else (100 * known.sumOf { (part, weight) -> part * weight } / sum).roundToInt()
    return Score(total, visits, profileFit, closeness, detail)
}

/**
 * The spots around a point, the best first. Equal scores are sorted by distance, then by id,
 * so that the same walk always gives the same result.
 */
fun rank(articles: List<Article>, latitude: Double, longitude: Double, weights: Weights): List<Spot> =
    withoutSharedPoints(articles)
        .map { article ->
            val distance = article.distanceFrom(latitude, longitude)
            Spot(article, distance, score(article, distance, weights))
        }
        .sortedWith(compareByDescending<Spot> { it.score.total }.thenBy { it.distanceMeters }.thenBy { it.article.id })

/**
 * Articles about an event or a region often carry the exact point of their town. Nobody can
 * stand in front of them, so only the most visited article of each point stays.
 */
private fun withoutSharedPoints(articles: List<Article>): List<Article> = articles
    .groupBy { it.latitude to it.longitude }
    .map { (_, sharing) -> sharing.maxWith(compareBy({ it.visits ?: -1 }, { it.lengthBytes }, { it.id })) }

private fun onLogScale(value: Double, low: Double, high: Double): Double =
    if (value <= low) 0.0 else (ln(value / low) / ln(high / low)).coerceAtMost(1.0)

// Set from real answers of 23 December 2026, see docs/ARCHITECTURE.md.
private const val FEW_VISITS = 10.0
private const val MANY_VISITS = 10_000.0
private const val SHORT_BYTES = 1_000.0
private const val LONG_BYTES = 30_000.0
private const val FAR_METERS = 1_000.0
private const val NEUTRAL = 50
