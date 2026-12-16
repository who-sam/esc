package app.esc.hell.service

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.WorkerThread
import app.esc.hell.core.platform.PhraseBookProvider
import app.esc.hell.core.platform.isDeviceLocked
import app.esc.hell.core.platform.isScreenInteractive
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.data.EscRepository
import app.esc.hell.domain.ContentFilter
import app.esc.hell.domain.GuardAction
import app.esc.hell.domain.GuardReason
import app.esc.hell.domain.GuardRepair
import app.esc.hell.domain.MultiWindowDetector
import app.esc.hell.domain.SocialMedia
import app.esc.hell.domain.TamperGuardDetector
import app.esc.hell.domain.TypedTextRules
import app.esc.hell.model.ProtectionState
import app.esc.hell.model.TamperKind
import java.util.EnumMap

/** What the evaluator needs from the service. Calls may come from the worker thread. */
internal interface GuardHost {
    val service: AccessibilityService
    /** Runs a global action on the main thread, after [delayMs]. */
    fun perform(action: GuardAction, delayMs: Long = 0L)
    fun notice(title: String, text: String, kind: OverlayAlertKind = OverlayAlertKind.NOTICE, pkg: String? = null, delayMs: Long = 0L)
    fun buzz(durationMs: Long)
    fun appLabel(pkg: String): String
    fun browserPackages(): Set<String>
    /** The Google app's last activity in front, or null when none was seen yet. */
    fun googleAppScreen(): String?
    /** The phone's default messages and phone apps: typing there is never checked. */
    fun personalPackages(): Set<String>
    fun reevaluateIn(delayMs: Long)
}

/**
 * The guard's rules, run on the worker thread. Every screen that must go is always closed (BACK /
 * HOME); only the notice, the vibration and the counters are debounced, per [Category], so one
 * block never leaves the next attempt open.
 */
