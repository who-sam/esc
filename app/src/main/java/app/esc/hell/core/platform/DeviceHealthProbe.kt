package app.esc.hell.core.platform

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.annotation.WorkerThread
import app.esc.hell.core.link.LockInstaller
import app.esc.hell.core.link.LockLink
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.data.EscStorage
import app.esc.hell.BuildConfig
import app.esc.hell.domain.HealthFix
import app.esc.hell.domain.NetworkRules
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.ProtectionState

/**
 * A snapshot of the phone-side facts protection depends on. Pure data: turn it into rows and a
 * verdict with `ProtectionHealth.from(health, state)`.
 *
 * Nullable fields are "can't tell on this phone".
 */
data class DeviceHealth(
    /** esc's accessibility service ("Guard") is enabled. */
    val guardOn: Boolean,
    /** esc lock's device admin ("Uninstall protection") is active. */
    val adminOn: Boolean,
    /** The admin holds force-lock. False also when the admin is off. */
    val forceLockGranted: Boolean,
    /** esc lock is device owner ("Full lockdown"). */
    val deviceOwner: Boolean,
    /** Private DNS hostname in use, or null when off / automatic. */
    val privateDnsHost: String?,
    val batteryUnrestricted: Boolean,
    val notificationsAllowed: Boolean,
    val secureLockScreen: Boolean,
    val adbEnabled: Boolean,
    val adbWifiEnabled: Boolean,
    val vpnActive: Boolean,
    /** An accessibility shortcut can toggle the guard; null when unreadable. */
    val guardOnShortcut: Boolean?,
    /** Exempt from app hibernation; null before Android 11. */
    val hibernationExempt: Boolean?,
    /** Work profile, private space or clone profiles. */
    val extraProfiles: Int,
    /** Installed browsers other than Chrome (Chrome too when every browser is locked), by package. */
    val otherBrowsers: Set<String>,
    /** Of [otherBrowsers], those hidden by full lockdown. */
    val hiddenBrowsers: Set<String>,
    /** Wall-clock time of the probe. */
    val checkedAtMs: Long,
    /** The phone has Private DNS at all (Android 9+). */
    val privateDnsSupported: Boolean = true,
    /** An HTTP proxy (Wi-Fi or global) is set. */
    val proxyActive: Boolean = false,
    /** esc's "Protection alerts" channel isn't switched off. */
    val alertsChannelOn: Boolean = true,
    /** This build switches USB debugging off under full lockdown (release builds do; debug builds don't). */
    val lockdownBlocksDebugging: Boolean = true,
    /** esc is on record as installed by Google Play, so banking apps accept the guard; null when unreadable. */
    val storeInstalled: Boolean? = true,
    /** esc lock, the app that holds uninstall protection and full lockdown, is installed. */
    val lockInstalled: Boolean = true
) {
    /** The family filter in use, or null when Private DNS points elsewhere or is off. */
    val dnsFilterInUse: DnsFilter? get() = DnsFilter.fromHost(privateDnsHost)
    val familyDnsOn: Boolean get() = dnsFilterInUse != null
    /** Debugging over USB or Wi-Fi is on. */
    val debuggingOn: Boolean get() = adbEnabled || adbWifiEnabled
    /** Other browsers still usable without the guard (installed and not hidden). */
    val visibleOtherBrowsers: Set<String> get() = otherBrowsers - hiddenBrowsers
}

/** Reads [DeviceHealth] from the system. */
object DeviceHealthProbe {

    /**
     * Probes everything. Takes a few binder calls and a package query: run it on a background
     * thread (see `rememberDeviceHealth`). [state] decides whether Chrome counts as "another browser".
     */
    @WorkerThread
    fun probe(context: Context, state: ProtectionState): DeviceHealth {
        val app = context.applicationContext
        val lock = LockdownController.refreshStatus(app)
        val owner = lock?.deviceOwner == true
        val browsers = installedOtherBrowsers(app, includeChrome = state.blockAllBrowsers)
        val hidden = if (owner) browsers.filter { it in lock!!.hidden }.toSet() else emptySet()
        return DeviceHealth(
            guardOn = app.isAccessibilityServiceEnabled(),
            adminOn = lock?.adminActive == true,
            forceLockGranted = lock?.forceLock == true,
            deviceOwner = owner,
            privateDnsHost = app.privateDnsHost(),
            batteryUnrestricted = app.isIgnoringBatteryOptimizations(),
            notificationsAllowed = app.isNotificationPermissionGranted(),
            secureLockScreen = app.isDeviceSecure(),
            adbEnabled = app.isAdbEnabled(),
            adbWifiEnabled = app.isAdbWifiEnabled(),
            vpnActive = app.isVpnActive(),
            guardOnShortcut = app.isGuardOnAccessibilityShortcut(),
            // With a device owner (esc lock under full lockdown), Android turns "Manage app if
            // unused" off and greys it out for every app, while isAutoRevokeWhitelisted reads false.
            hibernationExempt = if (owner) true else app.isHibernationExempt(),
            extraProfiles = app.extraProfileCount(),
            otherBrowsers = browsers,
            hiddenBrowsers = hidden,
            checkedAtMs = System.currentTimeMillis(),
            privateDnsSupported = NetworkRules.privateDnsSupported(android.os.Build.VERSION.SDK_INT),
            proxyActive = app.isProxyActive(),
            alertsChannelOn = app.isAlertsChannelOn(),
            lockdownBlocksDebugging = BuildConfig.HARDEN_ADB,
            storeInstalled = app.isStoreInstalled(),
            lockInstalled = LockLink.isInstalled(app)
        )
    }

