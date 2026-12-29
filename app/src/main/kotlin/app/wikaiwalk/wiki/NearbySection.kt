package app.wikaiwalk.wiki

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.location.Direction
import app.wikaiwalk.core.location.distanceMeters
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.sights.SightsState
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.NearbyState
import app.wikaiwalk.core.wiki.WikiProblem
import app.wikaiwalk.core.wiki.appLanguageOf
import app.wikaiwalk.core.wiki.WikipediaClient
import app.wikaiwalk.map.drawPin
import app.wikaiwalk.settings.languageName
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.name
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
    /** In place of distance and language. */
    note: (@Composable (Place) -> String?)? = null,
) {
    Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) {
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
        if (state.searching || isLooking && state.articles == null && state.problem == null) SmallText(stringResource(R.string.nearby_searching))
        when {
            places.isEmpty() -> if (state.articles != null) {
                Text(stringResource(if (isLooking) R.string.nearby_empty_look else R.string.nearby_empty, WikipediaClient.SEARCH_RADIUS_METERS))
            }
            else -> {
                for (place in places) key(place.article.key) { PlaceItem(place, onSelect, thumbnail, note = note?.invoke(place)) }
                SmallText(stringResource(R.string.nearby_source))
                if (places.any { it.sight != null }) SmallText(stringResource(R.string.sights_source))
            }
        }
    }
}

@Composable
fun PlaceItem(
    place: Place,
    onSelect: (Place) -> Unit,
    thumbnail: suspend (Article) -> ImageBitmap?,
    modifier: Modifier = Modifier,
    /** Stands below the name, in place of distance and language. */
    note: String? = null,
    imageSize: DpSize = DpSize(108.dp, 80.dp),
    /** What a tap does. */
    tap: Modifier = Modifier.clickable(onClickLabel = stringResource(R.string.nearby_open), role = Role.Button) { onSelect(place) },
    /** At the right of the name. */
    end: (@Composable () -> Unit)? = null,
) {
    val article = place.article
    val distance = whereabouts(place)
    val locale = LocalConfiguration.current.locales[0]
    var isSeen by remember { mutableStateOf(false) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    // Only what is on the screen is loaded.
    if (isSeen) LaunchedEffect(article.imageUrl) { image = thumbnail(article) }
    Row(
        modifier.fillMaxWidth().onVisibilityChanged(minFractionVisible = 0.01f) { if (it) isSeen = true }
            .clip(IMAGE_SHAPE)
            .then(tap),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val picture = image
        if (picture != null) {
            Image(picture, contentDescription = null, Modifier.size(imageSize).clip(IMAGE_SHAPE), contentScale = ContentScale.Crop)
        } else {
            Canvas(Modifier.size(imageSize).background(Brand.Bubble, IMAGE_SHAPE)) {
                drawPin(Offset(size.width / 2, size.height * 0.8f), 36.dp, Brand.Blue, symbol = article.symbol)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(article.name(), style = MaterialTheme.typography.titleMedium)
            SmallText(
                note ?: if (article.facts != null) {
                    listOfNotNull(distance.ifEmpty { null }, place.sight?.kind).joinToString(" · ")
                } else if (article.language == appLanguageOf(locale.language)) {
                    distance
                } else if (distance.isEmpty()) {
                    languageName(article.language)
                } else {
                    stringResource(R.string.nearby_in_language, distance, languageName(article.language))
                },
            )
        }
        end?.invoke()
    }
}

/** Where the user looks or walks to, in degrees clockwise from north, or null when that isn't sure. */
val LocalWay = compositionLocalOf<Double?> { null }

@Composable
fun distanceText(place: Place): String = distanceText(place.distanceMeters)

@Composable
fun distanceText(meters: Double): String = if (meters < 10_000) {
    stringResource(R.string.nearby_distance, meters.roundToInt())
} else {
    stringResource(R.string.nearby_distance_far, (meters / 1000).roundToInt())
}

/** For example "250 m, on your left", or "250 m, north-east" when nobody knows where the user looks. Empty while the own position is unknown. */
@Composable
fun whereabouts(place: Place): String {
    if (!place.isDistanceKnown) return ""
    val distance = distanceText(place)
    val direction = when (place.side(LocalWay.current)) {
        null -> null
        Direction.North -> R.string.side_ahead
        Direction.NorthEast -> R.string.side_ahead_right
        Direction.East -> R.string.side_right
        Direction.SouthEast -> R.string.side_behind_right
        Direction.South -> R.string.side_behind
        Direction.SouthWest -> R.string.side_behind_left
        Direction.West -> R.string.side_left
        Direction.NorthWest -> R.string.side_ahead_left
    } ?: when (place.direction) {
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

private val IMAGE_SHAPE = RoundedCornerShape(14.dp)
