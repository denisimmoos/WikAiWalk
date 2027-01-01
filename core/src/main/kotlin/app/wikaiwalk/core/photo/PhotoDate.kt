package app.wikaiwalk.core.photo

import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** What a phone knows about when a photo was taken. All of it can be missing or wrong. */
data class PhotoDate(
    /** As the camera has written it into the photo. */
    val written: Long? = null,
    /** From the gallery of the phone, which may have asked the file itself. */
    val gallery: Long? = null,
    /** When the file was last changed. */
    val file: Long? = null,
) {
    /** The best one that can be right. Null when there is none. */
    fun best(now: Long): Long? {
        // A camera in another time zone can be some hours ahead.
        val latest = now + DAY_MILLIS
        return listOfNotNull(written, gallery?.takeIf { it > 0 }, file?.takeIf { it > 0 }).firstOrNull { it <= latest }
    }

    companion object {
        private const val DAY_MILLIS = 24 * 60 * 60_000L

        /** As cameras write it. */
        val WRITTEN: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

        /** From the [text] of a camera, and how far it was from UTC, for example "+02:00". Most cameras leave that out, and then [zone] counts. */
        fun written(text: String?, offset: String?, zone: ZoneId): Long? {
            val local = attempt { LocalDateTime.parse(text.orEmpty().trim(), WRITTEN) } ?: return null
            return local.atZone(offset?.let { attempt { ZoneOffset.of(it.trim()) } } ?: zone).toInstant().toEpochMilli()
        }

        /** Null when it is later than [now]. */
        fun chosen(day: LocalDate, time: LocalTime, zone: ZoneId, now: Long): Long? = day.atTime(time).atZone(zone).toInstant().toEpochMilli().takeIf { it <= now }

        /** A camera without a set clock writes zeros. */
        private fun <T> attempt(how: () -> T): T? = try {
            how()
        } catch (_: DateTimeException) {
            null
        }
    }
}
