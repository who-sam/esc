package app.esc.hell.ui.urge

import android.content.Context
import app.esc.hell.core.notify.ReminderScheduler

/**
 * The "Did it pass?" follow-up for the ride-it-out timer. When the user leaves the timer before it
 * ends, [schedule] sets an inexact alarm for the moment the timer would have finished; coming back
 * to the timer, or answering it, calls [cancel]. The alarm survives the app process being stopped.
 */
internal object RideOutReminder {
    /** Shows the follow-up at about wall-clock [atMs]. Replaces any earlier one. Does nothing if [atMs] has passed. */
    fun schedule(context: Context, atMs: Long, nowMs: Long = System.currentTimeMillis()) {
        val delay = atMs - nowMs
        if (delay <= 0L) return
        ReminderScheduler.scheduleRideOut(context.applicationContext, delay)
    }

    /** Drops a scheduled follow-up and clears one already shown. */
    fun cancel(context: Context) {
        ReminderScheduler.cancelRideOut(context.applicationContext)
    }
}
