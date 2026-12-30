package app.wikaiwalk.walk

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import app.wikaiwalk.core.walk.StepSource
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

/** The step counter that many phones have. It counts in the sensor itself, so it hardly needs any battery. */
class AndroidStepSource(context: Context) : StepSource {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val sensor get() = sensors.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)

    override val isThere: Boolean get() = sensor != null

    override fun counts(): Flow<Long> = callbackFlow {
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                event.values.firstOrNull()?.let { trySend(it.toLong()) }
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        // Without the permission, Android only says no. Some seconds late is early enough, and the phone wakes up less.
        sensor?.let { sensors.registerListener(listener, it, SensorManager.SENSOR_DELAY_NORMAL, LATE_MICROS) }
        awaitClose { sensors.unregisterListener(listener) }
    }.conflate()

    private companion object {
        const val LATE_MICROS = 5_000_000
    }
}
