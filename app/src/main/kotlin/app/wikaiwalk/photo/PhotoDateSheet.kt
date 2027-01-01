package app.wikaiwalk.photo

import android.text.format.DateFormat
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.wikaiwalk.R
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.PhotoDate
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.SheetAction
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.TitledSheet
import app.wikaiwalk.ui.dateText
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

private enum class Choosing { Nothing, Day, Time }

/** The day and the time of a photo, each behind a tap. */
@Composable
internal fun PhotoDateSheet(photo: Photo, onSave: (Long) -> Unit, onClose: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val before = remember(photo) { Instant.ofEpochMilli(photo.takenAtMillis).atZone(zone).toLocalDateTime() }
    var day by rememberSaveable(photo.id) { mutableStateOf(before.toLocalDate()) }
    var time by rememberSaveable(photo.id) { mutableStateOf(before.toLocalTime()) }
    var choosing by rememberSaveable { mutableStateOf(Choosing.Nothing) }
    val chosen = PhotoDate.chosen(day, time, zone, System.currentTimeMillis())
    TitledSheet(stringResource(R.string.photo_date_title), onClose) {
        SheetAction(R.drawable.ic_calendar, dateText(day), stringResource(R.string.photo_date_day)) { choosing = Choosing.Day }
        SheetAction(R.drawable.ic_clock, timeText(day, time), stringResource(R.string.photo_date_time)) { choosing = Choosing.Time }
        SmallText(stringResource(if (chosen == null) R.string.photo_date_later else R.string.photo_date_text))
        BigButton(stringResource(R.string.name_save), { chosen?.let(onSave) }, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy, enabled = chosen != null)
    }
    fun done() {
        choosing = Choosing.Nothing
    }
    when (choosing) {
        Choosing.Nothing -> Unit
        Choosing.Day -> DayDialog(day, { day = it }, ::done)
        Choosing.Time -> TimeDialog(time, { time = it }, ::done)
    }
}

@Composable
private fun timeText(day: LocalDate, time: LocalTime): String =
    DateFormat.getTimeFormat(LocalContext.current).format(day.atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayDialog(day: LocalDate, onChosen: (LocalDate) -> Unit, onClose: () -> Unit) {
    val today = LocalDate.now()
    val state = rememberDatePickerState(
        // The calendar counts its days in UTC.
        initialSelectedDateMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        yearRange = minOf(FIRST_YEAR, day.year)..maxOf(today.year, day.year),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = !dayOf(utcTimeMillis).isAfter(today)
            override fun isSelectableYear(year: Int) = year <= today.year
        },
    )
    DatePickerDialog(
        onClose,
        confirmButton = {
            TextButton({
                state.selectedDateMillis?.let { onChosen(dayOf(it)) }
                onClose()
            }) { Text(stringResource(R.string.understood)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    ) { DatePicker(state, Modifier.verticalScroll(rememberScrollState())) }
}

private fun dayOf(utcMillis: Long): LocalDate = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(time: LocalTime, onChosen: (LocalTime) -> Unit, onClose: () -> Unit) {
    val state = rememberTimePickerState(time.hour, time.minute, DateFormat.is24HourFormat(LocalContext.current))
    TimePickerDialog(
        onClose,
        confirmButton = {
            TextButton({
                // The seconds stay as long as the minute does.
                if (time.truncatedTo(ChronoUnit.MINUTES) != LocalTime.of(state.hour, state.minute)) onChosen(LocalTime.of(state.hour, state.minute))
                onClose()
            }) { Text(stringResource(R.string.understood)) }
        },
        title = { Text(stringResource(R.string.photo_date_time)) },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    ) { TimePicker(state) }
}

/** The first photo of all is from 1826, but nobody has that one. */
private const val FIRST_YEAR = 1900
