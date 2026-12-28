package app.wikaiwalk.storage

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.wikaiwalk.R
import app.wikaiwalk.core.storage.StoreProblem
import app.wikaiwalk.ui.Message

/** One for the whole app, on the start screen. */
@Composable
fun StoreMessage(problem: StoreProblem) = when (problem) {
    StoreProblem.Full -> Message(stringResource(R.string.store_full_title), stringResource(R.string.store_full))
    StoreProblem.Unreadable -> Message(stringResource(R.string.store_unreadable_title), stringResource(R.string.store_unreadable))
    StoreProblem.BegunAnew -> Message(stringResource(R.string.store_anew_title), stringResource(R.string.store_anew))
}
