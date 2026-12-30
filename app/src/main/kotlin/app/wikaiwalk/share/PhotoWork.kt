package app.wikaiwalk.share

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.ai.NetworkSource
import app.wikaiwalk.core.share.BackupFolder
import app.wikaiwalk.core.share.Backups
import app.wikaiwalk.core.share.PhotoReturn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Whether the photos of the user are on their way, into the backup or back from it. */
data class PhotoWorkState(val isBringingBack: Boolean = false, val waitsForWifi: Boolean = false)

/** Moves photos while the user goes on with the app. One thing at a time, and what is left goes on later. */
class PhotoWork(
    private val context: Context,
    private val backups: Backups,
    private val coming: PhotoReturn,
    private val network: NetworkSource,
    private val scope: CoroutineScope,
    private val folderOf: (String) -> BackupFolder,
) {
    private val mutableState = MutableStateFlow(PhotoWorkState())
    val state: StateFlow<PhotoWorkState> = mutableState
    private val one = Mutex()

    /** At once, and with a job, so that Android lets it go on when the user leaves the app. */
    fun start(): Job = scope.launch {
        val isInCloud = withContext(Dispatchers.IO) { folder()?.isInCloud }
        if (isInCloud != null) PhotoJob.schedule(context, isInCloud)
        run()
    }

    /** After the app was ended in the middle of it. */
    fun startIfLeft() {
        scope.launch { if (withContext(Dispatchers.IO) { folder() } != null) start() }
    }

    /** The one that something is still to be done in. */
    private fun folder(): BackupFolder? = when {
        hasSomeToBring -> coming.state.value.folder
        backups.hasPhotosToSave -> backups.plan.value.folder
        else -> null
    }?.let(folderOf)

    private val hasSomeToBring get() = coming.state.value.run { photos.isNotEmpty() && folder != null && problem == null }

    /** Ends when nothing is left, or when it can't go on now. */
    suspend fun run() = one.withLock {
        withContext(Dispatchers.IO) {
            var isWaiting = false
            fun mayUse(folder: BackupFolder): () -> Boolean = {
                val isAllowed = !folder.isInCloud || network.isConnected() && !network.isMobileData()
                if (!isAllowed) isWaiting = true
                // Android can also stop the job, which says nothing about the Wi-Fi.
                isAllowed && isActive
            }
            if (hasSomeToBring) {
                mutableState.value = PhotoWorkState(isBringingBack = true)
                val folder = folderOf(coming.state.value.folder!!)
                if (mayUse(folder)()) coming.bring(folder, mayUse(folder))
            }
            mutableState.value = PhotoWorkState(waitsForWifi = isWaiting)
            // Also without new photos, to tidy up after an old backup.
            backups.plan.value.folder?.let(folderOf)?.let { folder ->
                if (!backups.hasPhotosToSave || mayUse(folder)()) backups.savePhotos(mayUse(folder))
            }
            mutableState.value = PhotoWorkState(waitsForWifi = isWaiting)
        }
    }
}

/** As long as it runs, Android doesn't stop the app. The work itself belongs to [PhotoWork]. */
class PhotoJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as WikAiWalkApplication
        work = app.scope.launch {
            app.photoWork.run()
            // Then it waits for the next Wi-Fi.
            jobFinished(params, app.photoWork.state.value.waitsForWifi)
        }
        return true
    }

    /** After some minutes, or without Wi-Fi. Android goes on with it later. */
    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }

    companion object {
        const val ID = 2

        fun schedule(context: Context, needsWifi: Boolean) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (scheduler.getPendingJob(ID) != null) return
            val job = JobInfo.Builder(ID, ComponentName(context, PhotoJob::class.java)).setPersisted(true).setMinimumLatency(0)
            if (needsWifi) job.setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
            try {
                scheduler.schedule(job.build())
            } catch (e: RuntimeException) {
                // Then it goes on only as long as the app is open, and again at the next start.
                Log.w("PhotoJob", "Android doesn't take the job", e)
            }
        }
    }
}
