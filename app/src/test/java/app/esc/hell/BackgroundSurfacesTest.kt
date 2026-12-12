package app.esc.hell

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.app.job.JobScheduler
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import app.esc.hell.core.notify.EscNotifications
import app.esc.hell.core.notify.EscNotifications.AlertKind
import app.esc.hell.core.notify.EscNotifications.ReminderType
import app.esc.hell.core.notify.ReminderScheduler
import app.esc.hell.core.surface.EscLaunch
import app.esc.hell.core.platform.escRepository
import app.esc.hell.core.surface.ActionsWidget
import app.esc.hell.core.surface.DhikrWidget
import app.esc.hell.core.surface.EscWidgetProvider
import app.esc.hell.core.surface.ShieldWidget
import app.esc.hell.core.surface.VerseWidget
import app.esc.hell.core.surface.WeekWidget
import app.esc.hell.core.surface.WidgetContent
import app.esc.hell.core.surface.WidgetState
import app.esc.hell.domain.Faith
import app.esc.hell.core.watchdog.GuardWatchdogJob
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ProtectionState
import app.esc.hell.model.ReminderPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

/** Notifications, reminder alarms, the watchdog job and the widget text. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BackgroundSurfacesTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val nm: NotificationManager get() = app.getSystemService(NotificationManager::class.java)
    private val day = ProtectionState.DAY_MS
    private val now = System.currentTimeMillis()

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        EscNotifications.ensureChannels(app)
    }

    private fun active(days: Int, reminders: ReminderPrefs = ReminderPrefs(), panicUntil: Long = 0L) = EscUiState(
        protection = ProtectionState(active = true, activatedAtMs = now - days * day, cleanSinceMs = now - days * day - 60_000L, panicUntilMs = panicUntil),
        reminders = reminders
    )

    private fun posted() = shadowOf(nm).allNotifications

    // --- Channels and alerts -------------------------------------------------------------------

    @Test
    fun channelsAreCreatedOnce() {
        EscNotifications.ensureChannels(app)
        val ids = nm.notificationChannels.map { it.id }.toSet()
        assertEquals(setOf("status", "alerts", "reminders", "panic"), ids)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, nm.getNotificationChannel("alerts").importance)
        assertEquals(NotificationManager.IMPORTANCE_LOW, nm.getNotificationChannel("status").importance)
    }

    @Test
    fun guardAlertIsOngoingAndCancellable() {
        EscNotifications.postGuardAlert(app, AlertKind.GUARD_OFF)
        val n = posted().single()
        assertTrue(n.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals("esc's protection is paused", n.extras.getString(NotificationCompat.EXTRA_TITLE))
        assertNotNull(n.publicVersion)
        EscNotifications.cancelGuardAlert(app, AlertKind.GUARD_OFF)
        assertTrue(posted().isEmpty())
    }

    @Test
    fun everyAlertKindPostsItsOwnNotification() {
        AlertKind.entries.forEach { EscNotifications.postGuardAlert(app, it) }
        assertEquals(AlertKind.entries.size, posted().size)
        EscNotifications.cancelAllGuardAlerts(app)
        assertTrue(posted().isEmpty())
    }

    @Test
    fun nothingPostsWithoutPermission() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        EscNotifications.postGuardAlert(app, AlertKind.DNS_OFF)
        EscNotifications.postReminder(app, ReminderType.MORNING_PLEDGE)
        assertTrue(posted().isEmpty())
    }

    // --- Status and hard stop ------------------------------------------------------------------

    @Test
    fun statusIsOptIn() {
        EscNotifications.showStatus(app, active(12))
        assertTrue(posted().isEmpty())
        EscNotifications.showStatus(app, active(12, ReminderPrefs(ongoingStatus = true)))
        val n = posted().single()
        assertEquals("Protected · 12 days", n.extras.getString(NotificationCompat.EXTRA_TITLE))
        assertEquals(1, n.actions.size)
    }

    @Test
    fun statusGoesAwayWhenProtectionEnds() {
        EscNotifications.showStatus(app, active(3, ReminderPrefs(ongoingStatus = true)))
        EscNotifications.showStatus(app, EscUiState(reminders = ReminderPrefs(ongoingStatus = true)))
        assertTrue(posted().isEmpty())
    }

    @Test
    fun panicCountdownOnlyWhileRunning() {
        EscNotifications.showPanicCountdown(app, now - 1_000L)
        assertTrue(posted().isEmpty())
        EscNotifications.showPanicCountdown(app, now + 3_600_000L)
        val n = posted().single()
        assertTrue(n.extras.getBoolean(NotificationCompat.EXTRA_CHRONOMETER_COUNT_DOWN))
        EscNotifications.cancelPanicCountdown(app)
        assertTrue(posted().isEmpty())
    }

    // --- Reminders -----------------------------------------------------------------------------

    @Test
    fun nextOccurrenceIsTodayOrTomorrow() {
        val zone = ZoneId.of("Europe/Paris")
        fun at(h: Int, m: Int, s: Int = 0) = LocalDateTime.of(2026, 3, 10, h, m, s).atZone(zone).toInstant().toEpochMilli()
        assertEquals(at(8, 0), ReminderScheduler.nextOccurrence(8, at(7, 30), zone))
        // A just-fired alarm schedules tomorrow.
        assertEquals(at(8, 0) + day, ReminderScheduler.nextOccurrence(8, at(8, 0, 20), zone))
        assertEquals(at(21, 0), ReminderScheduler.nextOccurrence(21, at(8, 0), zone))
        // Out-of-range hours are clamped.
        assertEquals(at(23, 0), ReminderScheduler.nextOccurrence(40, at(8, 0), zone))
    }

    @Test
    fun nextOccurrenceHandlesDaylightSaving() {
        val zone = ZoneId.of("Europe/Paris")
        // 2026-03-29: clocks jump from 02:00 to 03:00, so that day is 23 hours long.
        val before = LocalDateTime.of(2026, 3, 28, 9, 0).atZone(zone).toInstant().toEpochMilli()
        val expected = LocalDateTime.of(2026, 3, 29, 8, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expected, ReminderScheduler.nextOccurrence(8, before, zone))
    }

    @Test
    fun syncSchedulesOnlyEnabledReminders() {
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        ReminderScheduler.sync(app, ReminderPrefs(morningPledge = true))
        assertEquals(1, alarms.scheduledAlarms.size)
        ReminderScheduler.sync(app, ReminderPrefs(morningPledge = true, eveningCheckIn = true))
        assertEquals(2, alarms.scheduledAlarms.size)
        ReminderScheduler.sync(app, ReminderPrefs())
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun rideOutCanBeCancelled() {
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        ReminderScheduler.scheduleRideOut(app)
        assertEquals(1, alarms.scheduledAlarms.size)
        ReminderScheduler.cancelRideOut(app)
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun remindersHaveTheirActions() {
        EscNotifications.postReminder(app, ReminderType.RIDE_OUT)
        val n = posted().single()
        assertEquals(listOf("It passed", "Still here"), n.actions.map { it.title.toString() })
    }

    // --- Watchdog and quick access -------------------------------------------------------------

    @Test
    fun watchdogSchedulesOncePeriodic() {
        val scheduler = app.getSystemService(JobScheduler::class.java)
        GuardWatchdogJob.schedule(app)
        GuardWatchdogJob.schedule(app)
        assertEquals(1, scheduler.allPendingJobs.size)
        assertTrue(scheduler.allPendingJobs.single().isPeriodic)
        GuardWatchdogJob.cancel(app)
        assertTrue(scheduler.allPendingJobs.isEmpty())
    }

    @Test
    fun launchIntentsCarryTheirExtra() {
        val urge = EscLaunch.intent(app, EscLaunch.Destination.URGE)
        assertTrue(urge.getBooleanExtra(EscLaunch.EXTRA_OPEN_URGE, false))
        assertEquals(MainActivity::class.java.name, urge.component?.className)
        val home = EscLaunch.intent(app, EscLaunch.Destination.HOME)
        assertNull(home.extras)
    }

    @Test
    fun widgetText() {
        val off = WidgetContent.from(EscUiState(), now, compact = false)
        assertEquals("esc", off.count)
        assertEquals("Tap to set up", off.caption)
        val one = WidgetContent.from(active(1), now, compact = false)
        assertEquals("1", one.count)
        assertEquals("day clean", one.caption)
        val many = WidgetContent.from(active(42), now, compact = true)
        assertEquals("42", many.count)
        assertEquals("days", many.caption)
        assertEquals("42 days clean. Tap for your best streak.", many.spoken)
    }

    @Test
    fun widgetStreakCyclesBestAndNextMilestone() {
        val s = active(3)
        val best = WidgetContent.from(s, now, compact = false, view = 1)
        assertEquals("3", best.count)
        assertEquals("best streak", best.caption)
        val next = WidgetContent.from(s, now, compact = false, view = 2)
        assertEquals("4", next.count)
        assertEquals("days to 1 week", next.caption)
        // It wraps around, so the widget can keep counting taps.
        assertEquals(WidgetContent.from(s, now, compact = false, view = 0), WidgetContent.from(s, now, compact = false, view = 3))
    }

    @Test
    fun verseOffsetStartsOverEachDay() {
        val day = 20_000L
        assertEquals(0, WidgetState.verseOffset(app, day))
        WidgetState.nextVerse(app, day)
        WidgetState.nextVerse(app, day)
        assertEquals(2, WidgetState.verseOffset(app, day))
        assertEquals(Faith.verseOfTheDay(day + 2), WidgetState.verse(app, day))
        assertEquals(0, WidgetState.verseOffset(app, day + 1))
    }

    /** Taps that should stay on the home screen send a broadcast; they never start esc. */
    private fun tap(views: android.widget.RemoteViews, id: Int): android.content.Intent? {
        val parent = android.widget.FrameLayout(app)
        val root = views.apply(app, parent)
        shadowOf(app).clearNextStartedActivities()
        shadowOf(app).clearBroadcastIntents()
        root.findViewById<android.view.View>(id).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNull("tap opened esc", shadowOf(app).nextStartedActivity)
        return shadowOf(app).broadcastIntents.lastOrNull()
    }

    @Test
    fun widgetTapsActInPlace() {
        val on = active(3)
        assertEquals(VerseWidget.ACTION_NEXT, tap(VerseWidget.views(app, null), R.id.widget_root)?.action)
        assertEquals(WeekWidget.ACTION_CYCLE, tap(WeekWidget.views(app, on, null, now), R.id.widget_root)?.action)
        assertEquals(ShieldWidget.ACTION_REFRESH, tap(ShieldWidget.views(app, true, listOf(true, true, true)), R.id.widget_root)?.action)
        assertEquals(ActionsWidget.ACTION_PLEDGE, tap(ActionsWidget.views(app, pledged = false), R.id.widget_act_checkin)?.action)
        assertEquals(DhikrWidget.ACTION_TAP, tap(DhikrWidget.views(app), R.id.widget_dhikr_bead)?.action)
        // Whole cards, so a tap that misses a button never falls through to the launcher opening esc.
        assertEquals(DhikrWidget.ACTION_TAP, tap(DhikrWidget.views(app), R.id.widget_root)?.action)
        assertEquals(WeekWidget.ACTION_CYCLE, tap(WeekWidget.views(app, EscUiState(), null, now), R.id.widget_root)?.action)
        assertEquals(ActionsWidget.ACTION_IDLE, tap(ActionsWidget.views(app, pledged = true), R.id.widget_root)?.action)
        assertEquals(EscWidgetProvider.ACTION_CYCLE, tap(EscWidgetProvider.render(app, on, null), android.R.id.background)?.action)
        assertEquals(EscWidgetProvider.ACTION_CYCLE, tap(EscWidgetProvider.render(app, on, null), R.id.widget_info)?.action)
    }

    @Test
    fun pledgeFromTheWidget() {
        ActionsWidget().onReceive(app, android.content.Intent(app, ActionsWidget::class.java).setAction(ActionsWidget.ACTION_PLEDGE))
        val today = java.time.LocalDate.now().toString()
        assertTrue(app.escRepository().state.value.checkInFor(today)?.pledged == true)
    }
}
