package app.esc.hell.lock

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.util.Log
import androidx.annotation.WorkerThread
import app.esc.link.LockProtocol
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * Full lockdown, as device owner: user restrictions that close the loopholes, automatic time,
 * the forced family DNS, Chrome policies, hidden browsers, and esc and esc lock kept installed and
 * running. Without device owner every call is a no-op.
 *
 * esc decides what to apply (the DNS host, which packages to hide, Chrome's policy); esc lock only
 * carries it out. Work is queued on one background thread, so provider calls return at once.
 */
internal object LockPolicy {
    private const val TAG = "EscLockdown"
    private const val CHROME = "com.android.chrome"
    private const val REMOVE_TIMEOUT_S = 20L

    private val io: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "esc-lockdown").apply { isDaemon = true }
    }

    private val dns: PrivateDnsEnforcer? = if (supportsForcedPrivateDns) PrivateDnsEnforcer(io) else null

    /** The last forced-DNS attempt in this process, or null. */
    val lastDnsResult: DnsApplyResult? get() = dns?.lastResult

    /** esc and esc lock: kept installed and un-stoppable under full lockdown. */
    private val PROTECTED = listOf(LockProtocol.ESC_PACKAGE, LockProtocol.LOCK_PACKAGE)

    @Suppress("DEPRECATION") // DISALLOW_ADD_MANAGED_PROFILE: still enforced on the versions esc supports.
    private fun restrictions(): List<String> = buildList {
        add(UserManager.DISALLOW_SAFE_BOOT)
        add(UserManager.DISALLOW_FACTORY_RESET)
        add(UserManager.DISALLOW_NETWORK_RESET)
        add(UserManager.DISALLOW_ADD_USER)
        add(UserManager.DISALLOW_ADD_MANAGED_PROFILE)
        add(UserManager.DISALLOW_CONFIG_VPN)
        add(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES)
        // With automatic time required (below) this pins the clock the 7-day wait is measured on.
        add(UserManager.DISALLOW_CONFIG_DATE_TIME)
        if (Build.VERSION.SDK_INT >= 28) {
            add(UserManager.DISALLOW_USER_SWITCH)
            // The guard reads system pages in the phone's language; keep it on one it has words for.
            add(UserManager.DISALLOW_CONFIG_LOCALE)
        }
        if (Build.VERSION.SDK_INT >= 29) {
            add(UserManager.DISALLOW_CONFIG_PRIVATE_DNS)
            add(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY)
        }
        if (Build.VERSION.SDK_INT >= 35) add("no_add_private_profile") // DISALLOW_ADD_PRIVATE_PROFILE
        // Debug builds keep adb so esc can still be developed / tested on the device.
        if (BuildConfig.HARDEN_ADB) add(UserManager.DISALLOW_DEBUGGING_FEATURES)
    }

    private fun dpm(context: Context): DevicePolicyManager? = context.getSystemService(DevicePolicyManager::class.java)

    fun isDeviceOwner(context: Context): Boolean =
        runCatching { dpm(context)?.isDeviceOwnerApp(context.packageName) == true }.getOrDefault(false)

    fun isAdminActive(context: Context): Boolean =
        runCatching { dpm(context)?.isAdminActive(LockAdminReceiver.component(context)) == true }.getOrDefault(false)

    fun hasForceLock(context: Context): Boolean = runCatching {
        val dpm = dpm(context) ?: return false
        val admin = LockAdminReceiver.component(context)
        dpm.isAdminActive(admin) && dpm.hasGrantedPolicy(admin, android.app.admin.DeviceAdminInfo.USES_POLICY_FORCE_LOCK)
    }.getOrDefault(false)

    /** Queues full lockdown with [host], exactly [hide] hidden and [chromePolicy]. */
    fun apply(context: Context, host: String?, hide: Set<String>, chromePolicy: Bundle?) {
        val app = context.applicationContext
        enqueue("apply") { applyNow(app, host, hide, chromePolicy ?: Bundle()) }
    }

    fun release(context: Context) {
        val app = context.applicationContext
        enqueue("release") { releaseNow(app) }
    }

    /** Lifts every policy and gives up device owner. Waits for queued work; call off the main thread. */
    @WorkerThread
    fun removeDeviceOwner(context: Context): Boolean {
        if (!isDeviceOwner(context)) return true
        val app = context.applicationContext
        return runCatching {
            io.submit(Callable {
                releaseNow(app)
                @Suppress("DEPRECATION")
                dpm(app)?.clearDeviceOwnerApp(app.packageName)
                !isDeviceOwner(app)
            }).get(REMOVE_TIMEOUT_S, TimeUnit.SECONDS)
        }.onFailure { Log.w(TAG, "removeDeviceOwner", it) }.getOrDefault(false)
    }

    /** Deactivates the plain device admin (not while device owner). */
    fun removeAdmin(context: Context): Boolean = runCatching {
        if (isDeviceOwner(context)) return false
        val dpm = dpm(context) ?: return false
        val admin = LockAdminReceiver.component(context)
        if (dpm.isAdminActive(admin)) dpm.removeActiveAdmin(admin)
        true
    }.getOrDefault(false)

    private fun enqueue(what: String, block: () -> Unit) {
        runCatching { io.execute { runCatching(block).onFailure { Log.w(TAG, what, it) } } }
            .onFailure { Log.w(TAG, "queue $what", it) }
    }

    @WorkerThread
    private fun applyNow(app: Context, host: String?, hide: Set<String>, chromePolicy: Bundle) {
        if (!isDeviceOwner(app)) return
        val dpm = dpm(app) ?: return
        val admin = LockAdminReceiver.component(app)

        requireAutoTime(dpm, admin, required = true)
        restrictions().forEach { r ->
            runCatching { dpm.addUserRestriction(admin, r) }.onFailure { Log.w(TAG, "restriction $r", it) }
        }
        PROTECTED.forEach { p -> runCatching { dpm.setUninstallBlocked(admin, p, true) }.onFailure { Log.w(TAG, "uninstall block $p", it) } }
        if (Build.VERSION.SDK_INT >= 30) runCatching { dpm.setUserControlDisabledPackages(admin, PROTECTED) }
        runCatching { dpm.setApplicationRestrictions(admin, CHROME, chromePolicy) }
        setHidden(app, dpm, admin, hide - PROTECTED.toSet())
        if (Build.VERSION.SDK_INT >= 29 && host != null) dns?.enforce(app, dpm, admin, host)
    }

    @WorkerThread
    private fun releaseNow(app: Context) {
        if (!isDeviceOwner(app)) return
        val dpm = dpm(app) ?: return
        val admin = LockAdminReceiver.component(app)

        (restrictions() + UserManager.DISALLOW_DEBUGGING_FEATURES).distinct().forEach { r ->
            runCatching { dpm.clearUserRestriction(admin, r) }
        }
        requireAutoTime(dpm, admin, required = false)
        PROTECTED.forEach { p -> runCatching { dpm.setUninstallBlocked(admin, p, false) } }
        if (Build.VERSION.SDK_INT >= 30) runCatching { dpm.setUserControlDisabledPackages(admin, emptyList()) }
        runCatching { dpm.setApplicationRestrictions(admin, CHROME, Bundle()) }
        setHidden(app, dpm, admin, emptySet())
        if (Build.VERSION.SDK_INT >= 29) dns?.release(app, dpm, admin)
    }

    /** Makes exactly [want] hidden among the packages esc lock hides: hides new ones, shows the rest again. */
    private fun setHidden(app: Context, dpm: DevicePolicyManager, admin: ComponentName, want: Set<String>) {
        val state = LockState(app)
        val before = state.hiddenPackages
        (before - want).forEach { p -> runCatching { dpm.setApplicationHidden(admin, p, false) } }
        val nowHidden = want.filter { p ->
            p in before || runCatching { dpm.setApplicationHidden(admin, p, true) }.getOrDefault(false)
        }.toSet()
        state.hiddenPackages = nowHidden
    }

    /**
     * Automatic (network) time. On Android 11+ it is switched on and DISALLOW_CONFIG_DATE_TIME keeps
     * it on; releasing leaves it on but lets the user change it again. Older versions use the
     * "auto time required" policy, which is lifted on release.
     */
    private fun requireAutoTime(dpm: DevicePolicyManager, admin: ComponentName, required: Boolean) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 30) {
                if (required) dpm.setAutoTimeEnabled(admin, true)
            } else {
                @Suppress("DEPRECATION")
                dpm.setAutoTimeRequired(admin, required)
            }
        }.onFailure { Log.w(TAG, "auto time", it) }
    }
}