@WorkerThread
internal class GuardEvaluator(
    private val host: GuardHost,
    private val repository: EscRepository,
    private val network: NetworkGuard
) {
    private enum class Category { SETTINGS, SYSTEM_DIALOG, STORE, SOCIAL, BROWSER, NETWORK, CHROME_PAGE, CONTENT }

    private val lastReported = EnumMap<Category, Long>(Category::class.java)
    private val lastActed = EnumMap<Category, Long>(Category::class.java)
    private val ownPackage = host.service.packageName
    private var contentBlockStreak = 0
    private var lastContentBlockUptime = 0L
    private var lastPageScanUptime = 0L
    private var lastChromeKey: String? = null
    private var lastChromeScanUptime = 0L
    /** When the Google app came to the front (uptime), or 0 while it isn't there. */
    private var googleUpSinceUptime = 0L

    /**
     * One pass over the screen.
     * @param systemUiDue System UI or the framework showed something just now (power menu, prompts).
     * @param chromeChanged Chrome changed window state since the last pass.
     * @return true when something on screen deserves the fast watchdog.
     */
    fun evaluate(systemUiDue: Boolean, chromeChanged: Boolean): Boolean {
        val ctx = host.service
        if (!repository.isProtectionActive()) return false
        network.poll()
        if (!ctx.isScreenInteractive()) return false
        val screen = GuardScreen.read(ctx)

        // The power menu works on the lock screen, so this runs before the locked check.
        if (systemUiDue && checkSystemDialogs(screen)) return true
        if (ctx.isDeviceLocked()) return systemUiDue

        val prot = repository.state.value.protection
        val now = repository.nowMs()
        val hot = isHot(screen.appPackages, prot, now)
        if (checkTamper(screen, prot, now)) return true
        if (checkApps(screen, prot, now)) return true
        if (checkChrome(screen, prot, chromeChanged)) return true
        checkInAppPages(screen, prot, now)
        return hot
    }

    private fun isHot(pkgs: Set<String>, prot: ProtectionState, now: Long): Boolean = pkgs.any { p ->
        TamperGuardDetector.isMonitoredPackage(p) || p == LockdownController.CHROME || p == LockdownController.GOOGLE_APP ||
            LockdownController.isOtherBrowser(p, host.browserPackages(), ownPackage) ||
            (prot.effectiveBlockAppStores(now) && LockdownController.isAppStore(p)) ||
            (prot.effectiveBlockSocialMedia(now) && SocialMedia.isApp(p, prot.socialKeptOpenNow(now)))
    }

    // --- 1. System UI / framework dialogs ---------------------------------------------------------

    private fun checkSystemDialogs(screen: GuardScreen): Boolean {
        val scans = screen.windowsOf(POWER_MENU_PACKAGES).map { it.scan(maxNodes = 120) }
        val texts = scans.flatMap { it.texts }
        val ids = scans.fold(emptyMap<String, String>()) { acc, s -> s.viewIds + acc }
        val code = TamperGuardDetector.evaluateSystemDialog(texts, PhraseBookProvider.current, ids) ?: return false
        val reason = GuardReason.fromCode(code) ?: return false
        // Always back out (the prompt must never stay up). The notice waits for the second BACK,
        // or that BACK would close it too.
        val acted = act(Category.SYSTEM_DIALOG, GuardAction.BACK)
        // The safe-mode prompt sits on the power menu: the second BACK closes the menu too.
        if (acted && reason == GuardReason.SAFE_MODE) host.perform(GuardAction.BACK, SECOND_BACK_DELAY_MS)
        if (shouldReport(Category.SYSTEM_DIALOG)) {
            report(reason)
            host.notice(reason.noticeTitle, reason.noticeText, delayMs = NOTICE_AFTER_BACK_MS)
            Log.i(TAG, "System dialog closed: $code")
        }
        return true
    }

    // --- 2. Guarded system pages ---------------------------------------------------------------

    private fun checkTamper(screen: GuardScreen, prot: ProtectionState, now: Long): Boolean {
        val monitored = screen.appPackages.filter { TamperGuardDetector.isMonitoredPackage(it) }
        if (monitored.isEmpty()) return false
        // esc's own pages without action buttons: its notification settings right after esc itself
        // opened them to switch notifications on, and "install unknown apps" (or notifications)
        // while a friend-approved loose window runs. A share sheet or any other settings button
        // doesn't count: that page can mute esc's alerts.
        val repairs = network.repairs().let { r ->
            if (repository.ownNotificationPageUntilMs > now || prot.hasLooseWindow(now)) r + GuardRepair.APP_NOTIFICATIONS else r
        }
        for (pkg in monitored) {
            val scan = screen.scanApp(pkg)
            val result = TamperGuardDetector.evaluateScreen(
                packageName = pkg,
                visibleTexts = scan.texts,
                viewIds = scan.viewIds,
                phrases = PhraseBookProvider.current,
                stale = PhraseBookProvider.isStale,
                ownPackageName = ownPackage,
                protectionActive = true,
                pageTitle = scan.pageTitle,
                blockInstalls = prot.effectiveBlockAppStores(now),
                repairs = repairs,
                selfUpdateAllowed = prot.isUpdateAllowed(now)
            )
            val reason = result.guardReason ?: continue
            val target = screen.appWindowsOf(pkg).firstNotNullOfOrNull { it.snapshot }
            act(Category.SETTINGS, MultiWindowDetector.actionFor(target, screen.snapshots, GuardAction.BACK_THEN_HOME))
            if (shouldReport(Category.SETTINGS)) {
                Log.i(TAG, "Guarded page closed: ${reason.code}")
                host.buzz(60L)
                report(reason)
                host.notice(reason.noticeTitle, reason.noticeText)
            }
            return true
        }
        return false
    }

    private fun report(reason: GuardReason) {
        repository.recordTamperBlocked()
        repository.recordTamperEvent(reason.kind, reason.label)
    }

    // --- 3. Closed apps: stores, social media, other browsers, Chrome while the network is unsafe ---

    private fun checkApps(screen: GuardScreen, prot: ProtectionState, now: Long): Boolean {
        val pkgs = screen.appPackages
        val panic = prot.isPanicActive(now)

        pkgs.firstOrNull { prot.effectiveBlockAppStores(now) && LockdownController.isAppStore(it) }?.let { store ->
            closeApp(Category.STORE, store, GuardNotices.offTitle(host.appLabel(store)), GuardNotices.storeText(panic && !prot.blockAppStores))
            return true
        }
        pkgs.firstOrNull { prot.effectiveBlockSocialMedia(now) && SocialMedia.isApp(it, prot.socialKeptOpenNow(now)) }?.let { social ->
            closeApp(Category.SOCIAL, social, GuardNotices.offTitle(host.appLabel(social)), GuardNotices.socialText(panic && !prot.blockSocialMedia))
            return true
        }
        val blockAll = prot.effectiveBlockAllBrowsers(now)
        val googleUp = LockdownController.GOOGLE_APP in pkgs
        val uptime = SystemClock.uptimeMillis()
        if (!googleUp) googleUpSinceUptime = 0L else if (googleUpSinceUptime == 0L) googleUpSinceUptime = uptime
        val googleScreen = if (googleUp && geminiOnScreen(screen)) GEMINI_SCREEN else host.googleAppScreen()
        // Opening Gemini passes through the Google app before Gemini draws its chat: give it a
        // moment to show which it is before closing it as a browser.
        val googleSettling = googleUp && uptime - googleUpSinceUptime < GOOGLE_SETTLE_MS
        pkgs.firstOrNull {
            LockdownController.isOtherBrowser(it, host.browserPackages(), ownPackage, includeChrome = blockAll, googleScreen = googleScreen) &&
                !(it == LockdownController.GOOGLE_APP && googleSettling)
        }?.let { browser ->
            val reported = closeApp(
                Category.BROWSER, browser, GuardNotices.offTitle(host.appLabel(browser)),
                GuardNotices.browserText(browser, blockAll, panic && !prot.blockAllBrowsers)
            )
            if (reported) repository.recordTamperEvent(TamperKind.OTHER_BROWSER, host.appLabel(browser))
            return true
        }
        if (googleSettling && blockAll) host.reevaluateIn(GOOGLE_SETTLE_MS - (uptime - googleUpSinceUptime) + 20L)
        val hazard = network.hazard() ?: return false
        pkgs.firstOrNull { it == LockdownController.CHROME || it == LockdownController.GOOGLE_APP }?.let { chrome ->
            act(Category.NETWORK, GuardAction.HOME)
            if (shouldReport(Category.NETWORK)) host.notice(hazard.noticeTitle, hazard.noticeText, pkg = chrome)
            return true
        }
        return false
    }

    /** The Google app is showing Gemini (its chat), told by a view only Gemini's screens have. */
    private fun geminiOnScreen(screen: GuardScreen): Boolean = screen.appWindowsOf(LockdownController.GOOGLE_APP).any { w ->
        val root = w.root ?: return@any false
        runCatching { root.findAccessibilityNodeInfosByViewId(LockdownController.GEMINI_FRAME_ID).isNotEmpty() }.getOrDefault(false)
    }

    /** HOME out of [pkg]; returns true when this close was reported (not debounced). */
    private fun closeApp(category: Category, pkg: String, title: String, text: String): Boolean {
        act(category, GuardAction.HOME)
        if (!shouldReport(category)) return false
        repository.recordTamperBlocked()
        host.notice(title, text, pkg = pkg)
        return true
    }

    // --- 4. Chrome: address bar, search boxes in pages, pages that weaken filtering -------------

    private fun checkChrome(screen: GuardScreen, prot: ProtectionState, chromeChanged: Boolean): Boolean {
        val windows = screen.appWindowsOf(LockdownController.CHROME)
        if (windows.isEmpty()) {
            contentBlockStreak = 0
            lastChromeKey = null
            return false
        }
        val now = repository.nowMs()
        val words = prot.customWords
        for (w in windows) {
            val root = w.root ?: continue
            val bar = runCatching { root.findAccessibilityNodeInfosByViewId(URL_BAR_ID).firstOrNull() }.getOrNull()
            val barText = bar?.text?.toString()
            // A search box inside the page is typed into without the address bar ever seeing it.
            val field = runCatching {
                root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable && it.viewIdResourceName != URL_BAR_ID }
            }.getOrNull()

            val socialSite = if (prot.effectiveBlockSocialMedia(now)) SocialMedia.siteIn(barText, prot.socialKeptOpenNow(now)) else null
            if (socialSite != null) {
                if (bar != null && bar.isFocused && bar.isEditable) clearText(bar)
                act(Category.SOCIAL, MultiWindowDetector.actionFor(w.snapshot, screen.snapshots, GuardAction.BACK))
                if (shouldReport(Category.SOCIAL)) {
                    repository.recordTamperBlocked()
                    host.notice(GuardNotices.offTitle(socialSite), GuardNotices.socialSiteText(prot.isPanicActive(now) && !prot.blockSocialMedia))
                }
                return true
            }

            val barReason = ContentFilter.check(barText, words)
            val fieldReason = if (barReason == null) ContentFilter.check(field?.text?.toString(), words) else null
            if (barReason != null || fieldReason != null) {
                val typedInto = if (barReason != null) bar else field
                val uptime = SystemClock.uptimeMillis()
                if (uptime - lastContentBlockUptime > STREAK_RESET_MS) contentBlockStreak = 0
                val preferred = when {
                    typedInto != null && typedInto.isFocused && typedInto.isEditable -> {
                        clearText(typedInto)
                        GuardAction.BACK
                    }
                    contentBlockStreak >= 2 -> GuardAction.HOME
                    else -> GuardAction.BACK
                }
                act(Category.CONTENT, MultiWindowDetector.actionFor(w.snapshot, screen.snapshots, preferred))
                if (preferred == GuardAction.HOME) contentBlockStreak = 0
                if (shouldReport(Category.CONTENT)) {
                    contentBlockStreak++
                    lastContentBlockUptime = uptime
                    Log.i(TAG, "Chrome page closed")
                    contentBlocked()
                }
                return true
            }

            if (!chromePageDue(w.info.id, barText, bar == null, chromeChanged)) continue
            val code = TamperGuardDetector.evaluateBrowserScreen(w.scan(maxNodes = 160), PhraseBookProvider.current) ?: continue
            val reason = GuardReason.fromCode(code) ?: continue
            act(Category.CHROME_PAGE, MultiWindowDetector.actionFor(w.snapshot, screen.snapshots, GuardAction.BACK))
            if (shouldReport(Category.CHROME_PAGE)) {
                report(reason)
                host.notice(reason.noticeTitle, reason.noticeText)
            }
            return true
        }
        return false
    }

    /**
     * Walking Chrome's page is the costly part: only when the window or the address changed, after
     * a window-state change, or every few seconds as a safety net. Screens without an address bar
     * (Chrome's settings) are walked more often, since moving between them changes neither.
     */
    private fun chromePageDue(windowId: Int, barText: String?, noBar: Boolean, changed: Boolean): Boolean {
        val uptime = SystemClock.uptimeMillis()
        val key = "$windowId|$noBar|$barText"
        val since = uptime - lastChromeScanUptime
        val due = changed || key != lastChromeKey || since >= (if (noBar) SETTINGS_RESCAN_MS else PAGE_RESCAN_MS)
        if (due) {
            lastChromeKey = key
            lastChromeScanUptime = uptime
        }
        return due
    }

    // --- 5. Pages inside other apps' built-in browsers -----------------------------------------

    private fun checkInAppPages(screen: GuardScreen, prot: ProtectionState, now: Long) {
        val uptime = SystemClock.uptimeMillis()
        if (uptime - lastPageScanUptime < IN_APP_SCAN_MS) return
        lastPageScanUptime = uptime
        val social = prot.effectiveBlockSocialMedia(now)
        for (w in screen.appWindows) {
            val pkg = w.packageName ?: continue
            if (pkg == ownPackage || pkg == LockdownController.CHROME || TamperGuardDetector.isMonitoredPackage(pkg)) continue
            val scan = w.scan(maxNodes = 150)
            if (!scan.hasWebView) continue
            val blocked = ContentFilter.checkInAppPage(scan.texts, prot.customWords)
            val socialSite = if (blocked == null && social) scan.texts.firstNotNullOfOrNull { t -> t.takeIf { it.length <= 300 }?.let { SocialMedia.siteIn(it, prot.socialKeptOpenNow(now)) } } else null
            if (blocked == null && socialSite == null) continue
            act(Category.CONTENT, MultiWindowDetector.actionFor(w.snapshot, screen.snapshots, GuardAction.BACK))
            if (shouldReport(Category.CONTENT)) {
                if (socialSite != null) {
                    repository.recordTamperBlocked()
                    host.notice(GuardNotices.offTitle(socialSite), GuardNotices.socialSiteText(prot.isPanicActive(now) && !prot.blockSocialMedia))
                } else {
                    contentBlocked()
                }
            }
            return
        }
    }

    // --- Typed text in any app's search box ----------------------------------------------------

    /**
     * What's typed in another app's search box (YouTube, X, the Google app...) goes through the same
     * filter as Chrome's address bar: the search is cleared and closed. Other fields (a message, a
     * note) are never wiped, only a notice shows; messages, phone, contacts and Settings are left
     * alone ([TypedTextRules]). Only short entries count, and the user's own words match as whole
     * words here.
     */
    fun checkTypedText(pkg: String, text: String, field: AccessibilityNodeInfo?) {
        val ctx = host.service
        if (!repository.isProtectionActive() || !ctx.isScreenInteractive() || ctx.isDeviceLocked()) return
        if (text.length < 2 || text.length > MAX_TYPED_LENGTH) return
        val skip = TamperGuardDetector.MONITORED_PACKAGES + GuardEvaluator.POWER_MENU_PACKAGES + host.personalPackages()
        val action = TypedTextRules.actionFor(pkg, field?.let(::describeField), skip)
        if (action == TypedTextRules.Action.IGNORE) return
        ContentFilter.check(text, repository.state.value.protection.customWords, customWholeWords = true) ?: return
        if (action == TypedTextRules.Action.NOTICE_ONLY) {
            if (shouldReport(Category.CONTENT)) contentBlocked()
            return
        }
        if (field != null && runCatching { field.isEditable }.getOrDefault(false)) clearText(field)
        val screen = GuardScreen.read(ctx)
        val target = field?.let { f -> screen.appWindows.firstOrNull { it.info.id == f.windowId } }?.snapshot
        act(Category.CONTENT, MultiWindowDetector.actionFor(target, screen.snapshots, GuardAction.BACK))
        if (shouldReport(Category.CONTENT)) contentBlocked()
    }

    /** The edited field's ID, class, hint and a few parents' classes. Binder calls: worker thread only. */
    private fun describeField(node: AccessibilityNodeInfo): TypedTextRules.Field = runCatching {
        val ancestors = ArrayList<String>(4)
        var parent = node.parent
        while (parent != null && ancestors.size < 4) {
            parent.className?.toString()?.let(ancestors::add)
            parent = parent.parent
        }
        TypedTextRules.Field(
            viewId = node.viewIdResourceName,
            className = node.className?.toString(),
            hint = if (android.os.Build.VERSION.SDK_INT >= 26) node.hintText?.toString() else null,
            ancestorClasses = ancestors
        )
    }.getOrDefault(TypedTextRules.Field())

    private fun contentBlocked() {
        repository.recordContentBlocked()
        host.buzz(40L)
        host.notice(GuardNotices.BLOCKED_TITLE, GuardNotices.BLOCKED_TEXT, kind = OverlayAlertKind.CONTENT_BLOCKED)
    }

    // --- Debounce ------------------------------------------------------------------------------

    /**
     * Closes the screen. A second press within [ACTION_COOLDOWN_MS] of the same category would hit
     * the page that is still animating away (and then the one behind it), so it waits for one
     * more look at the screen instead.
     */
    private fun act(category: Category, action: GuardAction): Boolean {
        val uptime = SystemClock.uptimeMillis()
        val since = uptime - (lastActed[category] ?: 0L)
        if (since < ACTION_COOLDOWN_MS) {
            host.reevaluateIn(ACTION_COOLDOWN_MS - since + 20L)
            return false
        }
        lastActed[category] = uptime
        host.perform(action)
        return true
    }

    private fun shouldReport(category: Category): Boolean {
        val uptime = SystemClock.uptimeMillis()
        if (uptime - (lastReported[category] ?: 0L) < REPORT_DEBOUNCE_MS) return false
        lastReported[category] = uptime
        return true
    }

    private fun clearText(node: AccessibilityNodeInfo) {
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "") }
        runCatching { node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) }
    }

    companion object {
        private const val TAG = "EscGuard"
        private const val URL_BAR_ID = "${LockdownController.CHROME}:id/url_bar"

        /** The power menu lives in System UI; the "Reboot to safe mode" dialog belongs to "android". */
        val POWER_MENU_PACKAGES = setOf("com.android.systemui", "android")

        const val ACTION_COOLDOWN_MS = 350L
        const val REPORT_DEBOUNCE_MS = 1_500L
        private const val SECOND_BACK_DELAY_MS = 160L
        private const val NOTICE_AFTER_BACK_MS = 450L
        private const val STREAK_RESET_MS = 10_000L
        private const val PAGE_RESCAN_MS = 3_000L
        private const val SETTINGS_RESCAN_MS = 500L
        private const val IN_APP_SCAN_MS = 2_000L

        /** How long the Google app gets to show Gemini before it's closed as a browser. */
        private const val GOOGLE_SETTLE_MS = 1_500L

        /** Stands for any Gemini screen once [geminiOnScreen] has seen one. */
        private const val GEMINI_SCREEN = "com.google.android.apps.search.assistant.surfaces.voice.robin.Screen"

        /** Longer typed text is a message or a note, not a search. */
        const val MAX_TYPED_LENGTH = 160
    }
}
