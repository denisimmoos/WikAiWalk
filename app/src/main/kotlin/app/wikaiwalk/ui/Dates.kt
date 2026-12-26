package app.wikaiwalk.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** For example "26 Dec 2026", as people write it in the language of the phone. */
@Composable
fun dateText(date: LocalDate): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(LocalConfiguration.current.locales[0]))

@Composable
fun dateText(millis: Long): String = dateText(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate())
