package app.wikaiwalk

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.core.AppVersion

/**
 * The [map] always fills the upper half, or the left one when the phone is turned. The rest scrolls in the other half,
 * below a button that never scrolls away.
 */
@Composable
fun StartScreen(
    version: AppVersion,
    map: @Composable (Modifier) -> Unit,
    onSettings: () -> Unit,
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold { innerPadding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding).imePadding()) {
            val rest: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier) {
                    OutlinedButton(onSettings, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Text(stringResource(R.string.settings_title))
                    }
                    Column(Modifier.weight(1f).verticalScroll(scroll).padding(16.dp), Arrangement.spacedBy(16.dp)) {
                        content()
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.version, version.label), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (maxWidth > maxHeight) {
                Row {
                    map(Modifier.weight(1f).fillMaxHeight())
                    rest(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column {
                    map(Modifier.weight(1f).fillMaxWidth())
                    rest(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}
