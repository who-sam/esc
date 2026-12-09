package app.esc.hell.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.esc.hell.core.platform.escRepository
import app.esc.hell.core.platform.isDeviceLocked
import app.esc.hell.core.platform.isScreenInteractive
import app.esc.hell.core.platform.vibrateShort
import app.esc.hell.data.EscRepository
import app.esc.hell.data.InstalledAppsProvider
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.domain.ContentFilter
import app.esc.hell.domain.MultiWindowDetector
import app.esc.hell.domain.SocialMedia
import app.esc.hell.core.platform.PhraseBookProvider
import app.esc.hell.domain.TamperGuardDetector
import app.esc.hell.domain.WindowSnapshot

@SuppressLint("AccessibilityPolicy")
class EscAccessibilityService : AccessibilityService(), OverlayActionListener {

    private lateinit var repository: EscRepository
    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayManager: BlockOverlayManager? = null
    private var lastTamperMs = 0L
    private var lastEvalUptime = 0L
    private var evalPending = false
    private var browserPackages: Set<String> = emptySet()
    private var systemUiCheckUntilUptime = 0L
    private var lastContentBlockMs = 0L
    private var contentBlockStreak = 0
    private var lastPageScanUptime = 0L

    private val evalRunnable = Runnable {
        evalPending = false
        safeEvaluate()
    }

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            safeEvaluate()
            mainHandler.postDelayed(this, WATCHDOG_INTERVAL_MS)
        }
    }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> overlayManager?.hide()

                Intent.ACTION_USER_PRESENT, Intent.ACTION_SCREEN_ON -> {
                    refreshPackageSets()
                    requestEvaluation(immediate = true)
                }

                Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                    repository.onWallClockChanged()
                    requestEvaluation(immediate = true)
                }

                Intent.ACTION_LOCALE_CHANGED -> PhraseBookProvider.init(applicationContext)
            }
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshPackageSets()
            PhraseBookProvider.init(applicationContext) // a Settings / Chrome update can change its strings
            if (repository.isProtectionActive()) repository.syncLockdown()
            requestEvaluation(immediate = true)
        }
    }

    override fun onCreate() {
        super.onCreate()
        repository = escRepository()
        PhraseBookProvider.init(applicationContext)
        refreshPackageSets()
        overlayManager = BlockOverlayManager(this, this)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_LOCALE_CHANGED)
        }
        registerReceiverCompat(systemReceiver, filter)

        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(packageReceiver, pkgFilter, RECEIVER_EXPORTED)
        } else {
            registerReceiver(packageReceiver, pkgFilter)
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerReceiverCompat(receiver: BroadcastReceiver, filter: IntentFilter) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
    }

    private fun refreshPackageSets() {
        browserPackages = runCatching { LockdownController.findBrowserPackages(this) }.getOrDefault(emptySet()) - packageName
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true
        try {
            serviceInfo = (serviceInfo ?: AccessibilityServiceInfo()).apply {
                eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                    AccessibilityEvent.TYPE_WINDOWS_CHANGED or
                    AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
                feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
                packageNames = null
                notificationTimeout = 80
                flags = flags or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                    AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                    AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed updating serviceInfo", e)
        }
        mainHandler.removeCallbacks(watchdogRunnable)
        mainHandler.postDelayed(watchdogRunnable, WATCHDOG_INTERVAL_MS)
        runCatching { repository.syncLockdown() }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlayManager?.refreshLayoutBounds()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !repository.isProtectionActive()) return
        val pkg = event.packageName?.toString()
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> requestEvaluation(immediate = true)

            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                // Chrome has its own address-bar handling in evaluate(); esc's own fields (blocked
                // words) must stay typeable.
                if (pkg != null && pkg != packageName && pkg != LockdownController.CHROME && !event.isPassword) {
                    try {
                        checkTypedText(event)
                    } catch (e: Exception) {
                        Log.w(TAG, "typed text check failed", e)
                    }
                }
            }

            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                // Content changes are only interesting inside Settings / installer (tamper pages
                // are often in-place navigations), the browser address bar and the power menu.
                // Everything else is covered by window events.
                if (TamperGuardDetector.isMonitoredPackage(pkg) || pkg == LockdownController.CHROME || pkg in POWER_MENU_PACKAGES) {
                    requestEvaluation(immediate = false)
                }
            }
        }
        if (pkg in POWER_MENU_PACKAGES &&
            (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        ) {
            systemUiCheckUntilUptime = SystemClock.uptimeMillis() + 1_500L
        }
    }

    /** Coalesces bursts of events into at most one evaluation per [MIN_EVAL_GAP_MS]. */
    private fun requestEvaluation(immediate: Boolean) {
        if (evalPending) return
        val sinceLast = SystemClock.uptimeMillis() - lastEvalUptime
        val delay = if (immediate && sinceLast >= MIN_EVAL_GAP_MS) 0L else (MIN_EVAL_GAP_MS - sinceLast).coerceAtLeast(30L)
        evalPending = true
        mainHandler.postDelayed(evalRunnable, delay)
    }

    private fun safeEvaluate() {
        lastEvalUptime = SystemClock.uptimeMillis()
        try {
            evaluate()
        } catch (e: Exception) {
            Log.e(TAG, "Evaluation failed", e)
        }
    }

    private fun evaluate() {
        // Protection off: nothing to enforce, the service stays idle.
        if (!repository.isProtectionActive()) return
        if (!isScreenInteractive() || isDeviceLocked()) return

        val now = System.currentTimeMillis()
        val windowList = try {
            windows
        } catch (_: Exception) {
            null
        }
        val snapshots = MultiWindowDetector.captureSnapshots(windowList)

        if (checkTamper(snapshots, now)) return
        if (checkProtection(windowList, snapshots, now)) return
        checkInAppPages(windowList, now)
    }

    /**
     * Search boxes in any app (YouTube, X, the Google app, Telegram...): what's typed goes through
     * the same filter as Chrome's address bar. Only short entries count, so a long note or message
     * isn't judged by one word in it.
     */
    private fun checkTypedText(event: AccessibilityEvent) {
        if (!isScreenInteractive() || isDeviceLocked()) return
        val text = event.text?.joinToString(" ")?.trim().orEmpty()
        if (text.length < 2 || text.length > MAX_TYPED_LENGTH) return
        val reason = ContentFilter.check(text, repository.state.value.protection.customWords) ?: return
        val now = System.currentTimeMillis()
        if (now - lastContentBlockMs < CONTENT_DEBOUNCE_MS) return
        lastContentBlockMs = now
        Log.i(TAG, "Protection: typed text blocked in ${event.packageName} ($reason)")
        val field = event.source
        if (field != null && field.isEditable) {
            val args = android.os.Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
            }
            field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }
        performGlobalAction(GLOBAL_ACTION_BACK)
        repository.recordContentBlocked()
        vibrateShort(40L)
        showBlockedNotice()
    }

    /**
     * Pages opened inside other apps (Instagram, Telegram, X... show links in their own built-in
     * browser): when a window holds a web view, its address / title texts are checked against the
     * blocked sites. Throttled, because it walks the window.
     */
    private fun checkInAppPages(windowList: List<android.view.accessibility.AccessibilityWindowInfo>?, now: Long) {
        val uptime = SystemClock.uptimeMillis()
        if (uptime - lastPageScanUptime < PAGE_SCAN_INTERVAL_MS) return
        lastPageScanUptime = uptime
        val roots = windowList?.mapNotNull { w ->
            if (w.type != MultiWindowDetector.TYPE_APPLICATION) return@mapNotNull null
            val root = try { w.root } catch (_: Exception) { null } ?: return@mapNotNull null
            val pkg = root.packageName?.toString()
            if (pkg == null || pkg == packageName || pkg == LockdownController.CHROME || TamperGuardDetector.isMonitoredPackage(pkg)) null else root
        }.orEmpty()
        for (root in roots) {
            val scan = TamperGuardDetector.collectWebViewTexts(root, maxNodes = 150) ?: continue
            val reason = ContentFilter.checkSites(scan) ?: continue
            if (now - lastContentBlockMs < CONTENT_DEBOUNCE_MS) return
            lastContentBlockMs = now
            Log.i(TAG, "Protection: in-app page blocked in ${root.packageName} ($reason)")
            performGlobalAction(GLOBAL_ACTION_BACK)
            repository.recordContentBlocked()
            vibrateShort(40L)
            showBlockedNotice()
            return
        }
    }

    private fun showBlockedNotice() = showProtectionNotice(
        title = "Not this one",
        reason = "That's on esc's blocked list, so it's closed. The urge peaks and then fades. Give it ten minutes.",
        kind = OverlayAlertKind.CONTENT_BLOCKED
    )

    private fun checkTamper(snapshots: List<WindowSnapshot>, now: Long): Boolean {
        val monitoredPkgs = snapshots
            .filter { it.windowType == MultiWindowDetector.TYPE_APPLICATION }
            .mapNotNull { it.packageName }
            .filter { TamperGuardDetector.isMonitoredPackage(it) }
            .toSet()
        if (monitoredPkgs.isEmpty()) return false

        for (pkg in monitoredPkgs) {
            val texts = ArrayList<String>()
            var title: String? = null
            try {
                windows?.forEach { w ->
                    if (w.type != MultiWindowDetector.TYPE_APPLICATION) return@forEach
                    val root = w.root ?: return@forEach
                    if (root.packageName?.toString() == pkg) {
                        texts += TamperGuardDetector.collectWindowTexts(root)
                        if (title == null) title = TamperGuardDetector.findPageTitle(root)
                    }
                }
            } catch (_: Exception) {
            }
            val result = TamperGuardDetector.evaluateScreen(
                packageName = pkg,
                visibleTexts = texts,
                ownPackageName = packageName,
                protectionActive = true,
                phrases = PhraseBookProvider.current,
                pageTitle = title,
                blockInstalls = repository.state.value.protection.blockAppStores
            )
            if (result.isTamperAttempt) {
                if (now - lastTamperMs > TAMPER_DEBOUNCE_MS) {
                    lastTamperMs = now
                    Log.i(TAG, "Tamper blocked: ${result.reason}")
                    vibrateShort(60L)
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    mainHandler.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 150L)
                    repository.recordTamperBlocked()
                    showProtectionNotice(
                        title = if (result.reason == "install_blocked") "Installing apps is off" else "This setting is locked",
                        reason = if (result.reason == "install_blocked")
                            "You chose to keep app stores closed while protection is on, so new apps can't be installed."
                        else
                            "Protection is on, so this setting stays locked. Your friend's code turns it off."
                    )
                }
                return true
            }
        }
        return false
    }

    /**
     * Protection mode: safe-mode prompt, other browsers, blocked content in Chrome, and Chrome pages
     * that would weaken filtering. Returns true when it acted.
     */
    private fun checkProtection(
        windowList: List<android.view.accessibility.AccessibilityWindowInfo>?,
        snapshots: List<WindowSnapshot>,
        now: Long
    ): Boolean {
        // 1. "Reboot to safe mode" (power menu, System UI). Only scanned right after System UI events.
        if (SystemClock.uptimeMillis() < systemUiCheckUntilUptime) {
            val sysTexts = ArrayList<String>()
            windowList?.forEach { w ->
                val root = try { w.root } catch (_: Exception) { null } ?: return@forEach
                if (root.packageName?.toString() in POWER_MENU_PACKAGES) sysTexts += TamperGuardDetector.collectWindowTexts(root, maxNodes = 120)
            }
            if (TamperGuardDetector.isSafeModePrompt(sysTexts, PhraseBookProvider.current)) {
                // Always back out (the prompt must never stay up), but count and notify once per
                // attempt. The notice waits for the second BACK, or that BACK would close it too.
                performGlobalAction(GLOBAL_ACTION_BACK)
                mainHandler.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 150L)
                if (now - lastTamperMs > TAMPER_DEBOUNCE_MS) {
                    lastTamperMs = now
                    repository.recordTamperBlocked()
                    mainHandler.postDelayed({
                        showProtectionNotice(
                            title = "Safe mode is off",
                            reason = "Protection is on, so esc keeps running. Your friend's code turns it off."
                        )
                    }, 450L)
                    Log.i(TAG, "Protection: safe mode prompt dismissed")
                }
                return true
            }
        }

        val appPkgs = snapshots
            .filter { it.windowType == MultiWindowDetector.TYPE_APPLICATION }
            .mapNotNull { it.packageName }
            .toSet()

        // 2. App stores, when the user chose to close them.
        val prot = repository.state.value.protection
        val store = if (prot.blockAppStores) appPkgs.firstOrNull { LockdownController.isAppStore(it) } else null
        if (store != null) {
            if (now - lastTamperMs > TAMPER_DEBOUNCE_MS) {
                lastTamperMs = now
                performGlobalAction(GLOBAL_ACTION_HOME)
                repository.recordTamperBlocked()
                showProtectionNotice(
                    title = "${InstalledAppsProvider.getAppLabelByPackage(this, store)} is off",
                    reason = "You chose to keep app stores closed while protection is on. Your apps still work.",
                    pkg = store
                )
            }
            return true
        }

        // 2b. Social media apps, when the user chose to close them.
        val social = if (prot.blockSocialMedia) appPkgs.firstOrNull { SocialMedia.isApp(it) } else null
        if (social != null) {
            if (now - lastTamperMs > TAMPER_DEBOUNCE_MS) {
                lastTamperMs = now
                performGlobalAction(GLOBAL_ACTION_HOME)
                repository.recordTamperBlocked()
                showProtectionNotice(
                    title = "${InstalledAppsProvider.getAppLabelByPackage(this, social)} is off",
                    reason = SOCIAL_REASON,
                    pkg = social
                )
            }
            return true
        }

        // 3. Any browser other than Chrome (or Chrome too, when the user chose no browser at all).
        val blockAll = prot.blockAllBrowsers
        val otherBrowser = appPkgs.firstOrNull {
            LockdownController.isOtherBrowser(it, browserPackages, packageName, includeChrome = blockAll)
        }
        if (otherBrowser != null) {
            if (now - lastTamperMs > TAMPER_DEBOUNCE_MS) {
                lastTamperMs = now
                performGlobalAction(GLOBAL_ACTION_HOME)
                repository.recordTamperBlocked()
                showProtectionNotice(
                    title = "${InstalledAppsProvider.getAppLabelByPackage(this, otherBrowser)} is off",
                    reason = when {
                        otherBrowser in LockdownController.HIDDEN_SPACE_APPS ->
                            "While protection is on, hidden spaces and app clones stay closed. A browser could hide there."
                        blockAll -> "You chose to keep every browser closed while protection is on, Chrome too."
                        else -> "While protection is on, Chrome is the only browser. It has the filter."
                    },
                    pkg = otherBrowser
                )
            }
            return true
        }

        // 4. Chrome: address bar + filter-weakening pages.
        if (LockdownController.CHROME !in appPkgs) {
            contentBlockStreak = 0
            return false
        }
        val chromeRoots = windowList?.mapNotNull { w ->
            val root = try { w.root } catch (_: Exception) { null }
            root?.takeIf { it.packageName?.toString() == LockdownController.CHROME && w.type == MultiWindowDetector.TYPE_APPLICATION }
        }.orEmpty()
        for (root in chromeRoots) {
            val bar = try {
                root.findAccessibilityNodeInfosByViewId("${LockdownController.CHROME}:id/url_bar").firstOrNull()
            } catch (_: Exception) {
                null
            }
            val barText = bar?.text?.toString()
            val words = repository.state.value.protection.customWords
            // A search box inside the page (google.com, youtube.com...) is typed into without the
            // address bar ever seeing it, so the focused text field counts too.
            val field = try {
                root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                    ?.takeIf { it.isEditable && it.viewIdResourceName != "${LockdownController.CHROME}:id/url_bar" }
            } catch (_: Exception) {
                null
            }
            // Social sites in the address bar, when social media is closed.
            val socialSite = if (prot.blockSocialMedia) SocialMedia.siteIn(barText) else null
            if (socialSite != null) {
                if (now - lastTamperMs > TAMPER_DEBOUNCE_MS) {
                    lastTamperMs = now
                    Log.i(TAG, "Protection: social site $socialSite")
                    if (bar != null && bar.isFocused && bar.isEditable) {
                        val args = android.os.Bundle().apply {
                            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
                        }
                        bar.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    }
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    repository.recordTamperBlocked()
                    showProtectionNotice(title = "$socialSite is off", reason = SOCIAL_REASON)
                }
                return true
            }
            val barReason = ContentFilter.check(barText, words)
            val fieldReason = if (barReason == null) ContentFilter.check(field?.text?.toString(), words) else null
            val reason = barReason ?: fieldReason
            val typedInto = if (barReason != null) bar else field
            if (reason != null) {
                if (now - lastContentBlockMs < CONTENT_DEBOUNCE_MS) return true
                lastContentBlockMs = now
                contentBlockStreak++
                Log.i(TAG, "Protection: blocked content ($reason)")
                if (typedInto != null && typedInto.isFocused && typedInto.isEditable) {
                    val args = android.os.Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
                    }
                    typedInto.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    performGlobalAction(GLOBAL_ACTION_BACK)
                } else if (contentBlockStreak >= 3) {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                    contentBlockStreak = 0
                } else {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                }
                repository.recordContentBlocked()
                vibrateShort(40L)
                showBlockedNotice()
                return true
            }
            val pageReason = TamperGuardDetector.evaluateBrowserPage(TamperGuardDetector.collectWindowTexts(root, maxNodes = 160), PhraseBookProvider.current)
            if (pageReason != null) {
                if (now - lastTamperMs > TAMPER_DEBOUNCE_MS) {
                    lastTamperMs = now
                    Log.i(TAG, "Protection: $pageReason")
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    repository.recordTamperBlocked()
                    showProtectionNotice(
                        title = if (pageReason == "incognito_blocked") "Incognito is off" else "This setting is locked",
                        reason = "Protection is on, so Chrome stays filtered."
                    )
                }
                return true
            }
        }
        if (now - lastContentBlockMs > 10_000L) contentBlockStreak = 0
        return false
    }

    private fun showProtectionNotice(
        title: String,
        reason: String,
        kind: OverlayAlertKind = OverlayAlertKind.NOTICE,
        pkg: String = packageName
    ) {
        overlayManager?.showOrUpdate(
            OverlayPayload(
                packageName = pkg,
                appLabel = "esc",
                alertKind = kind,
                alertTitle = title,
                alertReason = reason,
                themePreference = repository.state.value.themePreference
            )
        )
    }

    // --- OverlayActionListener ---

    override fun onOpenUrgeHelp() {
        overlayManager?.hide()
        try {
            startActivity(
                Intent(this, app.esc.hell.MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(app.esc.hell.MainActivity.EXTRA_OPEN_URGE, true)
                }
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not open urge screen", e)
        }
    }

    override fun onDismissNotice() {
        overlayManager?.hide()
        requestEvaluation(immediate = true)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        isRunning = false
        mainHandler.removeCallbacksAndMessages(null)
        overlayManager?.hide()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        isRunning = false
        mainHandler.removeCallbacksAndMessages(null)
        try {
            unregisterReceiver(systemReceiver)
        } catch (_: Exception) {
        }
        try {
            unregisterReceiver(packageReceiver)
        } catch (_: Exception) {
        }
        overlayManager?.destroy()
        overlayManager = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "EscA11y"
        private const val WATCHDOG_INTERVAL_MS = 1_000L
        private const val MIN_EVAL_GAP_MS = 120L
        private const val TAMPER_DEBOUNCE_MS = 1_500L
        private const val CONTENT_DEBOUNCE_MS = 1_200L
        private const val PAGE_SCAN_INTERVAL_MS = 2_000L
        private const val SOCIAL_REASON = "You chose to keep social media and Telegram closed while protection is on."
        /** Longer typed text is a message or a note, not a search. */
        private const val MAX_TYPED_LENGTH = 160
        /** The power menu lives in System UI; the "Reboot to safe mode" dialog belongs to "android". */
        private val POWER_MENU_PACKAGES = setOf("com.android.systemui", "android")

        @Volatile
        var isRunning: Boolean = false
    }
}
