package app.wikaiwalk.core.location

enum class LocationPermission {
    NotAsked,
    Denied,

    /** Android no longer shows its question. Only the phone's settings can change the answer. */
    Blocked,
    ApproximateOnly,
    Precise,
}

/**
 * Android doesn't report "never ask again" directly. It has to be concluded from
 * [mayExplain] being false although the app [hasAsked].
 */
fun locationPermission(
    preciseGranted: Boolean,
    approximateGranted: Boolean,
    mayExplain: Boolean,
    hasAsked: Boolean,
): LocationPermission = when {
    preciseGranted -> LocationPermission.Precise
    approximateGranted -> LocationPermission.ApproximateOnly
    mayExplain -> LocationPermission.Denied
    hasAsked -> LocationPermission.Blocked
    else -> LocationPermission.NotAsked
}
