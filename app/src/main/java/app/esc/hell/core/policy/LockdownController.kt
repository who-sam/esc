package app.esc.hell.core.policy

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import androidx.annotation.WorkerThread
import app.esc.hell.BuildConfig
import app.esc.hell.core.receiver.EscDeviceAdminReceiver
import app.esc.hell.data.EscStorage
import app.esc.hell.domain.ContentFilter
import app.esc.hell.model.DnsFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * Everything that needs esc to be the device owner (set once over adb):
 * user restrictions that close the loopholes, required automatic time, the forced family DNS,
 * Chrome policies and hiding every other browser. Without device owner every call here is a
 * no-op and the accessibility guard does the best it can.
 *
 * [apply] and [release] only queue work: every policy call runs in order on one background
 * thread, so callers on the main thread (receivers, the guard, the UI) never block on binder
 * calls, package scans or the Private DNS host check.
 */
object LockdownController {
    private const val TAG = "EscLockdown"
    const val CHROME = "com.android.chrome"

    /**
     * Full lockdown switches USB debugging off. True for release builds; debug builds keep it so
     * esc can still be developed on the phone. Copy that promises debugging is off checks this.
     */
    val blocksDebugging: Boolean get() = BuildConfig.HARDEN_ADB

    /** adb command shown to the user to make esc the device owner. */
    /** Reinstalls esc on record as a Play Store install, which banking apps accept (see `isStoreInstalled`). */
    const val STORE_INSTALL_COMMAND = "adb install -r -i com.android.vending app-release.apk"

    /** [STORE_INSTALL_COMMAND] laid out for the screen. */
    const val STORE_INSTALL_COMMAND_DISPLAY = "adb install -r\n-i com.android.vending\napp-release.apk"

    const val SET_OWNER_COMMAND = "adb shell dpm set-device-owner app.esc.hell/.core.receiver.EscDeviceAdminReceiver"

    /**
     * [SET_OWNER_COMMAND] laid out for the screen: broken at the space and after the "/" so the
     * class name never wraps mid-word. Copy buttons copy [SET_OWNER_COMMAND], never this.
     */
    const val SET_OWNER_COMMAND_DISPLAY = "adb shell dpm set-device-owner\napp.esc.hell/\n.core.receiver.EscDeviceAdminReceiver"

