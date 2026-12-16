package app.esc.hell.core.policy

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.annotation.WorkerThread
import app.esc.hell.BuildConfig
import app.esc.hell.core.link.LockLink
import app.esc.hell.core.link.LockStatus
import app.esc.hell.data.EscStorage
import app.esc.hell.domain.ContentFilter
import app.esc.hell.model.DnsFilter
import app.esc.link.LockProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors


/** What happened the last time esc lock, as device owner, set the forced Private DNS host. */
enum class DnsApplyStatus {
    /** The host is set and Android accepted it. */
    APPLIED,

    /** Android refused it because the host couldn't be reached (offline, airplane mode, captive portal). Retried when the network comes back. */
    WAITING_FOR_NETWORK,

    /** Android refused it for another reason. Retried with a backoff. */
    FAILED
}

data class DnsApplyResult(val host: String, val status: DnsApplyStatus, val atMs: Long) {
    val applied: Boolean get() = status == DnsApplyStatus.APPLIED
}

/**
 * Full lockdown, decided here and carried out by esc lock, the separate app that is the device
 * owner (see LockProtocol for why it is separate): user restrictions that close the loopholes,
 * automatic time, the forced family DNS, Chrome policies and hiding every other browser. Without
 * device owner esc lock only records whether protection is on.
 *
 * Also holds the browser and app-store lists the guard uses.
 *
 * [apply] and [release] only queue work: calls into esc lock run in order on one background
 * thread, so callers on the main thread (receivers, the guard, the UI) never block on them.
 */
object LockdownController {
    private const val TAG = "EscLockdown"
    const val CHROME = "com.android.chrome"

    /**
     * Full lockdown switches USB debugging off. True for release builds (esc lock is built with the
     * same build type); debug builds keep it so esc can still be developed on the phone.
     */
    val blocksDebugging: Boolean get() = BuildConfig.HARDEN_ADB

    /** Reinstalls esc on record as a Play Store install, which banking apps accept (see `isStoreInstalled`). */
    const val STORE_INSTALL_COMMAND = "adb install -r -i com.android.vending app-release.apk"

    /** [STORE_INSTALL_COMMAND] laid out for the screen. */
    const val STORE_INSTALL_COMMAND_DISPLAY = "adb install -r\n-i com.android.vending\napp-release.apk"

    /** adb command shown to the user to make esc lock the device owner. */
    const val SET_OWNER_COMMAND = "adb shell dpm set-device-owner app.esc.hell.lock/.LockAdminReceiver"

    /**
     * [SET_OWNER_COMMAND] laid out for the screen: broken at the space and after the "/" so the
     * class name never wraps mid-word. Copy buttons copy [SET_OWNER_COMMAND], never this.
     */
    const val SET_OWNER_COMMAND_DISPLAY = "adb shell dpm set-device-owner\napp.esc.hell.lock/\n.LockAdminReceiver"

