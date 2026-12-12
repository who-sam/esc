package app.esc.hell.core.platform

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.admin.DeviceAdminInfo
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.UserManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import app.esc.hell.EscApplication
import app.esc.hell.core.notify.EscNotifications
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.core.receiver.EscDeviceAdminReceiver
import app.esc.hell.data.EscRepository
import app.esc.hell.domain.NetworkRules
import app.esc.hell.service.EscAccessibilityService

fun Context.deviceProtectedContext(): Context {
    return if (isDeviceProtectedStorage) this else createDeviceProtectedStorageContext()
}

fun Context.escRepository(): EscRepository {
    val app = applicationContext as? EscApplication
    return app?.repository ?: EscRepository.getInstance(this)
}

fun Context.isDeviceLocked(): Boolean {
    val km = getSystemService(KeyguardManager::class.java)
    return km?.isKeyguardLocked == true
}

/** True when the phone has a secure lock screen (PIN, pattern, password, biometrics). */
fun Context.isDeviceSecure(): Boolean {
    val km = getSystemService(KeyguardManager::class.java)
    return km?.isDeviceSecure == true
}

fun Context.isScreenInteractive(): Boolean {
    val pm = getSystemService(PowerManager::class.java)
    return pm?.isInteractive ?: true
}

fun Context.isAccessibilityServiceEnabled(): Boolean {
    if (EscAccessibilityService.isRunning) return true
    val expected = ComponentName(this, EscAccessibilityService::class.java)
    val flat = expected.flattenToString()
    val shortFlat = expected.flattenToShortString()
    val enabledServices = Settings.Secure.getString(
        contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    return enabledServices.split(':').any { entry ->
        entry.equals(flat, ignoreCase = true) || entry.equals(shortFlat, ignoreCase = true)
    }
}

fun Context.openAccessibilitySettings() {
    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        startActivity(intent)
    } catch (_: Exception) {
    }
}

fun Context.isDeviceAdminActive(): Boolean {
    val dpm = getSystemService(DevicePolicyManager::class.java) ?: return false
    val component = ComponentName(this, EscDeviceAdminReceiver::class.java)
    return dpm.isAdminActive(component)
}

fun Context.requestDeviceAdminIntent(): Intent {
    val component = ComponentName(this, EscDeviceAdminReceiver::class.java)
    return Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
        putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component)
        putExtra(
            DevicePolicyManager.EXTRA_ADD_EXPLANATION,
            "Keeps esc from being uninstalled while protection is on."
        )
    }
}

fun Context.removeDeviceAdmin() {
    try {
        val dpm = getSystemService(DevicePolicyManager::class.java) ?: return
        val component = ComponentName(this, EscDeviceAdminReceiver::class.java)
        if (dpm.isAdminActive(component)) {
            dpm.removeActiveAdmin(component)
        }
    } catch (_: Exception) {
    }
}

fun Context.isIgnoringBatteryOptimizations(): Boolean {
    val pm = getSystemService(PowerManager::class.java) ?: return false
    return pm.isIgnoringBatteryOptimizations(packageName)
}

@SuppressLint("BatteryLife")
fun Context.openBatteryOptimizationSettings() {
    try {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    } catch (_: Exception) {
        try {
            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(fallback)
        } catch (_: Exception) {
        }
    }
}

fun Context.openAppInfo(pkg: String = packageName) {
    try {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$pkg")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    } catch (_: Exception) {
    }
}

fun Context.vibrateShort(durationMs: Long = 35L) {
    try {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(VibratorManager::class.java)
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        } ?: return
        vibrator.vibrate(
            VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
        )
    } catch (_: Exception) {
    }
}

// --- Health probes (see DeviceHealthProbe). Each one is cheap but may cross a binder: call off the main thread. ---

/** True when the admin is active and was granted force-lock (admins activated before it was added lack it). */
fun Context.hasForceLockPolicy(): Boolean = runCatching {
    val dpm = getSystemService(DevicePolicyManager::class.java) ?: return false
    val component = ComponentName(this, EscDeviceAdminReceiver::class.java)
    dpm.isAdminActive(component) && dpm.hasGrantedPolicy(component, DeviceAdminInfo.USES_POLICY_FORCE_LOCK)
}.getOrDefault(false)

