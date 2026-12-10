package app.esc.hell.core.notify

import android.app.AlarmManager
import android.content.Context
import android.os.SystemClock
import android.util.Log
import app.esc.hell.core.notify.EscNotifications.ReminderType
import app.esc.hell.core.platform.escRepository
import app.esc.hell.model.ReminderPrefs
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Schedules the opt-in reminders (D7) with inexact AlarmManager windows. It never needs
 * SCHEDULE_EXACT_ALARM.
 *
 * - The morning pledge and the evening check-in fire once a day at the chosen hour (within a
 *   15-minute window). Each alarm schedules the next day's alarm when it fires. Neither posts if
 *   today's pledge or check-in is already done.
 * - The ride-out follow-up fires once, about 15 minutes after the urge screen is left while its
 *   timer runs (see [scheduleRideOut]).
 * - Alarms are lost on reboot and on update: EscBackground re-syncs on start, and the boot receiver
 *   runs it after those, and after clock or time-zone changes.
 */
object ReminderScheduler {

    const val RIDE_OUT_DELAY_MS = 15 * 60_000L
    private const val DAILY_WINDOW_MS = 15 * 60_000L
    /** The shortest window Android 12+ allows without the exact-alarm permission. */
    private const val RIDE_OUT_WINDOW_MS = 10 * 60_000L
    private const val TAG = "EscReminders"

    /** Schedules or cancels the daily reminders to match [prefs]. Idempotent; cheap. */
    fun sync(context: Context, prefs: ReminderPrefs, now: Long = System.currentTimeMillis()) {
        scheduleDaily(context, ReminderType.MORNING_PLEDGE, prefs.morningPledge, prefs.morningHour, now)
        scheduleDaily(context, ReminderType.EVENING_CHECK_IN, prefs.eveningCheckIn, prefs.eveningHour, now)
    }

    /**
     * "Did it pass?" in about [delayMs]. Call when the user leaves the ride-it-out timer before it
     * ends; call [cancelRideOut] when they come back or log the urge.
     */
    fun scheduleRideOut(context: Context, delayMs: Long = RIDE_OUT_DELAY_MS) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = NotificationActionReceiver.reminderAlarm(context, ReminderType.RIDE_OUT) ?: return
        runCatching {
            am.setWindow(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + delayMs, RIDE_OUT_WINDOW_MS, pi)
        }.onFailure { Log.w(TAG, "Couldn't schedule the ride-out follow-up", it) }
    }

    /** Drops a pending ride-out follow-up, and the notification if it already showed. */
    fun cancelRideOut(context: Context) {
        cancelAlarm(context, ReminderType.RIDE_OUT)
        EscNotifications.cancelReminder(context, ReminderType.RIDE_OUT)
    }

    /** An alarm fired: post the reminder if it is still wanted, then schedule the next one. */
    internal fun onAlarm(context: Context, type: ReminderType) {
        val state = context.escRepository().state.value
        val today = state.checkInFor(LocalDate.now().toString())
        val post = when (type) {
            ReminderType.MORNING_PLEDGE -> state.reminders.morningPledge && today?.pledged != true
            ReminderType.EVENING_CHECK_IN -> state.reminders.eveningCheckIn && today?.checkedIn != true
            ReminderType.RIDE_OUT -> true
        }
        if (post) EscNotifications.postReminder(context, type)
        if (type != ReminderType.RIDE_OUT) sync(context, state.reminders)
    }

    /**
     * The next local [hour]:00 that is more than a minute after [now]. A just-fired alarm therefore
     * schedules tomorrow. Daylight-saving gaps resolve to the next valid time.
     */
    internal fun nextOccurrence(hour: Int, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val h = hour.coerceIn(0, 23)
        val nowZoned = Instant.ofEpochMilli(now).atZone(zone)
        val today = nowZoned.toLocalDate().atTime(h, 0).atZone(zone)
        val next = if (today.toInstant().toEpochMilli() > now + 60_000L) today else nowZoned.toLocalDate().plusDays(1).atTime(h, 0).atZone(zone)
        return next.toInstant().toEpochMilli()
    }

    private fun scheduleDaily(context: Context, type: ReminderType, on: Boolean, hour: Int, now: Long) {
        if (!on) {
            cancelAlarm(context, type)
            EscNotifications.cancelReminder(context, type)
            return
        }
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = NotificationActionReceiver.reminderAlarm(context, type) ?: return
        runCatching { am.setWindow(AlarmManager.RTC_WAKEUP, nextOccurrence(hour, now), DAILY_WINDOW_MS, pi) }
            .onFailure { Log.w(TAG, "Couldn't schedule $type", it) }
    }

    private fun cancelAlarm(context: Context, type: ReminderType) {
        val pi = NotificationActionReceiver.reminderAlarm(context, type, create = false) ?: return
        context.getSystemService(AlarmManager::class.java)?.cancel(pi)
        pi.cancel()
    }
}
