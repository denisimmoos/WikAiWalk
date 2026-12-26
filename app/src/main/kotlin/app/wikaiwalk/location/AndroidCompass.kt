package app.wikaiwalk.location

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import app.wikaiwalk.core.location.CompassSource
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.location.lookingDirection
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

class AndroidCompass(private val context: Context) : CompassSource {
    override fun directions(position: () -> Position?): Flow<Double> = callbackFlow {
        val sensors = context.getSystemService(SensorManager::class.java)
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        // The first one also uses the gyroscope, so it is calmer. Not every phone has it.
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: sensors.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
        val matrix = FloatArray(9)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(matrix, event.values)
                val magnetic = lookingDirection(matrix, display?.rotation ?: 0) ?: return
                trySend((magnetic + difference(position())).mod(360.0))
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        if (sensor != null) sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        awaitClose { sensors.unregisterListener(listener) }
    }.conflate()

    private var known: Pair<Position, Float>? = null

    /** From the magnetic to the true north. It hardly changes during a walk. */
    private fun difference(position: Position?): Float {
        val here = position ?: return known?.second ?: 0f
        known?.let { (there, value) -> if (here.timeMillis - there.timeMillis in 0..DIFFERENCE_MILLIS) return value }
        val value = GeomagneticField(here.latitude.toFloat(), here.longitude.toFloat(), 0f, System.currentTimeMillis()).declination
        known = here to value
        return value
    }

    private companion object {
        const val DIFFERENCE_MILLIS = 600_000L
    }
}
