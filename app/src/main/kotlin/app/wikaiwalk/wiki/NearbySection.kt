package app.wikaiwalk.wiki

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.wikaiwalk.R
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.NearbyState
import app.wikaiwalk.core.wiki.WikiProblem
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.ui.Message
import kotlin.math.roundToInt

@Composable
fun NearbySection(state: NearbyState, position: Position, onOpenArticle: (Article) -> Unit) {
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
        val articles = state.articles
        when {
            articles == null -> Unit
            articles.isEmpty() -> Text(stringResource(R.string.nearby_empty, WikipediaClient.SEARCH_RADIUS_METERS))
            else -> {
                val sorted = remember(articles, position) {
                    articles.map { it to it.distanceFrom(position.latitude, position.longitude) }.sortedBy { it.second }
                }
                for ((article, meters) in sorted) ArticleItem(article, meters, onOpenArticle)
                Text(stringResource(R.string.nearby_source), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ArticleItem(article: Article, meters: Double, onOpenArticle: (Article) -> Unit) {
    val distance = stringResource(R.string.nearby_distance, meters.roundToInt())
    val visits = article.visits?.let { pluralStringResource(R.plurals.nearby_visits, it.toInt(), it) }
        ?: stringResource(R.string.nearby_visits_unknown)
    ListItem(
        supportingContent = { Text(stringResource(R.string.nearby_details, distance, visits)) },
        modifier = Modifier.clickable(onClickLabel = stringResource(R.string.nearby_open)) { onOpenArticle(article) },
    ) {
        Text(article.title)
    }
}
