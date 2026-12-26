package app.wikaiwalk.walk

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import app.wikaiwalk.core.walk.Vibration
import app.wikaiwalk.core.walk.Vibrator

class AndroidVibrator(context: Context) : Vibrator {
    private val motor = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val resolver = context.contentResolver

    override val isThere: Boolean get() = motor.hasVibrator()

    /** Android has no official way to ask, so this can be missing on some phones. */
    override val isSwitchedOff: Boolean
        get() = try {
            Settings.System.getInt(resolver, "vibrate_on", 1) == 0
        } catch (_: SecurityException) {
            false
        }

    /**
     * As an alarm. As a notification, Do Not Disturb holds it back, and so does a phone whose
     * notifications don't vibrate. All others are ignored while the app isn't on the screen.
     */
    override fun vibrate(vibration: Vibration) {
        val effect = when (vibration) {
            Vibration.Off -> return
            Vibration.Short -> VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE)
            Vibration.Twice -> VibrationEffect.createWaveform(longArrayOf(0, 250, 200, 250), -1)
            Vibration.Long -> VibrationEffect.createOneShot(1000, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            motor.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }
}
