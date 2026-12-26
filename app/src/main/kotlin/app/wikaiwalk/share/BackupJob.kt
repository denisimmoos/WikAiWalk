package app.wikaiwalk.share

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import app.wikaiwalk.WikAiWalkApplication
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Makes the daily backup. Android chooses the moment, usually when the phone is awake anyway. */
class BackupJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as WikAiWalkApplication
        work = app.scope.launch {
            app.dailyBackup()
            jobFinished(params, false)
        }
        return true
    }

    /** Android needs the phone for something else. It tries again later. */
    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }

    companion object {
        const val ID = 1
        private const val DAY_MILLIS = 24 * 3_600_000L

        /** Asking twice for the same doesn't start the day anew. */
        fun schedule(context: Context, isDaily: Boolean) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            when {
                !isDaily -> scheduler.cancel(ID)
                scheduler.getPendingJob(ID) == null -> scheduler.schedule(
                    JobInfo.Builder(ID, ComponentName(context, BackupJob::class.java))
                        .setPeriodic(DAY_MILLIS)
                        .setPersisted(true)
                        .setRequiresBatteryNotLow(true)
                        .build(),
                )
            }
        }
    }
}
