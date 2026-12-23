package app.wikaiwalk.wiki

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.wikaiwalk.R
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.NearbyState
import app.wikaiwalk.core.wiki.WikiProblem
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.ui.Message
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun NearbySection(state: NearbyState, places: List<Place>, onOpenArticle: (Article) -> Unit, onListen: (Article) -> Unit) {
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
            places.isEmpty() -> Text(stringResource(R.string.nearby_empty, WikipediaClient.SEARCH_RADIUS_METERS))
            else -> {
                for (place in places) PlaceItem(place, onOpenArticle, onListen)
                Text(stringResource(R.string.nearby_source), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun PlaceItem(place: Place, onOpenArticle: (Article) -> Unit, onListen: (Article) -> Unit) {
    val article = place.article
    val distance = stringResource(R.string.nearby_distance, place.distanceMeters.roundToInt())
    val locale = LocalConfiguration.current.locales[0]
    ListItem(
        supportingContent = {
            Text(
                if (article.language == locale.language) {
                    distance
                } else {
                    val language = Locale.forLanguageTag(article.language).displayLanguage
                    stringResource(R.string.nearby_in_language, distance, language)
                },
            )
        },
        modifier = Modifier.clickable(onClickLabel = stringResource(R.string.listen)) { onListen(article) },
        trailingContent = {
            val description = stringResource(R.string.read_about, article.title)
            TextButton(onClick = { onOpenArticle(article) }, Modifier.semantics { contentDescription = description }) {
                Text(stringResource(R.string.read))
            }
        },
    ) {
        Text(article.title)
    }
}
