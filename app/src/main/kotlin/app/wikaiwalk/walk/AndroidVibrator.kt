package app.wikaiwalk.walk

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import app.wikaiwalk.core.walk.Vibration
import app.wikaiwalk.core.walk.Vibrator

class AndroidVibrator(context: Context) : Vibrator {
    private val motor = context.getSystemService(VibratorManager::class.java).defaultVibrator

    override val isThere: Boolean get() = motor.hasVibrator()

    /** As a notification, because Android ignores all others while the app isn't on the screen. */
    override fun vibrate(vibration: Vibration) {
        val effect = when (vibration) {
            Vibration.Off -> return
            Vibration.Short -> VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE)
            Vibration.Twice -> VibrationEffect.createWaveform(longArrayOf(0, 250, 200, 250), -1)
            Vibration.Long -> VibrationEffect.createOneShot(1000, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION))
        } else {
            @Suppress("DEPRECATION")
            motor.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
        }
    }
}
