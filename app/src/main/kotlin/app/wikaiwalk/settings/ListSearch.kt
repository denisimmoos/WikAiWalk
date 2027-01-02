package app.wikaiwalk.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.settings.Searchable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A long list for a dialog, with a field that makes it shorter. [first] is only there while nothing is typed. [moreNamesOf] takes longer,
 * so it is done in the background while the list is there already.
 */
@Composable
fun SearchList(codes: List<String>, namesOf: (String) -> List<String>, first: (@Composable () -> Unit)? = null, moreNamesOf: ((String) -> List<String>)? = null, line: @Composable (String) -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    val few = remember(codes) { codes.associateWith { Searchable(it, namesOf(it)) } }
    val names by produceState(few, codes) {
        if (moreNamesOf != null) value = withContext(Dispatchers.Default) { codes.associateWith { Searchable(it, moreNamesOf(it)) } }
    }
    val found = codes.filter { names.getValue(it).isFound(typed) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.list_search)) },
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
            singleLine = true,
        )
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            if (typed.isBlank() && first != null) item { first() }
            items(found, key = { it }) { line(it) }
            if (found.isEmpty()) item { Text(stringResource(R.string.list_search_nothing)) }
        }
    }
}
