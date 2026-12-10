package app.esc.hell.core.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.esc.hell.R
import app.esc.hell.core.platform.isNotificationPermissionGranted
import app.esc.hell.core.surface.EscLaunch
import app.esc.hell.core.surface.EscLaunch.Destination
import app.esc.hell.model.EscUiState
import app.esc.hell.ui.theme.escColorsFor
import app.esc.hell.util.formatDays
import app.esc.hell.util.formatTime

/**
 * Every notification esc posts.
 *
 * - Channels: status (low), alerts (high), reminders (default) and hard stop (low).
 * - The guard alert is always on. The status notification and reminders are opt-in (D7, see
 *   `ReminderPrefs`); callers (EscBackground, ReminderScheduler) check the prefs first.
 * - The text is neutral. The lock screen gets a generic public version.
 * - Every call is safe without the notification permission: it does nothing then. Safe on any
 *   thread.
 */
object EscNotifications {

    /** Why the guard alert fires. */
    enum class AlertKind {
        /** The guard (accessibility service) stopped while protection is on. */
        GUARD_OFF,
        /** Uninstall protection (device admin) was switched off. */
        ADMIN_OFF,
        /** The family DNS filter is not in use. */
        DNS_OFF,
        /** A VPN is on. */
        VPN_ON,
        /** USB or wireless debugging is on. */
        DEBUGGING_ON,
        /** An HTTP proxy is set (last, so the other alerts keep their notification IDs). */
        PROXY_ON
    }

    /** Reminder notifications. */
    enum class ReminderType {
        MORNING_PLEDGE,
        EVENING_CHECK_IN,
        /** "Did it pass?" 15 minutes after leaving the ride-it-out timer. */
        RIDE_OUT
    }

    internal const val CHANNEL_STATUS = "status"
    internal const val CHANNEL_ALERTS = "alerts"
    internal const val CHANNEL_REMINDERS = "reminders"
    internal const val CHANNEL_PANIC = "panic"

    private const val ID_STATUS = 1
    private const val ID_PANIC = 2
    private fun alertId(kind: AlertKind) = 100 + kind.ordinal
    internal fun reminderId(type: ReminderType) = 200 + type.ordinal

