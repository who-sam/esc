package app.esc.hell.core.watchdog

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import androidx.annotation.WorkerThread
import app.esc.hell.core.notify.EscNotifications
import app.esc.hell.core.notify.EscNotifications.AlertKind
import app.esc.hell.core.platform.deviceProtectedContext
import app.esc.hell.core.platform.escRepository
import app.esc.hell.core.platform.isAdbEnabled
import app.esc.hell.core.platform.isAdbWifiEnabled
import app.esc.hell.core.platform.isAlertsChannelOn
import app.esc.hell.core.platform.isDeviceAdminActive
import app.esc.hell.core.platform.isScreenInteractive
import app.esc.hell.core.platform.isVpnActive
import app.esc.hell.core.platform.privateDnsHost
import app.esc.hell.domain.NetworkRules
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.TamperKind
import app.esc.hell.service.EscAccessibilityService

/**
 * One background health pass: the work behind the watchdog job, the boot receiver and the
 * accessibility-settings observer. It is cheap (a few settings reads). Synchronized, because those
 * three can overlap.
 *
 * While protection is on:
 * - **Guard.** Running: heartbeat, and drop the alert. Switched off in Settings: alert now and log a
 *   GUARD_GAP event. Enabled but not bound (a crash, or still starting after a boot): check again
 *   after [STALL_GRACE_MS], and alert only if it is still down then.
 * - **Uninstall protection.** Alert when it goes from on to off. The admin receiver logs the event.
 * - **DNS, VPN, debugging.** Alert only, on the change to the bad state: the DNS filter going away,
 *   a VPN coming up, debugging switched on. Each alert is cleared once the state is good again. Events
 *   are logged here only while the guard isn't running; while it runs, the guard logs them itself.
 *
 * Every pass ticks the monotonic clock. That also applies due loosening requests and drops an
 * expired 7-day wait. Then the status notification and the widget are refreshed.
 */
internal object GuardCheck {

    /** How long an enabled-but-silent guard may stay down before it counts (it can take a while to bind after boot). */
    const val STALL_GRACE_MS = 3 * 60_000L

    @WorkerThread
    @Synchronized
    fun run(context: Context) {
        val app = context.applicationContext
        val repo = app.escRepository()
        val now = repo.nowMs()
        repo.tickMonotonic(now)
        val memory = Memory(app)
        val protection = repo.state.value.protection

        if (!protection.active) {
            EscNotifications.cancelAllGuardAlerts(app)
            memory.clear()
        } else {
            val guardRunning = checkGuard(app, memory, now)
            if (guardRunning) repo.heartbeat(now, screenOn = app.isScreenInteractive())
            checkAdmin(app, memory)
            checkNetworkAndDebugging(app, memory, logEvents = !guardRunning)
        }
        EscBackground.refreshSurfaces(app, repo.state.value)
    }

    /** Returns true when the guard is bound and running. */
    private fun checkGuard(context: Context, memory: Memory, now: Long): Boolean {
        if (EscAccessibilityService.isRunning) {
            if (memory.guardDownSinceMs != 0L || memory.guardAlerted) EscNotifications.cancelGuardAlert(context, AlertKind.GUARD_OFF)
            memory.guardDownSinceMs = 0L
            memory.guardAlerted = false
            return true
        }
        val enabled = context.isGuardEnabledInSettings()
        if (memory.guardDownSinceMs == 0L || memory.guardDownSinceMs > now) memory.guardDownSinceMs = now
        val confirmed = !enabled || now - memory.guardDownSinceMs >= STALL_GRACE_MS
        when {
            confirmed && !memory.guardAlerted -> {
                memory.guardAlerted = true
                EscNotifications.postGuardAlert(context, AlertKind.GUARD_OFF)
                context.escRepository().recordTamperEvent(
                    TamperKind.GUARD_GAP,
                    if (enabled) "Stopped by the phone" else "Switched off in Settings",
                    now
                )
            }
            confirmed -> EscNotifications.postGuardAlert(context, AlertKind.GUARD_OFF) // keep it showing; no new sound
            else -> GuardWatchdogJob.scheduleFollowUp(context, STALL_GRACE_MS)
        }
        return false
    }

