package app.wikaiwalk.location

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.util.Log
import app.wikaiwalk.core.location.Course
import app.wikaiwalk.core.location.LocationEvent
import app.wikaiwalk.core.location.LocationSource
import app.wikaiwalk.core.location.Position
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

/** Every two seconds while [isVisible]. In the pocket less often, so that the GPS can rest in between. */
class AndroidLocationSource(private val context: Context, private val isVisible: StateFlow<Boolean>) : LocationSource {
    private val manager = context.getSystemService(LocationManager::class.java)

    // The permission can disappear at any time, so it is caught instead of checked before.
    @SuppressLint("MissingPermission")
    override fun events(): Flow<LocationEvent> = callbackFlow {
        fun reportSwitch() {
            trySend(if (manager.isLocationEnabled) LocationEvent.SwitchedOn else LocationEvent.SwitchedOff)
        }

        val switchReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = reportSwitch()
        }
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                location.toPosition()?.let { trySend(LocationEvent.Fix(it)) }
            }

            override fun onProviderEnabled(provider: String) = reportSwitch()

            override fun onProviderDisabled(provider: String) = reportSwitch()
        }

        context.registerReceiver(switchReceiver, IntentFilter(LocationManager.MODE_CHANGED_ACTION))
        reportSwitch()

        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull(manager::hasProvider)
        if (provider == null) {
            Log.w(TAG, "This phone has no location provider")
        } else {
            launch {
                isVisible.collect {
                    try {
                        // The same listener again replaces its request.
                        manager.requestLocationUpdates(provider, if (it) ON_SCREEN else IN_POCKET, context.mainExecutor, listener)
                    } catch (e: SecurityException) {
                        // The status turns to "no position" by itself, and the screen checks the permission again.
                        Log.w(TAG, "No permission for the location", e)
                    }
                }
            }
        }

        awaitClose {
            manager.removeUpdates(listener)
            context.unregisterReceiver(switchReceiver)
        }
    }

    private fun Location.toPosition(): Position? =
        // Without an accuracy nobody can tell whether the position is good enough.
        if (!hasAccuracy()) {
            null
        } else {
            Position(latitude, longitude, accuracy.toDouble(), elapsedRealtimeNanos / 1_000_000, course())
        }

    private fun Location.course(): Course? = if (!hasSpeed()) null else {
        val isSure = hasBearing() && (!hasBearingAccuracy() || bearingAccuracyDegrees <= SURE_DEGREES)
        Course(if (isSure) bearing.toDouble() else null, speed.toDouble())
    }

    private companion object {
        const val TAG = "LocationSource"
        const val SURE_DEGREES = 45f
        val ON_SCREEN = every(2_000)

        /** Someone who walks does 15 m in this time, and a sight is near from 50 m. */
        val IN_POCKET = every(10_000)

        fun every(millis: Long): LocationRequest = LocationRequest.Builder(millis).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
    }
}