    /** Creates the channels. Idempotent and cheap; called by EscBackground.start. */
    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val channels = listOf(
            NotificationChannel(CHANNEL_ALERTS, "Protection alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When part of protection stops working, with a way to fix it."
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            },
            NotificationChannel(CHANNEL_STATUS, "Protection status", NotificationManager.IMPORTANCE_LOW).apply {
                description = "A quiet note while protection is on, with one-tap urge help. Off unless you turn it on in esc."
                setShowBadge(false)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            },
            NotificationChannel(CHANNEL_REMINDERS, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Morning pledge, evening check-in and urge follow-ups. Off unless you turn them on in esc."
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            },
            NotificationChannel(CHANNEL_PANIC, "Hard stop", NotificationManager.IMPORTANCE_LOW).apply {
                description = "The countdown while a hard stop keeps every extra lock on."
                setShowBadge(false)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            }
        )
        runCatching { nm.createNotificationChannels(channels) }
    }

    // ---------------------------------------------------------------------------------------------
    // Ongoing status (opt-in)
    // ---------------------------------------------------------------------------------------------

    /** Shows or updates the ongoing "Protected · n days" notification, or removes it when it shouldn't show. */
    fun showStatus(context: Context, state: EscUiState) {
        val p = state.protection
        if (!state.reminders.ongoingStatus || !p.active) {
            cancelStatus(context)
            return
        }
        val now = System.currentTimeMillis()
        val days = p.currentStreakDays(now)
        val title = "Protected · " + if (days < 1) "day one" else formatDays(days)
        val text = if (p.isPanicActive(now)) "Hard stop on until ${formatTime(p.panicUntilMs)}." else "Urge help is one tap away."
        val builder = base(context, CHANNEL_STATUS, R.drawable.ic_stat_esc)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(EscLaunch.pendingIntent(context, Destination.HOME))
            .addAction(R.drawable.ic_stat_urge, "I'm having an urge", EscLaunch.pendingIntent(context, Destination.URGE, 510))
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPublicVersion(publicVersion(context, CHANNEL_STATUS, R.drawable.ic_stat_esc, "Protection is on."))
            .setColor(colors.growth.toArgb())
        notify(context, ID_STATUS, builder)
    }

    fun cancelStatus(context: Context) = cancel(context, ID_STATUS)

    // ---------------------------------------------------------------------------------------------
    // Alerts (always on)
    // ---------------------------------------------------------------------------------------------

    /**
     * A high-priority alert with a tap-to-fix action. Posting the same kind again only updates it
     * (no second sound). The guard alert stays until the guard is back.
     */
    fun postGuardAlert(context: Context, kind: AlertKind) {
        val copy = alertCopy(kind)
        val fix = when (kind) {
            AlertKind.GUARD_OFF -> accessibilitySettings(context) ?: EscLaunch.pendingIntent(context, Destination.HEALTH)
            else -> EscLaunch.pendingIntent(context, Destination.HEALTH, 520 + kind.ordinal)
        }
        val builder = base(context, CHANNEL_ALERTS, R.drawable.ic_stat_alert)
            .setContentTitle(copy.first)
            .setContentText(copy.second)
            .setStyle(NotificationCompat.BigTextStyle().bigText(copy.second))
            .setContentIntent(fix)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setOnlyAlertOnce(true)
            .setPublicVersion(publicVersion(context, CHANNEL_ALERTS, R.drawable.ic_stat_alert, "Protection needs attention."))
            .setColor(colors.alert.toArgb())
        if (kind == AlertKind.GUARD_OFF) {
            builder.setOngoing(true)
                .addAction(0, "Turn it back on", fix)
                .addAction(0, "Open esc", EscLaunch.pendingIntent(context, Destination.HEALTH, 530))
        } else {
            builder.setAutoCancel(true).addAction(0, "See how to fix it", fix)
        }
        notify(context, alertId(kind), builder)
    }

    fun cancelGuardAlert(context: Context, kind: AlertKind) = cancel(context, alertId(kind))

    /** Removes every alert, e.g. when protection ends. */
    fun cancelAllGuardAlerts(context: Context) = AlertKind.entries.forEach { cancelGuardAlert(context, it) }

    private fun alertCopy(kind: AlertKind): Pair<String, String> = when (kind) {
        AlertKind.GUARD_OFF -> "esc's protection is paused" to
            "The guard isn't running, so blocked sites and Settings aren't covered. Tap to turn it back on."
        AlertKind.ADMIN_OFF -> "Uninstall protection is off" to
            "esc can be uninstalled right now. Open esc to turn uninstall protection back on."
        AlertKind.DNS_OFF -> "The family DNS filter is off" to
            "Private DNS was changed, so the phone-wide filter isn't working. Open esc to see how to set it again."
        AlertKind.VPN_ON -> "A VPN is on" to
            "A VPN can send traffic around the family DNS filter. Open esc to review it."
        AlertKind.PROXY_ON -> "A proxy is set" to
            "A proxy can send traffic around the family DNS filter. Open esc to review it."
        AlertKind.DEBUGGING_ON -> "Debugging is on" to
            "USB or wireless debugging can switch protection off from a computer. Open esc to review it."
    }

    private fun accessibilitySettings(context: Context): PendingIntent? {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(context.packageManager) == null) return null
        return PendingIntent.getActivity(context, 540, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    // ---------------------------------------------------------------------------------------------
    // Reminders (opt-in, scheduled by ReminderScheduler)
    // ---------------------------------------------------------------------------------------------

    /** Posts a reminder now. Whether it should post (prefs, already done today) is the caller's call. */
    fun postReminder(context: Context, type: ReminderType) {
        val builder = when (type) {
            ReminderType.MORNING_PLEDGE -> base(context, CHANNEL_REMINDERS, R.drawable.ic_stat_sprout)
                .setContentTitle("A new day")
                .setContentText("Make today's pledge. It takes a second.")
                .setContentIntent(EscLaunch.pendingIntent(context, Destination.HOME, 550))
                .addAction(0, "Pledge today", NotificationActionReceiver.pending(context, NotificationActionReceiver.ACTION_PLEDGE))
                .setColor(colors.growth.toArgb())
            ReminderType.EVENING_CHECK_IN -> base(context, CHANNEL_REMINDERS, R.drawable.ic_stat_sprout)
                .setContentTitle("How did today go?")
                .setContentText("A short check-in: mood, urges and a line for yourself.")
                .setContentIntent(EscLaunch.pendingIntent(context, Destination.CHECK_IN, 551))
                .addAction(0, "Check in", EscLaunch.pendingIntent(context, Destination.CHECK_IN, 552))
                .setColor(colors.growth.toArgb())
            ReminderType.RIDE_OUT -> base(context, CHANNEL_REMINDERS, R.drawable.ic_stat_urge)
                .setContentTitle("Did it pass?")
                .setContentText("You were riding out an urge. Open urge help if it's still there.")
                .setContentIntent(EscLaunch.pendingIntent(context, Destination.URGE, 553))
                .addAction(0, "It passed", NotificationActionReceiver.pending(context, NotificationActionReceiver.ACTION_URGE_PASSED))
                .addAction(0, "Still here", EscLaunch.pendingIntent(context, Destination.URGE, 554))
                .setColor(colors.ink.toArgb())
        }
        builder.setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setPublicVersion(publicVersion(context, CHANNEL_REMINDERS, R.drawable.ic_stat_esc, "A reminder from esc."))
        notify(context, reminderId(type), builder)
    }

    fun cancelReminder(context: Context, type: ReminderType) = cancel(context, reminderId(type))

    // ---------------------------------------------------------------------------------------------
    // Hard stop countdown
    // ---------------------------------------------------------------------------------------------

    /** An ongoing countdown while the panic switch runs, until [untilMs]. It removes itself at the end. */
    fun showPanicCountdown(context: Context, untilMs: Long) {
        val remaining = untilMs - System.currentTimeMillis()
        if (remaining <= 0L) {
            cancelPanicCountdown(context)
            return
        }
        val builder = base(context, CHANNEL_PANIC, R.drawable.ic_stat_timer)
            .setContentTitle("Hard stop is on")
            .setContentText("Every extra lock stays on until ${formatTime(untilMs)}. It can't be ended early.")
            .setContentIntent(EscLaunch.pendingIntent(context, Destination.HOME, 560))
            .addAction(R.drawable.ic_stat_urge, "Urge help", EscLaunch.pendingIntent(context, Destination.URGE, 561))
            .setWhen(untilMs)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setTimeoutAfter(remaining)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPublicVersion(publicVersion(context, CHANNEL_PANIC, R.drawable.ic_stat_timer, "A timer is running."))
            .setColor(colors.ink.toArgb())
        notify(context, ID_PANIC, builder)
    }

    fun cancelPanicCountdown(context: Context) = cancel(context, ID_PANIC)

    // ---------------------------------------------------------------------------------------------
    // Plumbing
    // ---------------------------------------------------------------------------------------------

    /** Notification accents follow the light palette: the system tints them for dark itself. */
    private val colors by lazy { escColorsFor(dark = false) }

    private fun base(context: Context, channel: String, @DrawableRes icon: Int) =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(icon)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setLocalOnly(true)

    private fun publicVersion(context: Context, channel: String, @DrawableRes icon: Int, text: String) =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(icon)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .build()

    private fun notify(context: Context, id: Int, builder: NotificationCompat.Builder) {
        if (!context.isNotificationPermissionGranted()) return
        runCatching { NotificationManagerCompat.from(context).notify(id, builder.build()) }
    }

    private fun cancel(context: Context, id: Int) {
        runCatching { NotificationManagerCompat.from(context).cancel(id) }
    }
}
