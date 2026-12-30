package app.wikaiwalk.ui

import android.content.res.Resources
import android.icu.util.LocaleData
import android.icu.util.LocaleData.MeasurementSystem
import android.icu.util.ULocale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalResources
import app.wikaiwalk.R
import app.wikaiwalk.core.location.Distances
import app.wikaiwalk.core.location.Length
import app.wikaiwalk.core.location.LengthUnit
import app.wikaiwalk.core.location.lengthOf
import app.wikaiwalk.core.location.walkedLength
import java.util.Locale

/** Kilometres or miles, for every distance in the app. */
val LocalDistances = staticCompositionLocalOf { Distances.Kilometres }

/** What people use where the phone is from. Great Britain has miles on its road signs. */
fun phoneDistances(): Distances = when (LocaleData.getMeasurementSystem(ULocale.getDefault())) {
    MeasurementSystem.US, MeasurementSystem.UK -> Distances.Miles
    else -> Distances.Kilometres
}

/** For example "230 m", "1.2 km", "750 ft" or "0.7 mi". */
fun Resources.lengthText(meters: Double, distances: Distances): String = text(lengthOf(meters, distances))

/** What somebody has walked, always in kilometres or miles. */
fun Resources.walkedText(meters: Double, distances: Distances): String = text(walkedLength(meters, distances))

/** Only the number, for where the unit stands below it. */
fun Length.number(): String = String.format(Locale.ROOT, if (hasDecimal) "%.1f" else "%.0f", amount)

private fun Resources.text(length: Length) = getString(
    when (length.unit) {
        LengthUnit.Metres -> R.string.length_m
        LengthUnit.Kilometres -> R.string.length_km
        LengthUnit.Feet -> R.string.length_ft
        LengthUnit.Miles -> R.string.length_mi
    },
    length.number(),
)

@Composable
fun lengthText(meters: Double): String = LocalResources.current.lengthText(meters, LocalDistances.current)

@Composable
fun walkedText(meters: Double): String = LocalResources.current.walkedText(meters, LocalDistances.current)

/** TalkBack would spell the short words. */
internal fun String.readAloud(): String = replace(FEET, "$1 feet").replace(MILES, "$1 miles")

private val FEET = Regex("(\\d) ft\\b")
private val MILES = Regex("(\\d) mi\\b")
