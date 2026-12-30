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
import java.util.Locale

/** For example "26 Dec 2026", as people write it in the language of the phone. */
@Composable
fun dateText(date: LocalDate): String = dateText(date, LocalConfiguration.current.locales[0])

fun dateText(date: LocalDate, locale: Locale): String = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))

@Composable
fun dateText(millis: Long): String = dateText(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate())

/** For example "Today, 10:12". The word is small [inSentence], but the name of a month never is. */
@Composable
fun momentText(millis: Long, inSentence: Boolean = false): String {
    fun String.fitting() = if (inSentence) replaceFirstChar { it.lowercase() } else this
    val time = DateFormat.getTimeFormat(LocalContext.current).format(millis)
    val day = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    return when (ChronoUnit.DAYS.between(day, LocalDate.now())) {
        0L -> stringResource(R.string.today_at, time).fitting()
        1L -> stringResource(R.string.yesterday_at, time).fitting()
        else -> stringResource(R.string.date_at, dateText(day), time)
    }
}

/** With the day of the week, for example "Wednesday, 30 December 2026". */
fun longDateText(date: LocalDate, locale: Locale): String = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))
