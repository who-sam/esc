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
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.esc.hell.core.platform.escRepository
import app.esc.hell.core.platform.getInstalledImePackages
import app.esc.hell.core.platform.getLauncherPackages
import app.esc.hell.core.platform.isDeviceLocked
import app.esc.hell.core.platform.isScreenInteractive
import app.esc.hell.core.platform.vibrateShort
import app.esc.hell.data.EscRepository
import app.esc.hell.data.InstalledAppsProvider
import app.esc.hell.data.PinCheck
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.domain.ContentFilter
import app.esc.hell.domain.MultiWindowDetector
import app.esc.hell.core.platform.PhraseBookProvider
import app.esc.hell.domain.TamperGuardDetector
import app.esc.hell.domain.WindowSnapshot
import app.esc.hell.model.BlockDecision
import app.esc.hell.model.BlockSource
import app.esc.hell.model.StrictnessMode

@SuppressLint("AccessibilityPolicy")
class EscAccessibilityService : AccessibilityService(), OverlayActionListener {

    private lateinit var repository: EscRepository
    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayManager: BlockOverlayManager? = null
    private var imePackages: Set<String> = emptySet()
    private var excludedPackages: Set<String> = MultiWindowDetector.DEFAULT_SYSTEM_EXCLUDED_PACKAGES

