package app.wikaiwalk.tour

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.TourUiState
import app.wikaiwalk.core.tour.TourPhase
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import kotlin.math.roundToInt

@Composable
fun TourSection(
    state: TourUiState,
    onStart: () -> Unit,
    onContinue: () -> Unit,
    onForget: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
) {
    val tour = state.tour
    if (!tour.isRunning && state.isInterrupted) {
        Message(
            stringResource(R.string.tour_interrupted_title),
            stringResource(R.string.tour_interrupted),
            MessageAction(stringResource(R.string.tour_continue), onContinue),
            MessageAction(stringResource(R.string.tour_forget), onForget),
        )
        return
    }
    if (!tour.isRunning) {
        Button(onStart) { Text(stringResource(R.string.tour_start)) }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.tour_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(
                when {
                    tour.isPaused -> R.string.tour_paused
                    tour.phase == TourPhase.Searching -> R.string.tour_searching
                    tour.phase == TourPhase.Preparing -> R.string.tour_preparing
                    tour.phase == TourPhase.Speaking -> R.string.tour_speaking
                    tour.phase == TourPhase.Quiet -> R.string.tour_quiet
                    else -> R.string.tour_walking
                },
            ),
        )
        val next = state.next
        Text(
            if (next == null) {
                stringResource(R.string.tour_no_next)
            } else {
                stringResource(R.string.tour_next, next.article.title, next.distanceMeters.roundToInt())
            },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // A story has its own button to pause.
            if (tour.phase != TourPhase.Speaking) {
                if (tour.isPaused) {
                    Button(onResume) { Text(stringResource(R.string.tour_resume)) }
                } else {
                    OutlinedButton(onPause) { Text(stringResource(R.string.tour_pause)) }
                }
            }
            OutlinedButton(onStop) { Text(stringResource(R.string.tour_stop)) }
        }
    }
}
