package app.wikaiwalk.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import app.wikaiwalk.MainActivity
import app.wikaiwalk.R
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.voice.AiState

/** Tells the user about a problem with the AI while the app isn't on the screen. Without the permission, Android drops it. */
class AiNotice(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    /** While the app is on the screen, it shows the message itself. */
    var isAppVisible = false
        set(value) {
            field = value
            if (value) manager.cancel(NOTIFICATION)
        }

    fun onProblem(problem: AiProblem, ai: AiState, readsPlainArticle: Boolean) {
        if (isAppVisible) return
        val service = ai.service
        val detail = ai.detail?.let { " " + context.getString(R.string.ai_detail, service.title, it) }.orEmpty()
        val texts = aiMessage(ai.isRetold, readsPlainArticle)
        val text = context.getString(reason(problem), service.title, service.site) + detail + " " + context.getString(texts.text)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.ai_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        manager.notify(
            NOTIFICATION,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(context.getString(texts.title))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(openApp())
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val CHANNEL = "warnings"
        const val NOTIFICATION = 2
    }
}