    private val io: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "esc-lockdown").apply { isDaemon = true }
    }

    private val _lastDnsApplyResult = MutableStateFlow<DnsApplyResult?>(null)

    /**
     * The last forced Private DNS attempt esc lock reported: null before the first attempt (or
     * without device owner / protection off), otherwise applied, waiting for the network, or
     * failed. esc lock retries failed attempts by itself.
     */
    val lastDnsApplyResult: StateFlow<DnsApplyResult?> = _lastDnsApplyResult.asStateFlow()

    fun isDeviceOwner(context: Context): Boolean = LockLink.isDeviceOwner(context)

    /** Queues the full lockdown (or a re-apply of it), and tells esc lock protection is on. Safe to call repeatedly. */
    fun apply(context: Context, filter: DnsFilter, blockAllBrowsers: Boolean = false) {
        val app = context.applicationContext
        val host = filter.hostname
        enqueue("apply") {
            val status = if (LockLink.isDeviceOwner(app)) {
                LockLink.apply(app, host, browsersToHide(app, includeChrome = blockAllBrowsers), chromePolicy())
            } else {
                LockLink.setProtection(app, true)
            }
            remember(app, status)
        }
    }

    /** Queues undoing [apply], and tells esc lock protection is off. Device owner itself stays. */
    fun release(context: Context) {
        val app = context.applicationContext
        enqueue("release") { remember(app, LockLink.release(app)) }
    }

    /** Asks esc lock how it stands (off the main thread), and keeps the hidden list and DNS result. */
    @WorkerThread
    fun refreshStatus(context: Context): LockStatus? = LockLink.status(context.applicationContext).also { remember(context.applicationContext, it) }

    /**
     * Gives up device owner (only offered while protection is off), after lifting every policy.
     * esc lock can then be removed. Blocks: call it off the main thread.
     */
    @WorkerThread
    fun removeDeviceOwner(context: Context): Boolean = LockLink.removeDeviceOwner(context.applicationContext)

    private fun remember(app: Context, status: LockStatus?) {
        status ?: return
        EscStorage(app).setHiddenPackages(status.hidden)
        _lastDnsApplyResult.value = status.dnsHost?.let { host ->
            val s = runCatching { DnsApplyStatus.valueOf(status.dnsStatus.orEmpty()) }.getOrNull() ?: return@let null
            DnsApplyResult(host, s, status.dnsAtMs)
        }
    }

    private fun enqueue(what: String, block: () -> Unit) {
        runCatching {
            io.execute { runCatching(block).onFailure { Log.w(TAG, what, it) } }
        }.onFailure { Log.w(TAG, "queue $what", it) }
    }

    /**
     * Every installed browser except Chrome (Chrome too when [includeChrome]), plus the ones
     * already hidden (hidden apps drop out of package queries). Chrome is only hidden on Android
     * 10+, where it no longer provides the system WebView other apps render pages with.
     */
    @WorkerThread
    fun browsersToHide(context: Context, includeChrome: Boolean = false): Set<String> {
        val installed = runCatching {
            context.packageManager.getInstalledApplications(0).map { it.packageName }.toSet()
        }.getOrDefault(emptySet())
        val keepChrome = !includeChrome || Build.VERSION.SDK_INT < 29
        val found = (findBrowserPackages(context) + installed.filter { it in KNOWN_BROWSERS } + CHROME).filter { it in installed }
        val own = setOf(context.packageName, LockProtocol.LOCK_PACKAGE)
        return (found + EscStorage(context).getHiddenPackages()).toSet() - own - (if (keepChrome) setOf(CHROME) else emptySet())
    }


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

    /**
     * Gemini's screens inside the Google app: the Gemini app (com.google.android.apps.bard) is only
     * a shell that opens these. "robin" is Gemini's own screens; "deeplinks" is the hand-off the shell opens first.
     */
    private const val GEMINI_SCREEN_PREFIX = "com.google.android.apps.search.assistant.surfaces.voice."
    private val GEMINI_SCREEN_PARTS = listOf("robin.", "deeplinks.")

    /**
     * A view only Gemini's screens have. Some of them (the overlay opened by holding the power
     * button over Google search) report no activity name, so what's on screen decides too.
     */
    const val GEMINI_FRAME_ID = "$GOOGLE_APP:id/assistant_robin_content_frame"

    /** True when [activity] (a Google app activity class name) is one of Gemini's screens. */
    fun isGeminiScreen(activity: String?): Boolean =
        activity != null && GEMINI_SCREEN_PARTS.any { activity.startsWith(GEMINI_SCREEN_PREFIX + it) }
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

    /**
     * True for any browser other than Chrome (by link query result, known list or package name), or a hidden-space app.
     * [googleScreen] is the Google app's current activity, when known: its Gemini screens stay open.
     */
    fun isOtherBrowser(
        pkg: String,
        linkBrowsers: Set<String>,
        ownPackage: String,
        includeChrome: Boolean = false,
        googleScreen: String? = null
    ): Boolean {
        if (pkg == ownPackage) return false
        // With no browser allowed, the Google app goes too: its search results open pages inside it.
        // Gemini runs inside the Google app as well; it's a chat app like any other, so it stays.
        if (pkg == GOOGLE_APP) return includeChrome && !isGeminiScreen(googleScreen)
        if (pkg == CHROME) return includeChrome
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

    fun chromePolicy(): Bundle = Bundle().apply {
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