    private var lastStatPackage: String? = null
    private var lastStatTimeMs = 0L
    private var lastCollapseMs = 0L
    private var lastTamperMs = 0L
    private var lastEvalUptime = 0L
    private var evalPending = false
    private var browserPackages: Set<String> = emptySet()
    private var systemUiCheckUntilUptime = 0L
    private var lastContentBlockMs = 0L
    private var contentBlockStreak = 0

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
                Intent.ACTION_SCREEN_OFF -> {
                    repository.onDeviceScreenOff()
                    lastStatPackage = null
                    overlayManager?.hide()
                }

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
        overlayManager = BlockOverlayManager(this, this, repository.pinLockout)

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
        imePackages = getInstalledImePackages()
        excludedPackages = MultiWindowDetector.DEFAULT_SYSTEM_EXCLUDED_PACKAGES + getLauncherPackages()
        browserPackages = runCatching { LockdownController.findBrowserPackages(this) }.getOrDefault(emptySet()) - packageName
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true
        try {
            serviceInfo = (serviceInfo ?: AccessibilityServiceInfo()).apply {
                eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                    AccessibilityEvent.TYPE_WINDOWS_CHANGED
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
        if (event == null) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> requestEvaluation(immediate = true)

            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                // Content changes are only interesting inside Settings / installer (tamper pages
                // are often in-place navigations) and, while protection is on, in the browser
                // address bar and the power menu. Everything else is covered by window events.
                val pkg = event.packageName?.toString()
                if (TamperGuardDetector.isMonitoredPackage(pkg) && repository.isAntiTamperActiveNow()) {
                    requestEvaluation(immediate = false)
                } else if (repository.isProtectionActive() && (pkg == LockdownController.CHROME || pkg in POWER_MENU_PACKAGES)) {
                    if (pkg in POWER_MENU_PACKAGES) systemUiCheckUntilUptime = SystemClock.uptimeMillis() + 1_500L
                    requestEvaluation(immediate = false)
                }
            }
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.packageName?.toString() in POWER_MENU_PACKAGES && repository.isProtectionActive()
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
        val now = System.currentTimeMillis()
        repository.checkAndCompleteExpiredSession(now)

        if (!isScreenInteractive() || isDeviceLocked()) {
            if (overlayManager?.currentAlertKind == OverlayAlertKind.STANDARD_BLOCK) overlayManager?.hide()
            return
        }

        val tamperActive = repository.isAntiTamperActiveNow(now)
        val enforcing = repository.hasAnyEnforcement()
        if (!tamperActive && !enforcing) {
            if (overlayManager?.currentAlertKind == OverlayAlertKind.STANDARD_BLOCK) overlayManager?.hide()
            return
        }

        val windowList = try {
            windows
        } catch (_: Exception) {
            null
        }
        val snapshots = MultiWindowDetector.captureSnapshots(windowList)

        if (tamperActive && checkTamper(snapshots, now)) return
        if (repository.isProtectionActive() && checkProtection(windowList, snapshots, now)) return
        if (!enforcing) {
            if (overlayManager?.currentAlertKind == OverlayAlertKind.STANDARD_BLOCK) overlayManager?.hide()
            return
        }

        val (displayW, displayH) = physicalDisplaySize()
        val decisions = HashMap<String, BlockDecision?>()
        val analysis = MultiWindowDetector.analyzeWindows(
            snapshots = snapshots,
            displayWidth = displayW,
            displayHeight = displayH,
            ownPackageName = packageName,
            imePackages = imePackages,
            excludedSystemPackages = excludedPackages,
            isPackageBlocked = { pkg ->
                decisions.getOrPut(pkg) { repository.evaluatePackage(pkg, now) }?.isBlocked == true
            }
        )

        if (analysis.visibleAppPackages.isEmpty()) {
            // Transitional / launcher-only frame. Drop the block overlay only if we can see the
            // launcher (i.e. the blocked app is really gone).
            val launcherVisible = snapshots.any { it.packageName != null && it.packageName in excludedPackages && it.windowType == MultiWindowDetector.TYPE_APPLICATION }
            if (launcherVisible) {
                repository.clearCurrentPinUnlock()
                if (overlayManager?.currentAlertKind == OverlayAlertKind.STANDARD_BLOCK) overlayManager?.hide()
            }
            return
        }

        // A PIN-unlocked app that left the screen locks again.
        repository.currentlyPinUnlockedPackage?.let { unlocked ->
            if (unlocked !in analysis.visibleAppPackages) repository.clearCurrentPinUnlock()
        }

        val blocked = analysis.blockedPackagesOnScreen
        if (blocked.isEmpty()) {
            if (overlayManager?.currentAlertKind == OverlayAlertKind.STANDARD_BLOCK) overlayManager?.hide()
            return
        }

        val winner = blocked
            .mapNotNull { decisions[it] }
            .filter { it.isBlocked }
            .maxByOrNull { it.strictness.rank }
            ?: return

        if (analysis.isSplitScreenBypassAttempt) {
            handleMultiWindow(winner, analysis.pipBlockedWindowIds, windowList, now)
            return
        }

        val isNew = overlayManager?.showOrUpdate(buildPayload(winner, OverlayAlertKind.STANDARD_BLOCK)) == true
        if (isNew) recordBlockDebounced(winner.packageName, splitScreen = false, now = now)
    }

    private fun handleMultiWindow(
        winner: BlockDecision,
        pipWindowIds: List<Int>,
        windowList: List<android.view.accessibility.AccessibilityWindowInfo>?,
        now: Long
    ) {
        if (now - lastCollapseMs < COLLAPSE_DEBOUNCE_MS) return
        lastCollapseMs = now
        vibrateShort(60L)

        var dismissedPip = false
        if (pipWindowIds.isNotEmpty()) {
            windowList?.filter { it.id in pipWindowIds }?.forEach { w ->
                try {
                    if (w.root?.performAction(AccessibilityNodeInfo.ACTION_DISMISS) == true) dismissedPip = true
                } catch (_: Exception) {
                }
            }
        }
        if (!dismissedPip) performGlobalAction(GLOBAL_ACTION_HOME)

        recordBlockDebounced(winner.packageName, splitScreen = true, now = now)
        overlayManager?.showOrUpdate(
            buildPayload(winner, OverlayAlertKind.SPLIT_SCREEN_INTERCEPTED).copy(
                alertReason = if (pipWindowIds.isNotEmpty()) {
                    "Picture-in-picture is off for blocked apps."
                } else {
                    "Split-screen and pop-up windows are off for blocked apps."
                }
            )
        )
    }

