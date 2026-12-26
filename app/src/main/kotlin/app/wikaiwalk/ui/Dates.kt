package app.wikaiwalk.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.wikaiwalk.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

/** For example "26 Dec 2026", as people write it in the language of the phone. */
@Composable
fun dateText(date: LocalDate): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(LocalConfiguration.current.locales[0]))

@Composable
fun dateText(millis: Long): String = dateText(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate())

/** For example "Today, 10:12". */
@Composable
fun momentText(millis: Long): String {
    val time = DateFormat.getTimeFormat(LocalContext.current).format(millis)
    val day = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    return when (ChronoUnit.DAYS.between(day, LocalDate.now())) {
        0L -> stringResource(R.string.today_at, time)
        1L -> stringResource(R.string.yesterday_at, time)
        else -> stringResource(R.string.date_at, dateText(day), time)
    }
}
