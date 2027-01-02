package app.wikaiwalk.usage

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import app.wikaiwalk.R
import app.wikaiwalk.core.usage.Budget
import app.wikaiwalk.ui.dateText
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** [read] gives null for a text that is no budget. */
@Composable
fun BudgetDialog(
    title: String,
    label: String,
    help: String?,
    start: String,
    read: (String) -> Budget?,
    mayBeEndless: Boolean,
    onChoose: (Budget) -> Unit,
    onCancel: () -> Unit,
) {
    var typed by rememberSaveable { mutableStateOf(start) }
    val budget = read(typed)
    AlertDialog(
        onDismissRequest = onCancel,
        confirmButton = { TextButton({ budget?.let(onChoose) }, enabled = budget != null) { Text(stringResource(R.string.budget_save)) } },
        dismissButton = { TextButton(onCancel) { Text(stringResource(R.string.cancel)) } },
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(label) },
                    supportingText = help?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                )
                if (mayBeEndless) OutlinedButton({ onChoose(Budget.NONE) }) { Text(stringResource(R.string.budget_endless)) }
            }
        },
    )
}

/** For a day such as `2026-12-24`. */
@Composable
fun dateText(date: String): String {
    val day = try {
        LocalDate.parse(date)
    } catch (_: DateTimeParseException) {
        return date
    }
    return dateText(day)
}