    private fun installedOtherBrowsers(context: Context, includeChrome: Boolean): Set<String> = runCatching {
        val own = context.packageName
        val linkBrowsers = LockdownController.findBrowserPackages(context)
        // Hidden packages don't answer the link query; count the ones esc hid as installed too.
        val candidates = linkBrowsers + EscStorage(context).getHiddenPackages()
        candidates.filter { LockdownController.isOtherBrowser(it, linkBrowsers, own, includeChrome) }.toSet()
    }.getOrDefault(emptySet())

}

/**
 * The system screen that fixes [fix], or null when the fix is in-app (the caller handles it).
 * The device-admin intents ([HealthFix.UNINSTALL_PROTECTION], [HealthFix.FORCE_LOCK_REGRANT]) must be
 * started from an Activity without `FLAG_ACTIVITY_NEW_TASK`, or Android drops them.
 */
fun Context.intentFor(fix: HealthFix): Intent? = when (fix) {
    HealthFix.GUARD_SETTINGS -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    HealthFix.UNINSTALL_PROTECTION -> requestDeviceAdminIntent()
    HealthFix.FORCE_LOCK_REGRANT -> requestForceLockRegrantIntent()
    HealthFix.BATTERY -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
    HealthFix.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    HealthFix.WIFI_SETTINGS -> Intent(Settings.ACTION_WIFI_SETTINGS)
    HealthFix.SCREEN_LOCK -> Intent(android.app.admin.DevicePolicyManager.ACTION_SET_NEW_PASSWORD)
    HealthFix.DEVELOPER_OPTIONS -> Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
    HealthFix.VPN_SETTINGS -> Intent(Settings.ACTION_VPN_SETTINGS)
    HealthFix.HIBERNATION ->
        if (android.os.Build.VERSION.SDK_INT >= 30) Intent(Intent.ACTION_AUTO_REVOKE_PERMISSIONS, Uri.parse("package:$packageName"))
        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
    HealthFix.PROFILES -> Intent(Settings.ACTION_SETTINGS)
    // In-app flows: the Private DNS steps sheet and the full-lockdown sheet.
    HealthFix.DNS_STEPS, HealthFix.FULL_LOCKDOWN_SHEET, HealthFix.BANKING_STEPS, HealthFix.INSTALL_LOCK -> null
}

/**
 * Opens the system screen for [fix], with fallbacks, and tells the repository a settings visit is
 * on purpose (no unlock prompt on return). Returns false for in-app fixes or when nothing opened.
 */
fun Context.launchFix(fix: HealthFix): Boolean {
    if (fix == HealthFix.INSTALL_LOCK) {
        escRepository().beginSystemSettingsVisit()
        LockInstaller.installAsync(this)
        return true
    }
    if (intentFor(fix) == null) return false
    if (fix == HealthFix.NOTIFICATIONS) escRepository().beginOwnNotificationSettingsVisit() else escRepository().beginSystemSettingsVisit()
    return when (fix) {
        HealthFix.GUARD_SETTINGS -> { openAccessibilitySettings(); true }
        HealthFix.BATTERY -> { openBatteryOptimizationSettings(); true }
        HealthFix.NOTIFICATIONS -> openNotificationSettings()
        HealthFix.SCREEN_LOCK -> openScreenLockSettings()
        HealthFix.DEVELOPER_OPTIONS -> openDeveloperSettings()
        HealthFix.VPN_SETTINGS -> openVpnSettings()
        HealthFix.HIBERNATION -> openAutoRevokeSettings()
        HealthFix.UNINSTALL_PROTECTION, HealthFix.FORCE_LOCK_REGRANT -> {
            // DeviceAdminAdd refuses to run as a new task: start it from the activity itself.
            val activity = findActivity() ?: return false
            runCatching { activity.startActivity(intentFor(fix)!!) }.isSuccess
        }
        else -> runCatching { startActivity(intentFor(fix)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
