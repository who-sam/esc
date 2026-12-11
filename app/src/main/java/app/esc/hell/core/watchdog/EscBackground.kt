package app.esc.hell.core.watchdog

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import app.esc.hell.core.notify.EscNotifications
import app.esc.hell.core.notify.EscNotifications.ReminderType
import app.esc.hell.core.notify.ReminderScheduler
import app.esc.hell.core.platform.escRepository
import app.esc.hell.core.surface.EscWidgets
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ProtectionState
import app.esc.hell.model.ReminderPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Keeps esc's background and system surfaces in step with the repository state, for as long as
 * the process lives. Call [start] once from `Application.onCreate`. It is idempotent, and the
 * boot receiver, the widget and the tile call it too, so it runs however the process started.
 *
 * It watches the state and:
 * - schedules or cancels the watchdog job when protection starts or ends;
 * - re-syncs the reminder alarms when the reminder prefs change;
 * - updates the opt-in status notification, the hard-stop countdown and the widget when the
 *   streak day, protection or the hard stop change (and at each streak-day boundary);
 * - clears today's pledge or check-in reminder once it is done in the app.
 *
 * It also watches the Accessibility setting, so switching the guard off raises the alert at once
 * instead of at the next watchdog run.
 *
 * Nothing runs on the main thread: all of it runs on Dispatchers.Default.
 */
object EscBackground {

    private const val TAG = "EscBackground"
    private val started = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var dayTicker: Job? = null

    /** What the surfaces depend on. A change in any field triggers an update. */
    private data class SurfaceKey(
        val active: Boolean,
        val streakDays: Int,
        val cleanSinceMs: Long,
        val panicUntilMs: Long,
        val reminders: ReminderPrefs,
        val pledgedToday: Boolean,
        val checkedInToday: Boolean,
        /** The widget shows the verse of the day only with Islamic reminders on, and it changes daily. */
        val islamic: Boolean,
        val today: String
    ) {
        companion object {
            fun of(state: EscUiState, now: Long): SurfaceKey {
                val p = state.protection
                val today = state.checkInFor(LocalDate.now().toString())
                return SurfaceKey(
                    active = p.active,
                    streakDays = p.currentStreakDays(now),
                    cleanSinceMs = p.cleanSinceMs,
                    panicUntilMs = p.panicUntilMs,
                    reminders = state.reminders,
                    pledgedToday = today?.pledged == true,
                    checkedInToday = today?.checkedIn == true,
                    islamic = state.islamicReminders,
                    today = LocalDate.now().toString()
                )
            }
        }
    }

    /** Starts watching. Safe to call from any entry point and any thread; only the first call does anything. */
    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch {
            runCatching { EscNotifications.ensureChannels(app) }
            val repo = app.escRepository()
            var last: SurfaceKey? = null
            repo.state
                .map { SurfaceKey.of(it, System.currentTimeMillis()) }
                .distinctUntilChanged()
                .collect { key ->
                    runCatching { onChange(app, last, key, repo.state.value) }
                        .onFailure { Log.e(TAG, "Surface update failed", it) }
                    last = key
                }
        }
        watchGuardSetting(app)
    }

    /**
     * The guard just connected: clear its alert now rather than at the next watchdog run. Meant
     * for the accessibility service's onServiceConnected.
     */
    fun onGuardConnected(context: Context) {
        val app = context.applicationContext
        scope.launch { runCatching { GuardCheck.run(app) } }
    }

    /**
     * Notifications were just allowed: show what couldn't show before (the opt-in status
     * notification, the hard-stop countdown) now, off the main thread.
     */
    fun onNotificationsAllowed(context: Context) {
        val app = context.applicationContext
        scope.launch { runCatching { refreshSurfaces(app, app.escRepository().state.value) } }
    }

    /** Re-draws the status notification, the hard-stop countdown and the widget from [state]. */
    fun refreshSurfaces(context: Context, state: EscUiState) {
        EscNotifications.showStatus(context, state)
        val p = state.protection
        if (p.isPanicActive()) EscNotifications.showPanicCountdown(context, p.panicUntilMs)
        else EscNotifications.cancelPanicCountdown(context)
        EscWidgets.updateAll(context, state)
    }

    private fun onChange(context: Context, last: SurfaceKey?, key: SurfaceKey, state: EscUiState) {
        if (last == null || last.reminders != key.reminders) ReminderScheduler.sync(context, key.reminders)

        if (last == null || last.active != key.active) {
            if (key.active) {
                GuardWatchdogJob.schedule(context)
            } else {
                GuardWatchdogJob.cancel(context)
                EscNotifications.cancelAllGuardAlerts(context)
            }
            // A new activation starts from a clean slate: re-check right away.
            if (last != null && key.active) GuardCheck.run(context)
        }

        if (key.pledgedToday) EscNotifications.cancelReminder(context, ReminderType.MORNING_PLEDGE)
        if (key.checkedInToday) EscNotifications.cancelReminder(context, ReminderType.EVENING_CHECK_IN)

        refreshSurfaces(context, state)
        scheduleDayTick(context, state.protection)
    }

    /** Refreshes the surfaces when the streak reaches its next whole day, while the process lives. */
    private fun scheduleDayTick(context: Context, p: ProtectionState) {
        dayTicker?.cancel()
        if (!p.active || p.cleanSinceMs <= 0L) return
        val now = System.currentTimeMillis()
        val nextDayAt = p.cleanSinceMs + (p.currentStreakDays(now) + 1L) * ProtectionState.DAY_MS
        dayTicker = scope.launch {
            delay((nextDayAt - now).coerceAtLeast(1_000L) + 1_000L)
            runCatching { refreshSurfaces(context, context.escRepository().state.value) }
        }
    }

    private fun watchGuardSetting(context: Context) {
        val uri: Uri = Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                // The protection widget shows the guard's state, protection on or not.
                scope.launch {
                    delay(2_000L)
                    runCatching { EscWidgets.updateAll(context, context.escRepository().state.value) }
                }
                if (!context.escRepository().isProtectionActive()) return
                scope.launch {
                    // Give the system a moment to bind or unbind the service before looking.
                    delay(2_000L)
                    runCatching { GuardCheck.run(context) }
                }
            }
        }
        runCatching { context.contentResolver.registerContentObserver(uri, false, observer) }
            .onFailure { Log.w(TAG, "Couldn't watch the Accessibility setting", it) }
    }
}