/**
 * Re-runs the device-admin prompt so Android grants policies added since activation (force-lock).
 * No deactivation is needed; the system shows its admin dialog again.
 */
fun Context.requestForceLockRegrantIntent(): Intent = requestDeviceAdminIntent().apply {
    putExtra(
        DevicePolicyManager.EXTRA_ADD_EXPLANATION,
        "Lets esc lock the screen when someone tries to switch its uninstall lock off."
    )
}

/** USB debugging is on. */
fun Context.isAdbEnabled(): Boolean {
    // Android 17 reports adb_enabled as 0 to apps even while USB debugging is on, so the adb
    // daemon's own state counts too.
    if (runCatching { Settings.Global.getInt(contentResolver, Settings.Global.ADB_ENABLED, 0) }.getOrNull() == 1) return true
    if (runCatching { systemProperty("init.svc.adbd") }.getOrNull() == "running") return true
    return runCatching { systemProperty("sys.usb.config") }.getOrNull()?.contains("adb") == true
}

/** Reads a system property through `getprop`, which apps may run. Empty when unset or unreadable. */
internal fun systemProperty(name: String): String =
    ProcessBuilder("getprop", name).redirectErrorStream(true).start().let { p ->
        p.inputStream.bufferedReader().use { it.readText().trim() }.also { p.waitFor() }
    }

/** Wireless debugging is on (Android 11+). */
fun Context.isAdbWifiEnabled(): Boolean =
    Build.VERSION.SDK_INT >= 30 &&
        runCatching { Settings.Global.getInt(contentResolver, "adb_wifi_enabled", 0) == 1 }.getOrDefault(false)

/** esc may post notifications: the app-level switch is on and, on Android 13+, the permission is granted. */
fun Context.isNotificationPermissionGranted(): Boolean {
    val granted = Build.VERSION.SDK_INT < 33 ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val enabled = runCatching { getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() }.getOrNull() ?: true
    return granted && enabled
}

/**
 * Any VPN is up, not only one that carries esc's own traffic: a split-tunnel VPN can route Chrome
 * alone and leave esc on Wi-Fi, so esc's default network says nothing about it.
 */
