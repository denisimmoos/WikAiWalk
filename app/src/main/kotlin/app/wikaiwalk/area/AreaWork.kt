package app.wikaiwalk.area

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.ai.NetworkSource
import app.wikaiwalk.core.area.AreaSaver
import app.wikaiwalk.core.area.AreaState
import app.wikaiwalk.core.area.SavedArea
import app.wikaiwalk.core.area.SavedAreas
import app.wikaiwalk.core.settings.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Loads areas while the user goes on with the app. One after the other, and what is left goes on later. */
class AreaWork(
    private val context: Context,
    private val areas: SavedAreas,
    private val saver: () -> AreaSaver,
    private val network: NetworkSource,
    private val scope: CoroutineScope,
    private val onOld: (SavedArea) -> Unit,
    private val settings: () -> Settings,
) {
    private val mutableRunning = MutableStateFlow<String?>(null)

    /** The id of the area that is being loaded right now. The others wait. */
    val running: StateFlow<String?> = mutableRunning
    private val one = Mutex()
    private var languageChange: Job? = null
    private var another: Job? = null

    private fun waiting(): List<SavedArea> = areas.all.value.filter { it.state == AreaState.Loading }.sortedBy { it.startedAtMillis }

    private fun foreign(): List<SavedArea> = areas.foreign(settings())

    private fun due() = (areas.due + foreign()).distinctBy { it.id }

    private val hasWork get() = waiting().isNotEmpty() || due().isNotEmpty()

    fun mayLoad(area: SavedArea): Boolean = network.isConnected() && (!area.needsWifi || !network.isMobileData())

    /** A story is only a few lines. When the AI may be asked is a setting of its own. */
    private val SavedArea.needsWifi get() = !wishes.mobileData && !storiesOnly

    /** At once, and with a job, so that Android lets it go on when the user leaves the app. */
    fun start(): Job = scope.launch {
        schedule()
        another?.cancel()
        if (!run()) another = scope.launch { tryAgain() }
    }

    /** A busy server is soon there again, and Android's job can wait for a long time. */
    private suspend fun tryAgain() {
        for (wait in WAITS_MILLIS) {
            delay(wait)
            if (waiting().none(::mayLoad) || run()) return
        }
    }

    /** At the start of the app: deletes what is too old, and goes on with what the end of the app has interrupted. */
    fun startIfLeft() {
        scope.launch {
            cleanUp()
            if (hasWork) start() else schedule()
        }
    }

    /** The user is in one of them now. */
    fun onVisit(latitude: Double, longitude: Double) {
        if (areas.onVisit(latitude, longitude) && areas.due.isNotEmpty()) start()
    }

    /** Nobody chooses a language for a few seconds only. */
    fun onLanguage() {
        languageChange?.cancel()
        languageChange = scope.launch {
            delay(STILL_MILLIS)
            if (foreign().isNotEmpty()) start()
        }
    }

    /** True when nothing is left. */
    suspend fun run(): Boolean = one.withLock {
        withContext(Dispatchers.IO) {
            areas.due.filter(::mayLoad).forEach { areas.refresh(it.id) }
            foreign().filter(::mayLoad).forEach { areas.changeLanguage(it.id) }
            val tried = mutableSetOf<String>()
            try {
                while (true) {
                    val area = waiting().firstOrNull { it.id !in tried } ?: break
                    tried += area.id
                    if (!mayLoad(area)) continue
                    mutableRunning.value = area.id
                    try {
                        saver().load(area.id) { isActive && mayLoad(area) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: RuntimeException) {
                        // Otherwise the app would end, and again at every start. Its text could hold a key.
                        Log.w("AreaWork", "An area can't be loaded now: ${e.javaClass.name}")
                    }
                }
            } finally {
                mutableRunning.value = null
            }
            !hasWork
        }
    }

    fun schedule() {
        val waiting = waiting() + due()
        AreaJob.schedule(context, needsWifi = waiting.all { it.needsWifi }.takeIf { waiting.isNotEmpty() }, hasAreas = areas.all.value.isNotEmpty())
    }

    suspend fun clean() {
        cleanUp()
        schedule()
    }

    private suspend fun cleanUp() = withContext(Dispatchers.IO) {
        areas.warn().forEach(onOld)
        areas.clean(network.isConnected())
    }

    private companion object {
        const val STILL_MILLIS = 10_000L
        val WAITS_MILLIS = listOf(10_000L, 20_000L, 40_000L, 60_000L, 120_000L, 300_000L)
    }
}

/** As long as it runs, Android doesn't stop the app. The work itself belongs to [AreaWork]. */
class AreaJob : JobService() {
    /** Android uses one service for both jobs, also at the same time. */
    private val works = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as WikAiWalkApplication
        works[params.jobId] = app.scope.launch {
            if (params.jobId == CLEANING_ID) {
                app.areaWork.clean()
                jobFinished(params, false)
            } else {
                // What is left waits for the next Wi-Fi.
                jobFinished(params, !app.areaWork.run())
            }
        }
        return true
    }

    /** After some minutes, or without Wi-Fi. Android goes on with it later. */
    override fun onStopJob(params: JobParameters): Boolean {
        works.remove(params.jobId)?.cancel()
        return true
    }

    companion object {
        const val ID = 3

        /** Once a day, as long as there are areas that can become too old. */
        const val CLEANING_ID = 4
        private const val DAY_MILLIS = 24 * 3_600_000L

        /** [needsWifi] is null when nothing has to be loaded. */
        fun schedule(context: Context, needsWifi: Boolean?, hasAreas: Boolean) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            fun job(id: Int) = JobInfo.Builder(id, ComponentName(context, AreaJob::class.java)).setPersisted(true)
            try {
                val network = if (needsWifi == true) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
                val pending = scheduler.getPendingJob(ID)
                @Suppress("DEPRECATION") // Only compared with what was set below.
                if (needsWifi != null && (pending == null || pending.networkType != network)) {
                    scheduler.schedule(job(ID).setRequiredNetworkType(network).build())
                }
                when {
                    !hasAreas -> scheduler.cancel(CLEANING_ID)
                    scheduler.getPendingJob(CLEANING_ID) == null -> scheduler.schedule(job(CLEANING_ID).setPeriodic(DAY_MILLIS).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setRequiresBatteryNotLow(true).build())
                }
            } catch (e: RuntimeException) {
                // Then it goes on only as long as the app is open, and again at the next start.
                Log.w("AreaJob", "Android doesn't take the job", e)
            }
        }
    }
}