    private val io: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "esc-lockdown").apply { isDaemon = true }
    }

    private val dns: PrivateDnsEnforcer? = if (supportsForcedPrivateDns) PrivateDnsEnforcer(io) else null

    private val noDnsResult = MutableStateFlow<DnsApplyResult?>(null).asStateFlow()

    /**
     * The last forced Private DNS attempt in this process, for the health row: null before the
     * first attempt (or when esc isn't the device owner / protection is off), otherwise applied,
     * waiting for the network, or failed. Failed attempts are retried automatically.
     */
    val lastDnsApplyResult: StateFlow<DnsApplyResult?> get() = dns?.lastResult ?: noDnsResult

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
        if (blocksDebugging) add(UserManager.DISALLOW_DEBUGGING_FEATURES)
    }

    fun admin(context: Context) = ComponentName(context, EscDeviceAdminReceiver::class.java)

    private fun dpm(context: Context): DevicePolicyManager? = context.getSystemService(DevicePolicyManager::class.java)

    fun isDeviceOwner(context: Context): Boolean = try {
        dpm(context)?.isDeviceOwnerApp(context.packageName) == true
    } catch (_: Exception) {
        false
    }

    /** Queues the full lockdown (or a re-apply of it). Safe to call repeatedly, from any thread. */
    fun apply(context: Context, filter: DnsFilter, blockAllBrowsers: Boolean = false) {
        val app = context.applicationContext
        val host = filter.hostname
        enqueue("apply") { applyNow(app, host, blockAllBrowsers) }
    }

    /** Queues undoing [apply]. Device owner itself stays until [removeDeviceOwner]. */
    fun release(context: Context) {
        val app = context.applicationContext
        enqueue("release") { releaseNow(app) }
    }

    /**
     * Gives up device owner (only offered while protection is off), after lifting every policy.
     * esc can then be uninstalled. Waits for queued lockdown work, so call it off the main thread
     * (or use [removeDeviceOwnerAsync]).
     */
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

    /** [removeDeviceOwner] without blocking the caller's thread. */
    suspend fun removeDeviceOwnerAsync(context: Context): Boolean =
        withContext(Dispatchers.IO) { removeDeviceOwner(context) }

    private fun enqueue(what: String, block: () -> Unit) {
        runCatching {
            io.execute { runCatching(block).onFailure { Log.w(TAG, what, it) } }
        }.onFailure { Log.w(TAG, "queue $what", it) }
    }

    @WorkerThread
    private fun applyNow(app: Context, host: String, blockAllBrowsers: Boolean) {
        if (!isDeviceOwner(app)) return
        val dpm = dpm(app) ?: return
        val admin = admin(app)
        val pkg = app.packageName

        requireAutoTime(dpm, admin, required = true)
        restrictions().forEach { r ->
            runCatching { dpm.addUserRestriction(admin, r) }.onFailure { Log.w(TAG, "restriction $r", it) }
        }
        runCatching { dpm.setUninstallBlocked(admin, pkg, true) }
        if (Build.VERSION.SDK_INT >= 30) {
            runCatching { dpm.setUserControlDisabledPackages(admin, listOf(pkg)) }
        }
        runCatching { dpm.setApplicationRestrictions(admin, CHROME, chromePolicy()) }
        hideOtherBrowsers(app, includeChrome = blockAllBrowsers)
        if (Build.VERSION.SDK_INT >= 29) dns?.enforce(app, dpm, admin, host)
    }

    @WorkerThread
    private fun releaseNow(app: Context) {
        if (!isDeviceOwner(app)) return
        val dpm = dpm(app) ?: return
        val admin = admin(app)
        val pkg = app.packageName

        (restrictions() + UserManager.DISALLOW_DEBUGGING_FEATURES).distinct().forEach { r ->
            runCatching { dpm.clearUserRestriction(admin, r) }
        }
        requireAutoTime(dpm, admin, required = false)
        runCatching { dpm.setUninstallBlocked(admin, pkg, false) }
        if (Build.VERSION.SDK_INT >= 30) runCatching { dpm.setUserControlDisabledPackages(admin, emptyList()) }
        runCatching { dpm.setApplicationRestrictions(admin, CHROME, Bundle()) }

        val storage = EscStorage(app)
        storage.getHiddenPackages().forEach { p -> runCatching { dpm.setApplicationHidden(admin, p, false) } }
        storage.setHiddenPackages(emptySet())

        if (Build.VERSION.SDK_INT >= 29) dns?.release(app, dpm, admin)
    }

    /**
     * Automatic (network) time. On Android 11+ it is switched on and [UserManager.DISALLOW_CONFIG_DATE_TIME]
     * keeps it on; releasing leaves it on but lets the user change it again. Older versions use
     * the "auto time required" policy, which is lifted on release.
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

    /**
     * Hides every installed browser except Chrome (Chrome too when [includeChrome]) and un-hides
     * Chrome again when it is no longer included. Returns the packages hidden this time. Chrome is
     * only hidden on Android 10+, where it no longer provides the system WebView that other apps
     * render pages with. Scans packages, so it runs off the main thread ([apply] queues it).
     */
    @WorkerThread
    fun hideOtherBrowsers(context: Context, includeChrome: Boolean = false): Set<String> {
        if (!isDeviceOwner(context)) return emptySet()
        val dpm = dpm(context) ?: return emptySet()
        val admin = admin(context)
        val storage = EscStorage(context)
        val installed = runCatching {
            context.packageManager.getInstalledApplications(0).map { it.packageName }
        }.getOrDefault(emptyList())
        val keepChrome = !includeChrome || Build.VERSION.SDK_INT < 29
        var hidden = storage.getHiddenPackages()
        if (keepChrome && CHROME in hidden) {
            runCatching { dpm.setApplicationHidden(admin, CHROME, false) }
            hidden = hidden - CHROME
            storage.setHiddenPackages(hidden)
        }
        val browsers = (findBrowserPackages(context) + installed.filter { it in KNOWN_BROWSERS } + CHROME)
            .filter { it in installed } - context.packageName - (if (keepChrome) setOf(CHROME) else emptySet())
        val newlyHidden = browsers.filter { p -> runCatching { dpm.setApplicationHidden(admin, p, true) }.getOrDefault(false) }.toSet()
        if (newlyHidden.isNotEmpty()) storage.setHiddenPackages(hidden + newlyHidden)
        return newlyHidden
    }

    private const val REMOVE_TIMEOUT_S = 20L

    /**
     * Browsers by package name. Catches browsers the link query can't see: ones installed inside
     * Android's private space or a work profile, and ones that don't register for web links.
     */
    val KNOWN_BROWSERS = setOf(
        "com.chrome.beta", "com.chrome.dev", "com.chrome.canary", "org.chromium.chrome",
        "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus", "org.mozilla.klar",
        "org.mozilla.fennec_fdroid", "org.mozilla.rocket", "io.github.forkmaintainers.iceraven",
        "com.opera.browser", "com.opera.mini.native", "com.opera.gx", "com.opera.browser.beta", "com.opera.touch",
        "com.brave.browser", "com.brave.browser_beta", "com.brave.browser_nightly",
        "com.microsoft.emmx", "com.microsoft.bing", "com.duckduckgo.mobile.android",
        "com.vivaldi.browser", "com.kiwibrowser.browser", "com.sec.android.app.sbrowser", "com.sec.android.app.sbrowser.beta",
        "com.UCMobile.intl", "com.uc.browser.en", "com.yandex.browser", "ru.yandex.searchplugin",
        "com.mi.globalbrowser", "com.android.browser", "com.heytap.browser", "com.coloros.browser", "com.huawei.browser",
        "com.ecosia.android", "org.torproject.torbrowser", "info.guardianproject.orfox", "com.cloudmosa.puffinFree",
        "mark.via.gp", "mark.via", "com.mycompany.app.soulbrowser", "com.stoutner.privacybrowser.standard",
        "us.spotco.fennec_dos", "com.aloha.browser", "com.cake.browser", "com.qwant.liberty", "com.startpage.app",
        "acr.browser.lightning", "acr.browser.barebones", "com.jio.web", "com.transsion.phoenix", "com.sec.android.app.sbrowserlite",
        "app.vanadium.browser", "org.bromite.bromite", "org.cromite.cromite", "com.naver.whale", "com.tencent.mtt",
        "com.quark.browser", "com.baidu.browser.inter", "com.ghostery.android.ghostery", "com.arc.browser"
    )

    private val BROWSER_NAME_HINTS = listOf("browser", "firefox", "fennec", "chromium", "torbrowser")

    // "File browser", "photo browser" etc. are not web browsers.
    private val NOT_WEB_HINTS = listOf("file", "explorer", "photo", "music", "media", "gallery", "document", "manager")

    const val GOOGLE_APP = "com.google.android.googlequicksearchbox"
    const val PLAY_STORE = "com.android.vending"

    /** App stores, closed when the user chooses to block them (Google Play first). */
    val APP_STORES = setOf(
        PLAY_STORE, "com.sec.android.app.samsungapps", "com.huawei.appmarket", "com.xiaomi.mipicks",
        "com.xiaomi.market", "com.xiaomi.discover", "com.heytap.market", "com.oppo.market", "com.bbk.appstore",
        "com.vivo.appstore", "com.transsnet.store", "com.amazon.venezia", "org.fdroid.fdroid", "org.fdroid.basic",
        "com.aurora.store", "com.looker.droidify", "com.machiav3lli.fdroid", "dev.imranr.obtainium",
        "com.apkpure.aegon", "com.uptodown", "com.farsitel.bazaar", "ir.mservices.market", "ru.vk.store",
        "com.qooapp.qoohelper", "com.taptap.global", "com.apkmirror.helper.prod"
    )

    fun isAppStore(pkg: String): Boolean = pkg in APP_STORES

    /** Hidden-profile launchers (a second phone inside the phone, where a browser could hide). */
    val HIDDEN_SPACE_APPS = setOf(
        "com.samsung.knox.securefolder",   // Samsung Secure Folder
        "com.miui.securityadd",            // Xiaomi Second space
        "com.huawei.privatespace", "com.hihonor.privatespace",
        "com.oplus.encryption", "com.coloros.encryption",
        "com.island.sandbox", "com.oasisfeng.island", "com.lbe.parallel.intl", "com.excelliance.multiaccounts",
        "com.parallel.space.lite", "com.ludashi.dualspace", "multiple.accounts.multi.space"
    )

    /** True for any browser other than Chrome (by link query result, known list or package name), or a hidden-space app. */
    fun isOtherBrowser(pkg: String, linkBrowsers: Set<String>, ownPackage: String, includeChrome: Boolean = false): Boolean {
        if (pkg == ownPackage) return false
        // With no browser allowed, the Google app goes too: its search results open pages inside it.
        if (pkg == CHROME || pkg == GOOGLE_APP) return includeChrome
        if (pkg in linkBrowsers || pkg in KNOWN_BROWSERS || pkg in HIDDEN_SPACE_APPS) return true
        val p = pkg.lowercase()
        return BROWSER_NAME_HINTS.any { p.contains(it) } &&
            NOT_WEB_HINTS.none { p.contains(it) } &&
            !p.startsWith("com.android.") && !p.startsWith("com.google.android.")
    }

    /** Apps that open arbitrary web links (i.e. browsers). */
    fun findBrowserPackages(context: Context): Set<String> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        val flags = PackageManager.MATCH_ALL
        val list = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, flags)
        }
        return list.mapNotNull { it.activityInfo?.packageName }.toSet()
    }

    private fun chromePolicy(): Bundle = Bundle().apply {
        putString("SafeSitesFilterBehavior", "1")        // Chrome's own SafeSites filter
        putBoolean("ForceGoogleSafeSearch", true)
        putString("ForceYouTubeRestrict", "1")           // Moderate restricted mode
        putString("IncognitoModeAvailability", "1")      // Incognito off
        putString("DnsOverHttpsMode", "off")             // Use the system (filtered) DNS
        putString("ProxyMode", "direct")                 // No proxy: it would look names up around the filter
        putString("URLBlocklist", JSONArray(ContentFilter.BLOCKED_DOMAINS).toString())
    }

    // --- DNS status (works with or without device owner) ---

    /** The Private DNS hostname currently in use, or null when it's off / automatic. */
    fun currentPrivateDnsHost(context: Context): String? {
        val fromSettings = runCatching {
            val mode = Settings.Global.getString(context.contentResolver, "private_dns_mode")
            if (mode == "hostname") Settings.Global.getString(context.contentResolver, "private_dns_specifier") else null
        }.getOrNull()
        if (!fromSettings.isNullOrBlank()) return fromSettings
        return runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val lp = cm?.getLinkProperties(cm.activeNetwork)
            if (Build.VERSION.SDK_INT >= 28) lp?.privateDnsServerName else null
        }.getOrNull()
    }

    fun isFamilyDnsActive(context: Context): Boolean = DnsFilter.isFilterHost(currentPrivateDnsHost(context))
}
