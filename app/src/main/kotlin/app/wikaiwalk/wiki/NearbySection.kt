package app.wikaiwalk.wiki

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.location.Direction
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.sights.SightsState
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.NearbyState
import app.wikaiwalk.core.wiki.WikiProblem
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.map.SIGHT_COLOR
import app.wikaiwalk.map.drawPin
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun NearbySection(
    state: NearbyState,
    sights: SightsState,
    places: List<Place>,
    /** The user looks somewhere else on the map. */
    isLooking: Boolean,
    onSelect: (Place) -> Unit,
    thumbnail: suspend (Article) -> ImageBitmap?,
    onOpenSettings: () -> Unit,
) {
    Column {
        Text(stringResource(if (isLooking) R.string.nearby_title_look else R.string.nearby_title), style = MaterialTheme.typography.titleMedium)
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
        if (state.isCountryUnknown) {
            Message(
                stringResource(R.string.country_unknown_title),
                stringResource(R.string.country_unknown),
                MessageAction(stringResource(R.string.country_open), onOpenSettings),
            )
        }
        sights.problem?.let {
            Text(stringResource(R.string.sights_problem) + " " + problemText(it, sights.detail, AiService.Geoapify))
        }
        if (state.searching) Text(stringResource(R.string.nearby_searching))
        when {
            places.isEmpty() -> if (state.articles != null) {
                Text(stringResource(if (isLooking) R.string.nearby_empty_look else R.string.nearby_empty, WikipediaClient.SEARCH_RADIUS_METERS))
            }
            else -> {
                for (place in places) key(place.article.key) { PlaceItem(place, onSelect, thumbnail) }
                Text(stringResource(R.string.nearby_source), style = MaterialTheme.typography.bodySmall)
                if (places.any { it.sight != null }) Text(stringResource(R.string.sights_source), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun PlaceItem(place: Place, onSelect: (Place) -> Unit, thumbnail: suspend (Article) -> ImageBitmap?) {
    val article = place.article
    val distance = whereabouts(place)
    val locale = LocalConfiguration.current.locales[0]
    var isSeen by remember { mutableStateOf(false) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    // Only what is on the screen is loaded.
    if (isSeen) LaunchedEffect(article.imageUrl) { image = thumbnail(article) }
    ListItem(
        leadingContent = {
            val picture = image
            if (picture != null) {
                Image(picture, contentDescription = null, Modifier.size(THUMBNAIL), contentScale = ContentScale.Crop)
            } else {
                Canvas(Modifier.size(THUMBNAIL).background(MaterialTheme.colorScheme.surfaceVariant)) {
                    drawPin(Offset(size.width / 2, size.height * 0.75f), size.width / 6, SIGHT_COLOR, isHollow = false)
                }
            }
        },
        supportingContent = {
            Text(
                if (article.facts != null) {
                    listOfNotNull(distance, place.sight?.kind).joinToString(" · ")
                } else if (article.language == locale.language) {
                    distance
                } else {
                    val language = Locale.forLanguageTag(article.language).displayLanguage
                    stringResource(R.string.nearby_in_language, distance, language)
                },
            )
        },
        modifier = Modifier.onVisibilityChanged { if (it) isSeen = true }.clickable(onClickLabel = stringResource(R.string.nearby_open)) { onSelect(place) },
    ) {
        Text(article.title)
    }
}

/** For example "250 m, north-east". */
@Composable
fun whereabouts(place: Place): String {
    val distance = if (place.distanceMeters < 10_000) {
        stringResource(R.string.nearby_distance, place.distanceMeters.roundToInt())
    } else {
        stringResource(R.string.nearby_distance_far, (place.distanceMeters / 1000).roundToInt())
    }
    val direction = when (place.direction) {
        null -> return distance
        Direction.North -> R.string.direction_north
        Direction.NorthEast -> R.string.direction_north_east
        Direction.East -> R.string.direction_east
        Direction.SouthEast -> R.string.direction_south_east
        Direction.South -> R.string.direction_south
        Direction.SouthWest -> R.string.direction_south_west
        Direction.West -> R.string.direction_west
        Direction.NorthWest -> R.string.direction_north_west
    }
    return stringResource(R.string.nearby_whereabouts, distance, stringResource(direction))
}

private val THUMBNAIL = 56.dp
