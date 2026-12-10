package app.esc.hell.core.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.esc.hell.core.notify.EscNotifications.ReminderType
import app.esc.hell.core.platform.escRepository
import app.esc.hell.model.UrgeTool
import java.util.concurrent.Executors

/**
 * Handles esc's own broadcasts (not exported): reminder alarms from [ReminderScheduler] and the
 * notification buttons that act without opening the app ("Pledge today", "It passed").
 *
 * The work (repository writes, notification posting) runs off the main thread under goAsync.
 */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val app = context.applicationContext
        val pending = goAsync()
        worker.execute {
            try {
                handle(app, action, intent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to handle $action", e)
            } finally {
                pending.finish()
            }
        }
    }

    private fun handle(context: Context, action: String, intent: Intent) {
        when (action) {
            ACTION_REMINDER -> {
                val type = ReminderType.entries.getOrNull(intent.getIntExtra(EXTRA_TYPE, -1)) ?: return
                ReminderScheduler.onAlarm(context, type)
            }
            ACTION_PLEDGE -> {
                context.escRepository().pledgeToday()
                EscNotifications.cancelReminder(context, ReminderType.MORNING_PLEDGE)
            }
            ACTION_URGE_PASSED -> {
                context.escRepository().recordUrge(UrgeTool.RIDE_IT_OUT)
                EscNotifications.cancelReminder(context, ReminderType.RIDE_OUT)
            }
        }
    }

    companion object {
        private const val TAG = "EscNotifyReceiver"
        internal const val ACTION_REMINDER = "app.esc.hell.action.REMINDER"
        internal const val ACTION_PLEDGE = "app.esc.hell.action.PLEDGE"
        internal const val ACTION_URGE_PASSED = "app.esc.hell.action.URGE_PASSED"
        internal const val EXTRA_TYPE = "type"

        private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "esc-notify").apply { isDaemon = true } }

        /** A broadcast PendingIntent for a notification button ([ACTION_PLEDGE], [ACTION_URGE_PASSED]). */
        internal fun pending(context: Context, action: String): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                action.hashCode(),
                Intent(context, NotificationActionReceiver::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

        /** The alarm PendingIntent for [type]. With [create] false, null when none is scheduled. */
        internal fun reminderAlarm(context: Context, type: ReminderType, create: Boolean = true): PendingIntent? =
            PendingIntent.getBroadcast(
                context,
                600 + type.ordinal,
                Intent(context, NotificationActionReceiver::class.java)
                    .setAction(ACTION_REMINDER)
                    .putExtra(EXTRA_TYPE, type.ordinal),
                PendingIntent.FLAG_IMMUTABLE or if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
            )
    }
}
