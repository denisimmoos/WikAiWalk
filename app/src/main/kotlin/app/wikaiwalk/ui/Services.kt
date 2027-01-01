package app.wikaiwalk.ui

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.util.Log
import app.wikaiwalk.MainActivity

/** For a tap on a notification. */
internal fun Context.openApp(): PendingIntent = PendingIntent.getActivity(
    this,
    0,
    Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

/** Call it only while the app is visible. Later, Android gives a new service no position. */
internal inline fun <reified T : Service> Context.startWhileVisible() {
    try {
        startService(Intent(this, T::class.java))
    } catch (e: IllegalStateException) {
        Log.w(T::class.java.simpleName, "The app is no longer visible", e)
    }
}

/** Keeps the position with the screen off. False when Android doesn't allow it, for example because the permission is gone. Then the service ends. */
internal fun Service.showWithPosition(id: Int, notification: Notification): Boolean {
    val why = try {
        startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        return true
    } catch (e: SecurityException) {
        e
    } catch (e: IllegalStateException) {
        e
    }
    Log.w(javaClass.simpleName, "Android doesn't allow the service now", why)
    stopSelf()
    return false
}