@Suppress("DEPRECATION") // allNetworks: still the simplest way to see networks that don't apply to esc.
fun Context.isVpnActive(): Boolean = runCatching {
    val cm = getSystemService(ConnectivityManager::class.java) ?: return false
    if (cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) return true
    cm.allNetworks.any { n -> cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
}.getOrDefault(false)

/**
 * An HTTP proxy is set: a Wi-Fi network's manual or auto-config proxy, or the global one. A proxy
 * looks names up itself, so the Private DNS filter never sees them.
 */
@Suppress("DEPRECATION")
fun Context.isProxyActive(): Boolean = runCatching {
    val global = listOf("http_proxy", "global_http_proxy_host", "global_proxy_pac_url").any { key ->
        val raw = runCatching { Settings.Global.getString(contentResolver, key) }.getOrNull()
        if (key == "http_proxy") NetworkRules.isGlobalProxySetting(raw) else !raw.isNullOrBlank()
    }
    if (global) return true
    val cm = getSystemService(ConnectivityManager::class.java) ?: return false
    val proxies = listOfNotNull(cm.defaultProxy) + cm.allNetworks.mapNotNull { cm.getLinkProperties(it)?.httpProxy }
    proxies.any { p ->
        val pac = p.pacFileUrl?.takeIf { it != Uri.EMPTY }?.toString()
        NetworkRules.isProxySet(p.host, pac)
    }
}.getOrDefault(false)

/** esc's "Protection alerts" channel can still make a sound and show (not switched off by the user). */
fun Context.isAlertsChannelOn(): Boolean = runCatching {
    val nm = getSystemService(NotificationManager::class.java) ?: return true
    val channel = nm.getNotificationChannel(EscNotifications.CHANNEL_ALERTS) ?: return true
    channel.importance != NotificationManager.IMPORTANCE_NONE
}.getOrDefault(true)

/** The Private DNS hostname in use, or null when it's off or automatic. */
fun Context.privateDnsHost(): String? = LockdownController.currentPrivateDnsHost(this)?.trim()?.trimEnd('.')?.takeIf { it.isNotEmpty() }

/** The Private DNS hostname in use is [host] (case and trailing dot ignored). */
fun Context.isPrivateDnsHost(host: String): Boolean =
    privateDnsHost()?.equals(host.trim().trimEnd('.'), ignoreCase = true) == true

/**
 * esc is exempt from app hibernation / permission auto-revoke (Android 11+). Null when the
 * platform has no such feature. An active device admin is always exempt: Android greys out
 * "Manage app if unused" for it, while `isAutoRevokeWhitelisted` still reads false.
 */
/** The store Android records as esc's installer. Banking apps only trust accessibility services from it. */
const val TRUSTED_INSTALLER = "com.android.vending"

/**
 * esc is on record as installed by Google Play ([TRUSTED_INSTALLER]). Some banking apps (InstaPay,
 * for one) close themselves at start while an accessibility service from any other source is on.
 * Only `adb install -i com.android.vending` sets this for a sideloaded app; esc's own updater
 * resets it to esc. Null when it can't be read.
 */
fun Context.isStoreInstalled(): Boolean? = runCatching {
    val installer = if (Build.VERSION.SDK_INT >= 30) packageManager.getInstallSourceInfo(packageName).installingPackageName
    else @Suppress("DEPRECATION") packageManager.getInstallerPackageName(packageName)
    installer == TRUSTED_INSTALLER
}.getOrNull()

fun Context.isHibernationExempt(): Boolean? =
    if (Build.VERSION.SDK_INT < 30) null
    else if (isDeviceAdminActive()) true
    else runCatching { packageManager.isAutoRevokeWhitelisted }.getOrNull()

/**
 * An accessibility shortcut (volume keys or the on-screen button) can toggle esc's guard. Null
 * when the settings can't be read on this phone.
 */
fun Context.isGuardOnAccessibilityShortcut(): Boolean? {
    val component = ComponentName(this, EscAccessibilityService::class.java)
    val names = setOf(component.flattenToString(), component.flattenToShortString())
    var readable = false
    val hit = listOf("accessibility_shortcut_target_service", "accessibility_button_targets").any { key ->
        val value = runCatching { Settings.Secure.getString(contentResolver, key) }.getOrNull() ?: return@any false
        readable = true
        value.split(':').any { entry -> names.any { it.equals(entry.trim(), ignoreCase = true) } }
    }
    return if (hit) true else if (readable) false else null
}

/** Profiles besides the main one (work profile, private space, clone profiles). */
fun Context.extraProfileCount(): Int =
    runCatching { (getSystemService(UserManager::class.java)?.userProfiles?.size ?: 1) - 1 }.getOrDefault(0).coerceAtLeast(0)

private fun Context.startSettings(vararg intents: Intent): Boolean {
    for (intent in intents) {
        val ok = runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (ok) return true
    }
    return false
}

/** esc's notification settings (falls back to App info). */
fun Context.openNotificationSettings(): Boolean = startSettings(
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
)

/** The "Pause app activity if unused" switch for esc (Android 11+; falls back to App info). */
fun Context.openAutoRevokeSettings(): Boolean = startSettings(
    *listOfNotNull(
        if (Build.VERSION.SDK_INT >= 30) Intent(Intent.ACTION_AUTO_REVOKE_PERMISSIONS, Uri.parse("package:$packageName")) else null,
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
    ).toTypedArray()
)

/** Screen lock setup (falls back to Security settings). */
fun Context.openScreenLockSettings(): Boolean = startSettings(
    Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD),
    Intent(Settings.ACTION_SECURITY_SETTINGS)
)

/** Where Private DNS lives: Network settings (there is no public deep link to the page itself). */
fun Context.openPrivateDnsSettings(): Boolean = startSettings(
    Intent("android.settings.PRIVATE_DNS_SETTINGS"),
    Intent(Settings.ACTION_WIRELESS_SETTINGS),
    Intent(Settings.ACTION_SETTINGS)
)

/** Developer options, to switch USB / wireless debugging off. */
fun Context.openDeveloperSettings(): Boolean = startSettings(
    Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
    Intent(Settings.ACTION_SETTINGS)
)

/** VPN settings, to switch a VPN off. */
fun Context.openVpnSettings(): Boolean = startSettings(
    Intent(Settings.ACTION_VPN_SETTINGS),
    Intent(Settings.ACTION_WIRELESS_SETTINGS)
)
