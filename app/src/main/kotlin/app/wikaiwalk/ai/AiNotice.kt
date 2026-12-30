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
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.area.SavedArea
import app.wikaiwalk.core.share.BackupProblem
import app.wikaiwalk.core.usage.AlertKind
import app.wikaiwalk.core.usage.UsageAlert
import app.wikaiwalk.core.voice.AiState
import app.wikaiwalk.core.voice.StoryProblem
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.share.textOf
import app.wikaiwalk.usage.AlertText
import app.wikaiwalk.ui.dateText
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Tells the user about a problem with the AI, about costs or about a backup, while the app isn't on the screen. Without the permission, Android drops it. */
class AiNotice(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    private val mutableVisible = MutableStateFlow(false)

    /** The app is on the screen. */
    val visible: StateFlow<Boolean> = mutableVisible

    /** While the app is on the screen, it shows the message itself. */
    var isAppVisible: Boolean
        get() = visible.value
        set(value) {
            mutableVisible.value = value
            if (!value) return
            manager.cancel(NOTIFICATION)
            manager.cancel(BACKUP_NOTIFICATION)
            manager.cancel(STORY_NOTIFICATION)
            manager.cancel(AREA_NOTIFICATION)
            for (service in AiService.entries) for (kind in AlertKind.entries) manager.cancel(idOf(service, kind))
        }

    fun onProblem(problem: AiProblem, ai: AiState, readsPlainArticle: Boolean) {
        if (isAppVisible) return
        val service = ai.service
        val detail = ai.detail?.let { " " + context.getString(R.string.ai_detail, service.title, it) }.orEmpty()
        val texts = aiMessage(ai.isRetold, readsPlainArticle, ai.isGuide)
        val text = context.getString(reason(problem), service.title, service.site) + detail + " " + context.getString(texts.text)
        show(NOTIFICATION, context.getString(texts.title), text)
    }

    /** A story that ends early while nobody looks. The AI has its own message. */
    fun onStoryFailed(state: StoryState.Failed) {
        if (isAppVisible) return
        val (title, text) = when (state.problem) {
            StoryProblem.NoAi -> return
            StoryProblem.NoText -> context.getString(R.string.story_no_text_title, state.article.title) to context.getString(R.string.story_no_text)
            StoryProblem.NoVoice ->
                context.getString(R.string.story_no_voice_title) to context.getString(R.string.story_no_voice, Locale.forLanguageTag(state.language).displayLanguage)
            StoryProblem.VoiceFailed -> context.getString(R.string.story_voice_failed_title) to context.getString(R.string.story_voice_failed)
        }
        show(STORY_NOTIFICATION, title, text)
    }

    /** About costs and budgets. */
    fun onUsage(alert: UsageAlert, text: AlertText) {
        if (!isAppVisible) show(idOf(alert.service, alert.kind), text.title, text.text)
    }

    fun onBackupFailed(problem: BackupProblem) {
        if (!isAppVisible) show(BACKUP_NOTIFICATION, context.getString(R.string.backup_failed_title), context.getString(textOf(problem)))
    }

    /** A saved area will be deleted by itself soon. */
    fun onAreaOld(area: SavedArea) {
        if (isAppVisible) return
        val day = dateText(Instant.ofEpochMilli(area.deletedAtMillis).atZone(ZoneId.systemDefault()).toLocalDate(), context.resources.configuration.locales[0])
        show(AREA_NOTIFICATION, context.getString(R.string.area_old_title, area.name.ifEmpty { context.getString(R.string.area_unnamed) }, day), context.getString(R.string.area_old_text))
    }

    private fun show(id: Int, title: String, text: String) {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.ai_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        manager.notify(
            id,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(openApp())
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun idOf(service: AiService, kind: AlertKind) = FIRST_USAGE_NOTIFICATION + service.ordinal * AlertKind.entries.size + kind.ordinal

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val CHANNEL = "warnings"
        const val NOTIFICATION = 2
        const val BACKUP_NOTIFICATION = 4
        const val STORY_NOTIFICATION = 5
        const val AREA_NOTIFICATION = 6
        const val FIRST_USAGE_NOTIFICATION = 100
    }
}