    private fun checkAdmin(context: Context, memory: Memory) {
        val on = context.isDeviceAdminActive()
        if (on) EscNotifications.cancelGuardAlert(context, AlertKind.ADMIN_OFF)
        else if (memory.adminWasOn) EscNotifications.postGuardAlert(context, AlertKind.ADMIN_OFF)
        memory.adminWasOn = on
    }

    private fun checkNetworkAndDebugging(context: Context, memory: Memory, logEvents: Boolean) {
        val repo = context.escRepository()

        val dnsOn = DnsFilter.fromHost(context.privateDnsHost()) != null
        if (dnsOn) {
            EscNotifications.cancelGuardAlert(context, AlertKind.DNS_OFF)
        } else if (memory.dnsWasOn) {
            EscNotifications.postGuardAlert(context, AlertKind.DNS_OFF)
            if (logEvents) repo.recordTamperEvent(TamperKind.DNS_OFF, "Private DNS changed")
        }
        memory.dnsWasOn = dnsOn
        // With full lockdown esc sets the filter itself: put it back (a no-op without device owner).
        if (!dnsOn && NetworkRules.privateDnsSupported(Build.VERSION.SDK_INT)) runCatching { repo.syncLockdown() }

        // Muting esc's alerts channel silences every alert above; it shows on the health list and the log.
        val alertsOn = context.isAlertsChannelOn()
        if (!alertsOn && memory.alertsWereOn) repo.recordTamperEvent(TamperKind.SETTINGS_PAGE, "Protection alerts were switched off")
        memory.alertsWereOn = alertsOn

        val vpn = context.isVpnActive()
        if (!vpn) {
            EscNotifications.cancelGuardAlert(context, AlertKind.VPN_ON)
        } else if (!memory.vpnWasOn) {
            EscNotifications.postGuardAlert(context, AlertKind.VPN_ON)
            if (logEvents) repo.recordTamperEvent(TamperKind.VPN)
        }
        memory.vpnWasOn = vpn

        val debugging = context.isAdbEnabled() || context.isAdbWifiEnabled()
        if (!debugging) {
            EscNotifications.cancelGuardAlert(context, AlertKind.DEBUGGING_ON)
        } else if (!memory.debuggingWasOn) {
            EscNotifications.postGuardAlert(context, AlertKind.DEBUGGING_ON)
            if (logEvents) repo.recordTamperEvent(TamperKind.ADB_ON)
        }
        memory.debuggingWasOn = debugging
    }

    /** The guard is switched on in Accessibility settings (bound or not). */
    private fun Context.isGuardEnabledInSettings(): Boolean {
        val component = ComponentName(this, EscAccessibilityService::class.java)
        val names = setOf(component.flattenToString(), component.flattenToShortString())
        val enabled = runCatching {
            Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull() ?: return false
        return enabled.split(':').any { entry -> names.any { it.equals(entry.trim(), ignoreCase = true) } }
    }

    /** What the last pass saw, so alerts fire on changes only. Device-protected, so it works before unlock. */
    private class Memory(context: Context) {
        private val prefs: SharedPreferences =
            context.deviceProtectedContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        var guardDownSinceMs: Long
            get() = prefs.getLong("guard_down_since", 0L)
            set(v) = prefs.edit().putLong("guard_down_since", v).apply()
        var guardAlerted: Boolean
            get() = prefs.getBoolean("guard_alerted", false)
            set(v) = prefs.edit().putBoolean("guard_alerted", v).apply()
        var adminWasOn: Boolean
            get() = prefs.getBoolean("admin_on", false)
            set(v) = prefs.edit().putBoolean("admin_on", v).apply()
        var dnsWasOn: Boolean
            get() = prefs.getBoolean("dns_on", false)
            set(v) = prefs.edit().putBoolean("dns_on", v).apply()
        var vpnWasOn: Boolean
            get() = prefs.getBoolean("vpn_on", false)
            set(v) = prefs.edit().putBoolean("vpn_on", v).apply()
        var alertsWereOn: Boolean
            get() = prefs.getBoolean("alerts_on", true)
            set(v) = prefs.edit().putBoolean("alerts_on", v).apply()
        var debuggingWasOn: Boolean
            get() = prefs.getBoolean("debugging_on", false)
            set(v) = prefs.edit().putBoolean("debugging_on", v).apply()

        fun clear() = prefs.edit().clear().apply()

        private companion object {
            const val PREFS = "esc_watchdog"
        }
    }
}
