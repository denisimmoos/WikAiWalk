package app.wikaiwalk.core.location

import kotlinx.serialization.Serializable

/** How the app writes distances. It always calculates in metres. */
@Serializable
enum class Distances { Kilometres, Miles }

enum class LengthUnit { Metres, Kilometres, Feet, Miles }

/** A distance as people say it. [amount] has one decimal place at most, and [hasDecimal] says whether to show it. */
data class Length(val amount: Double, val unit: LengthUnit, val hasDecimal: Boolean = false)

/** The way to something: "230 m", "1.2 km", "750 ft" or "0.7 mi". */
fun lengthOf(meters: Double, distances: Distances): Length = when (distances) {
    Distances.Kilometres -> {
        // What would be rounded up to 1,000 m is 1.0 km.
        if (Math.round(meters) < 1_000) Length(Math.round(meters).toDouble(), LengthUnit.Metres) else long(meters / 1_000, LengthUnit.Kilometres)
    }
    Distances.Miles -> {
        val feet = Math.round(meters / METERS_PER_FOOT / 10) * 10
        if (feet < 1_000) Length(feet.toDouble(), LengthUnit.Feet) else long(meters / METERS_PER_MILE, LengthUnit.Miles)
    }
}

/** What somebody has walked, also when it is short: "0.2 km" or "0.1 mi". */
fun walkedLength(meters: Double, distances: Distances): Length =
    if (distances == Distances.Kilometres) long(meters / 1_000, LengthUnit.Kilometres) else long(meters / METERS_PER_MILE, LengthUnit.Miles)

private fun long(amount: Double, unit: LengthUnit): Length {
    val exact = Math.round(amount * 10) / 10.0
    return if (exact < 10) Length(exact, unit, hasDecimal = true) else Length(Math.round(amount).toDouble(), unit)
}

private const val METERS_PER_FOOT = 0.3048
private const val METERS_PER_MILE = 1_609.344
