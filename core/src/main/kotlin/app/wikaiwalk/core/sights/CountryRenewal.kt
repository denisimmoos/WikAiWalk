package app.wikaiwalk.core.sights

import kotlinx.serialization.Serializable

/** How long a text about a country is good, as the user has set it. An old one is written anew when it is opened, never in the background (Denis). */
@Serializable
data class CountryRenewal(
    /** One of [DAYS]. */
    val days: Int = USUAL_DAYS,
    /** Everything from before is old. Set by "Write everything again". */
    val sinceMillis: Long = 0,
) {
    fun isOld(writtenAtMillis: Long, nowMillis: Long): Boolean = writtenAtMillis < sinceMillis || nowMillis - writtenAtMillis >= days * DAY_MILLIS

    companion object {
        val DAYS = 7..30
        const val USUAL_DAYS = 14
        private const val DAY_MILLIS = 24 * 3_600_000L
    }
}
