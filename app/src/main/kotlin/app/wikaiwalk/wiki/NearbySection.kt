package app.wikaiwalk.wiki

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.wikaiwalk.R
import app.wikaiwalk.core.ranking.Spot
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.NearbyState
import app.wikaiwalk.core.wiki.WikiProblem
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.ui.Message
import kotlin.math.roundToInt

@Composable
fun NearbySection(state: NearbyState, spots: List<Spot>, onOpenArticle: (Article) -> Unit, onListen: (Article) -> Unit) {
    Column {
        Text(stringResource(R.string.nearby_title), style = MaterialTheme.typography.titleMedium)
        state.problem?.let {
            Message(
                stringResource(R.string.nearby_problem_title),
                stringResource(
                    when (it) {
                        WikiProblem.NoConnection -> R.string.nearby_no_connection
                        WikiProblem.TooManyRequests -> R.string.nearby_too_many
                        WikiProblem.BadAnswer -> R.string.nearby_bad_answer
                    },
                ),
            )
        }
        if (state.searching) Text(stringResource(R.string.nearby_searching))
        when {
            state.articles == null -> Unit
            spots.isEmpty() -> Text(stringResource(R.string.nearby_empty, WikipediaClient.SEARCH_RADIUS_METERS))
            else -> {
                for (spot in spots) SpotItem(spot, onOpenArticle, onListen)
                Text(stringResource(R.string.nearby_source), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun SpotItem(spot: Spot, onOpenArticle: (Article) -> Unit, onListen: (Article) -> Unit) {
    val article = spot.article
    val distance = stringResource(R.string.nearby_distance, spot.distanceMeters.roundToInt())
    val visits = article.visits?.let { pluralStringResource(R.plurals.nearby_visits, it.toInt(), it) }
        ?: stringResource(R.string.nearby_visits_unknown)
    ListItem(
        overlineContent = { Text(pluralStringResource(R.plurals.nearby_score, spot.score.total, spot.score.total)) },
        supportingContent = {
            Column {
                Text(stringResource(R.string.nearby_details, distance, visits))
                Text(
                    stringResource(
                        R.string.nearby_score_parts,
                        percent(spot.score.visits),
                        percent(spot.score.closeness),
                        percent(spot.score.detail),
                    ),
                )
            }
        },
        modifier = Modifier.clickable(onClickLabel = stringResource(R.string.nearby_open)) { onOpenArticle(article) },
        trailingContent = {
            val description = stringResource(R.string.listen_to, article.title)
            TextButton(onClick = { onListen(article) }, Modifier.semantics { contentDescription = description }) {
                Text(stringResource(R.string.listen))
            }
        },
    ) {
        Text(article.title)
    }
}

@Composable
private fun percent(part: Double?): String =
    part?.let { stringResource(R.string.percent, (it * 100).roundToInt()) } ?: stringResource(R.string.unknown)
