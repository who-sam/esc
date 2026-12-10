package app.esc.hell.core.watchdog

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import java.util.concurrent.Executors

/**
 * The guard watchdog: a platform JobService (no WorkManager), so it needs no extra dependency or
 * permission. Persisted jobs survive reboots through the existing RECEIVE_BOOT_COMPLETED.
 *
 * - A periodic job (every 15 minutes, the platform minimum) runs while protection is on.
 *   EscBackground schedules it when protection starts and cancels it when protection ends.
 * - A one-off follow-up job re-checks a guard that is enabled but not yet running, after
 *   [GuardCheck.STALL_GRACE_MS].
 *
 * Each run is one [GuardCheck.run] on a background thread.
 */
class GuardWatchdogJob : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        worker.execute {
            try {
                GuardCheck.run(app)
            } catch (e: Exception) {
                Log.e(TAG, "Watchdog pass failed", e)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    /** The pass is short and idempotent; the next periodic run covers a stopped one. */
    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        private const val TAG = "EscWatchdog"
        private const val PERIODIC_ID = 4101
        private const val FOLLOW_UP_ID = 4102
        private const val PERIOD_MS = 15 * 60_000L
        private const val FLEX_MS = 5 * 60_000L

        private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "esc-watchdog").apply { isDaemon = true } }

        /** Schedules the periodic watchdog if it isn't already. Idempotent. */
        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (scheduler.getPendingJob(PERIODIC_ID) != null) return
            val job = JobInfo.Builder(PERIODIC_ID, ComponentName(context, GuardWatchdogJob::class.java))
                .setPeriodic(PERIOD_MS, FLEX_MS)
                .setPersisted(true)
                .build()
            runCatching { scheduler.schedule(job) }.onFailure { Log.w(TAG, "Couldn't schedule the watchdog", it) }
        }

        /** A single extra pass in about [delayMs], replacing any pending follow-up. */
        fun scheduleFollowUp(context: Context, delayMs: Long) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            val job = JobInfo.Builder(FOLLOW_UP_ID, ComponentName(context, GuardWatchdogJob::class.java))
                .setMinimumLatency(delayMs)
                .setOverrideDeadline(delayMs + FLEX_MS)
                .build()
            runCatching { scheduler.schedule(job) }.onFailure { Log.w(TAG, "Couldn't schedule a follow-up", it) }
        }

        /** Stops all watchdog jobs (protection is off). */
        fun cancel(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            scheduler.cancel(PERIODIC_ID)
            scheduler.cancel(FOLLOW_UP_ID)
        }
    }
}
