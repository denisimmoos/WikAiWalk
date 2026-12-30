package app.wikaiwalk.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.location.Distances
import app.wikaiwalk.ui.ChoiceCard
import app.wikaiwalk.ui.lengthText
import app.wikaiwalk.ui.phoneDistances

@Composable
fun distancesName(distances: Distances?): String = stringResource(
    when (distances) {
        null -> R.string.distances_phone
        Distances.Kilometres -> R.string.distances_kilometres
        Distances.Miles -> R.string.distances_miles
    },
)

/** For the whole app. Null means as on the phone. */
@Composable
fun DistancesSetting(chosen: Distances?, onChange: (Distances?) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val resources = LocalResources.current
    for (distances in listOf(null) + Distances.entries) {
        val example = when (distances) {
            null -> stringResource(R.string.distances_now, distancesName(phoneDistances()).lowercase())
            else -> stringResource(R.string.distances_example, resources.lengthText(SHORT, distances), resources.lengthText(LONG, distances))
        }
        ChoiceCard(distancesName(distances), example, chosen == distances) { onChange(distances) }
    }
}

private const val SHORT = 230.0
private const val LONG = 1_170.0