    private fun checkTamper(snapshots: List<WindowSnapshot>, now: Long): Boolean {
        val monitoredPkgs = snapshots
            .filter { it.windowType == MultiWindowDetector.TYPE_APPLICATION }
            .mapNotNull { it.packageName }
            .filter { TamperGuardDetector.isMonitoredPackage(it) }
            .toSet()
        if (monitoredPkgs.isEmpty()) return false

        val strict = repository.isStrictLockCurrentlyEnforced()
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
                strictActive = strict,
                protectionActive = repository.isProtectionActive(),
                phrases = PhraseBookProvider.current,
                pageTitle = title
            )
            if (result.isTamperAttempt) {
                if (now - lastTamperMs > TAMPER_DEBOUNCE_MS) {
                    lastTamperMs = now
                    Log.i(TAG, "Tamper blocked: ${result.reason}")
                    vibrateShort(60L)
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    mainHandler.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 150L)
                    overlayManager?.showOrUpdate(
                        OverlayPayload(
                            packageName = packageName,
                            appLabel = "esc",
                            strictness = StrictnessMode.STRICT,
                            source = BlockSource.APP_LOCK,
                            sourceLabel = "Anti-tamper",
                            remainingMs = null,
                            alertKind = OverlayAlertKind.TAMPER_INTERCEPTED,
                            alertReason = when {
                                repository.isProtectionActive() ->
                                    "Protection is on, so this setting stays locked. Your friend's code turns it off."
                                strict -> "A strict lock is running. This page opens again when it ends."
                                else -> "Turn off anti-tamper inside esc first."
                            },
                            themePreference = repository.state.value.themePreference
                        )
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
                performGlobalAction(GLOBAL_ACTION_BACK)
                mainHandler.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 150L)
                showProtectionNotice(
                    title = "Safe mode is off",
                    reason = "Protection is on, so esc keeps running. Your friend's code turns it off."
                )
                Log.i(TAG, "Protection: safe mode prompt dismissed")
                return true
            }
        }

        val appPkgs = snapshots
            .filter { it.windowType == MultiWindowDetector.TYPE_APPLICATION }
            .mapNotNull { it.packageName }
            .toSet()

        // 2. Any browser other than Chrome.
        val otherBrowser = appPkgs.firstOrNull { LockdownController.isOtherBrowser(it, browserPackages, packageName) }
        if (otherBrowser != null) {
            if (now - lastTamperMs > TAMPER_DEBOUNCE_MS) {
                lastTamperMs = now
                performGlobalAction(GLOBAL_ACTION_HOME)
                showProtectionNotice(
                    title = "${InstalledAppsProvider.getAppLabelByPackage(this, otherBrowser)} is off",
                    reason = if (otherBrowser in LockdownController.HIDDEN_SPACE_APPS)
                        "While protection is on, hidden spaces and app clones stay closed. A browser could hide there."
                    else
                        "While protection is on, Chrome is the only browser. It has the filter.",
                    pkg = otherBrowser
                )
            }
            return true
        }

        // 3. Chrome: address bar + filter-weakening pages.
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
            val reason = ContentFilter.check(barText, repository.state.value.protection.customWords)
            if (reason != null) {
                if (now - lastContentBlockMs < CONTENT_DEBOUNCE_MS) return true
                lastContentBlockMs = now
                contentBlockStreak++
                Log.i(TAG, "Protection: blocked content ($reason)")
                if (bar != null && bar.isFocused && bar.isEditable) {
                    val args = android.os.Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
                    }
                    bar.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    performGlobalAction(GLOBAL_ACTION_BACK)
                } else if (contentBlockStreak >= 3) {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                    contentBlockStreak = 0
                } else {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                }
                repository.recordContentBlocked()
                vibrateShort(40L)
                showProtectionNotice(
                    title = "Not this one",
                    reason = "That's on esc's blocked list, so it's closed. The urge peaks and then fades. Give it ten minutes.",
                    kind = OverlayAlertKind.CONTENT_BLOCKED
                )
                return true
            }
            val pageReason = TamperGuardDetector.evaluateBrowserPage(TamperGuardDetector.collectWindowTexts(root, maxNodes = 160), PhraseBookProvider.current)
            if (pageReason != null) {
                if (now - lastTamperMs > TAMPER_DEBOUNCE_MS) {
                    lastTamperMs = now
                    Log.i(TAG, "Protection: $pageReason")
                    performGlobalAction(GLOBAL_ACTION_BACK)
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
        kind: OverlayAlertKind = OverlayAlertKind.TAMPER_INTERCEPTED,
        pkg: String = packageName
    ) {
        overlayManager?.showOrUpdate(
            OverlayPayload(
                packageName = pkg,
                appLabel = "esc",
                strictness = StrictnessMode.STRICT,
                source = BlockSource.APP_LOCK,
                sourceLabel = "Protection",
                remainingMs = null,
                alertKind = kind,
                alertTitle = title,
                alertReason = reason,
                themePreference = repository.state.value.themePreference
            )
        )
    }

    private fun buildPayload(decision: BlockDecision, kind: OverlayAlertKind) = OverlayPayload(
        packageName = decision.packageName,
        appLabel = InstalledAppsProvider.getAppLabelByPackage(this, decision.packageName),
        appIcon = InstalledAppsProvider.getIconByPackage(this, decision.packageName),
        strictness = decision.strictness,
        source = decision.source,
        sourceLabel = decision.sourceLabel,
        remainingMs = decision.remainingMs,
        totalMs = decision.totalMs,
        alertKind = kind,
        themePreference = repository.state.value.themePreference
    )

    private fun recordBlockDebounced(pkg: String, splitScreen: Boolean, now: Long) {
        if (pkg == lastStatPackage && now - lastStatTimeMs < STAT_DEBOUNCE_MS) return
        lastStatPackage = pkg
        lastStatTimeMs = now
        repository.recordBlockedAttempt(isSplitScreenAttempt = splitScreen)
    }

    private fun physicalDisplaySize(): Pair<Int, Int> {
        val wm = getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val b = wm.maximumWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val dm = resources.displayMetrics
            dm.widthPixels to dm.heightPixels
        }
    }

    // --- OverlayActionListener ---

    override fun onVerifyPin(packageName: String, pin: String): PinCheck {
        val result = repository.checkMasterPin(pin)
        if (result is PinCheck.Ok) {
            vibrateShort(20L)
            repository.grantPinUnlock(packageName)
            overlayManager?.hide()
        } else {
            vibrateShort(60L)
        }
        return result
    }

    override fun onFrictionCompleted(packageName: String) {
        vibrateShort(30L)
        repository.grantFrictionUnlock(packageName)
        overlayManager?.hide()
    }

    override fun onGoHome(packageName: String, countAsWalkAway: Boolean) {
        if (countAsWalkAway) repository.recordWalkAway()
        // Keep the overlay up until the blocked app is really gone (no flash of its content);
        // the evaluation loop removes it once the launcher is in front.
        performGlobalAction(GLOBAL_ACTION_HOME)
        mainHandler.postDelayed({ requestEvaluation(immediate = true) }, 350L)
        mainHandler.postDelayed({ requestEvaluation(immediate = true) }, 900L)
    }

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
        private const val COLLAPSE_DEBOUNCE_MS = 1_200L
        private const val TAMPER_DEBOUNCE_MS = 1_500L
        private const val STAT_DEBOUNCE_MS = 5_000L
        private const val CONTENT_DEBOUNCE_MS = 1_200L
        /** The power menu lives in System UI; the "Reboot to safe mode" dialog belongs to "android". */
        private val POWER_MENU_PACKAGES = setOf("com.android.systemui", "android")

        @Volatile
        var isRunning: Boolean = false
    }
}
