package app.esc.hell.core.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.esc.hell.core.notify.ReminderScheduler
import app.esc.hell.core.platform.escRepository
import app.esc.hell.core.watchdog.EscBackground
import app.esc.hell.core.watchdog.GuardCheck
import app.esc.hell.core.watchdog.GuardWatchdogJob
import java.util.concurrent.Executors

/**
 * Direct-Boot aware receiver for the system events that reset esc's background state.
 *
 * - LOCKED_BOOT_COMPLETED (before the first unlock), BOOT_COMPLETED, USER_UNLOCKED and
 *   MY_PACKAGE_REPLACED: re-apply the device-owner lockdown, re-arm the watchdog and the reminder
 *   alarms (alarms don't survive a reboot or an update), and run one health pass. If the guard is
 *   still starting, that pass re-checks it a few minutes later instead of raising a false alarm.
 * - TIME_SET and TIMEZONE_CHANGED: re-arm the daily reminders for the new local time.
 *
 * Android rebinds an enabled directBootAware accessibility service on boot by itself. Everything
 * here uses device-protected storage, so it works before the first unlock. The work runs off the
 * main thread under goAsync.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val app = context.applicationContext
        val pending = goAsync()
        worker.execute {
            try {
                handle(app, action)
                Log.d(TAG, "Background state restored on $action")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to restore esc state on $action", e)
            } finally {
                pending.finish()
            }
        }
    }

    private fun handle(context: Context, action: String) {
        EscBackground.start(context)
        val repo = context.escRepository()
        when (action) {
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED ->
                ReminderScheduler.sync(context, repo.state.value.reminders)
            else -> {
                runCatching { repo.syncLockdown() }.onFailure { Log.e(TAG, "Lockdown sync failed", it) }
                ReminderScheduler.sync(context, repo.state.value.reminders)
                if (repo.isProtectionActive()) GuardWatchdogJob.schedule(context)
                GuardCheck.run(context)
            }
        }
    }

    companion object {
        private const val TAG = "EscBootReceiver"
        private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "esc-boot").apply { isDaemon = true } }
    }
}
