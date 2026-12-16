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
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import app.esc.hell.BuildConfig
import app.esc.hell.core.friend.FriendMessenger
import android.view.accessibility.AccessibilityEvent
import app.esc.hell.core.platform.PhraseBookProvider
import app.esc.hell.core.platform.escRepository
import app.esc.hell.core.platform.isScreenInteractive
import app.esc.hell.core.platform.vibrateShort
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.core.surface.EscLaunch
import app.esc.hell.core.watchdog.EscBackground
import app.esc.hell.data.EscRepository
import app.esc.hell.data.InstalledAppsProvider
import app.esc.hell.domain.GuardAction
import app.esc.hell.domain.TamperGuardDetector
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The guard. While protection is on it watches the screen and backs out of anything that would
 * weaken protection, closes blocked pages and apps, and keeps the protection timeline.
 *
 * Threading: accessibility events arrive on the main thread and only record what happened. Every
 * tree walk and rule runs on one worker thread ([worker]); only global actions and the overlay
 * notice go back to the main thread. Device-owner policy sync runs on its own executor.
 */
@SuppressLint("AccessibilityPolicy")
class EscAccessibilityService : AccessibilityService(), OverlayActionListener, GuardHost {

    private lateinit var repository: EscRepository
    private lateinit var evaluator: GuardEvaluator
    private lateinit var network: NetworkGuard
    private val mainHandler = Handler(Looper.getMainLooper())
    private val workerThread = HandlerThread("esc-guard", Process.THREAD_PRIORITY_DEFAULT)
    private lateinit var worker: Handler
    private val policyExecutor: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "esc-policy") }
    private var overlayManager: BlockOverlayManager? = null
    private lateinit var whatsApp: WhatsAppSender

    private val evalPending = AtomicBoolean(false)
    @Volatile private var lastEvalUptime = 0L
    @Volatile private var systemUiCheckUntilUptime = 0L
    @Volatile private var chromeChanged = false
    @Volatile private var browserPackages: Set<String> = emptySet()
    @Volatile private var personalPackages: Set<String> = emptySet()
    @Volatile private var googleAppScreen: String? = null
    /** Google app class names already checked: true when the class is one of its activities. Main thread only. */
    private val googleActivityCache = HashMap<String, Boolean>()
    @Volatile private var fastWatch = true
    private var lastMonotonicTickUptime = 0L

    override val service: AccessibilityService get() = this

    private val evalRunnable = Runnable {
        evalPending.set(false)
        safeEvaluate()
    }

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            safeEvaluate()
            tick()
            worker.postDelayed(this, if (fastWatch) WATCHDOG_FAST_MS else WATCHDOG_SLOW_MS)
        }
    }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    mainHandler.post { overlayManager?.hide() }
                    // Silence until the screen comes back on is expected, not a gap.
                    if (repository.isProtectionActive()) repository.heartbeat(repository.nowMs(), screenOn = false)
                }

                Intent.ACTION_USER_PRESENT, Intent.ACTION_SCREEN_ON -> {
                    repository.tickMonotonic()
                    lastMonotonicTickUptime = SystemClock.uptimeMillis()
                    refreshPackageSets()
                    fastWatch = true
                    requestEvaluation(immediate = true)
                }

                Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                    repository.onWallClockChanged()
                    requestEvaluation(immediate = true)
                }

                Intent.ACTION_LOCALE_CHANGED -> {
                    PhraseBookProvider.init(applicationContext)
                    requestEvaluation(immediate = true)
                }
            }
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val pkg = intent?.data?.schemeSpecificPart
            refreshPackageSets()
            // Only a Settings / installer / System UI / Chrome update can change the guarded strings.
            if (PhraseBookProvider.isSourcePackage(pkg)) PhraseBookProvider.init(applicationContext)
            if (repository.isProtectionActive()) syncLockdownAsync()
            requestEvaluation(immediate = true)
        }
    }

    override fun onCreate() {
        super.onCreate()
        repository = escRepository()
        workerThread.start()
        worker = Handler(workerThread.looper)
        network = NetworkGuard(applicationContext, repository, worker) { requestEvaluation(immediate = true) }
        evaluator = GuardEvaluator(this, repository, network)
        PhraseBookProvider.init(applicationContext)
        overlayManager = BlockOverlayManager(this, this)
        whatsApp = WhatsAppSender(this, worker) { returnToEsc -> leaveWhatsApp(returnToEsc) }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_LOCALE_CHANGED)
        }
        registerOnWorker(systemReceiver, filter, exported = false)

        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        registerOnWorker(packageReceiver, pkgFilter, exported = true)
        if (BuildConfig.DEBUG) registerOnWorker(debugReceiver, IntentFilter(DEBUG_FRIEND_SEND), exported = true)
        worker.post { refreshPackageSets() }
    }

    /** Broadcasts are handled on the worker thread, next to the evaluations they trigger. */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerOnWorker(receiver: BroadcastReceiver, filter: IntentFilter, exported: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, null, worker, if (exported) RECEIVER_EXPORTED else RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter, null, worker)
        }
    }

    private fun refreshPackageSets() {
        browserPackages = runCatching { LockdownController.findBrowserPackages(this) }.getOrDefault(emptySet()) - packageName
        personalPackages = setOfNotNull(
            runCatching { android.provider.Telephony.Sms.getDefaultSmsPackage(this) }.getOrNull(),
            runCatching { getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
        )
    }

    override fun browserPackages(): Set<String> = browserPackages

    override fun googleAppScreen(): String? = googleAppScreen

    override fun personalPackages(): Set<String> = personalPackages

    private fun syncLockdownAsync() {
        policyExecutor.execute { runCatching { repository.syncLockdown() }.onFailure { Log.w(TAG, "syncLockdown failed", it) } }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true
        instance = this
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
        worker.post {
            network.start()
            repository.tickMonotonic()
            lastMonotonicTickUptime = SystemClock.uptimeMillis()
            // The guard is back: a long silence before this is recorded as a gap.
            if (repository.isProtectionActive()) repository.heartbeat(repository.nowMs(), isScreenInteractive())
        }
        worker.removeCallbacks(watchdogRunnable)
        worker.postDelayed(watchdogRunnable, WATCHDOG_FAST_MS)
        syncLockdownAsync()
        // Clears the "protection is paused" alert now rather than at the next watchdog run.
        EscBackground.onGuardConnected(this)
        // After a reboot the service can connect late, with a guarded page already open: check now.
        systemUiCheckUntilUptime = SystemClock.uptimeMillis() + SYSTEM_UI_WINDOW_MS
        requestEvaluation(immediate = true)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlayManager?.refreshLayoutBounds()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !repository.isProtectionActive()) return
        val pkg = event.packageName?.toString()
        val type = event.eventType
        if (pkg in GuardEvaluator.POWER_MENU_PACKAGES &&
            (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        ) {
            systemUiCheckUntilUptime = SystemClock.uptimeMillis() + SYSTEM_UI_WINDOW_MS
        }
        when (type) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (pkg == LockdownController.CHROME) chromeChanged = true
                if (pkg == LockdownController.GOOGLE_APP) noteGoogleAppScreen(event.className?.toString())
                requestEvaluation(immediate = true)
            }

            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> requestEvaluation(immediate = true)

            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                // Chrome has its own address-bar handling; esc's own fields (blocked words) must stay typeable.
                if (pkg != null && pkg != packageName && pkg != LockdownController.CHROME && !event.isPassword) {
                    val text = event.text?.joinToString(" ")?.trim().orEmpty()
                    if (text.length in 2..GuardEvaluator.MAX_TYPED_LENGTH) {
                        val source = event.source // Read now: the event is recycled after this call.
                        worker.post { runCatching { evaluator.checkTypedText(pkg, text, source) }.onFailure { Log.w(TAG, "typed text check failed", it) } }
                    }
                }
            }

            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                // In-place navigation matters inside guarded system apps, Chrome and the power menu.
                // Everything else is covered by window events and the watchdog.
                if (TamperGuardDetector.isMonitoredPackage(pkg) || pkg == LockdownController.CHROME || pkg in GuardEvaluator.POWER_MENU_PACKAGES) {
                    requestEvaluation(immediate = false)
                }
            }
        }
    }

    /**
     * Remembers which Google app activity is in front, so its Gemini screens can stay open while every
     * browser is closed. Dialogs and popups also send window events: only real activities count.
     */
    private fun noteGoogleAppScreen(className: String?) {
        if (className.isNullOrBlank()) return
        val isActivity = googleActivityCache.getOrPut(className) {
            if (googleActivityCache.size > 200) googleActivityCache.clear()
            runCatching {
                packageManager.getActivityInfo(android.content.ComponentName(LockdownController.GOOGLE_APP, className), 0)
            }.isSuccess
        }
        if (isActivity) googleAppScreen = className
    }

    /** Coalesces bursts of events into at most one evaluation per [MIN_EVAL_GAP_MS]. */
    private fun requestEvaluation(immediate: Boolean) {
        if (!::worker.isInitialized || !evalPending.compareAndSet(false, true)) return
        val sinceLast = SystemClock.uptimeMillis() - lastEvalUptime
        val delay = if (immediate && sinceLast >= MIN_EVAL_GAP_MS) 0L else (MIN_EVAL_GAP_MS - sinceLast).coerceIn(30L, MIN_EVAL_GAP_MS)
        worker.postDelayed(evalRunnable, delay)
    }

    override fun reevaluateIn(delayMs: Long) {
        worker.postDelayed({ requestEvaluation(immediate = true) }, delayMs)
    }

    private fun safeEvaluate() {
        lastEvalUptime = SystemClock.uptimeMillis()
        val systemUiDue = lastEvalUptime < systemUiCheckUntilUptime
        val chrome = chromeChanged
        chromeChanged = false
        try {
            fastWatch = evaluator.evaluate(systemUiDue, chrome)
        } catch (e: Exception) {
            Log.e(TAG, "Evaluation failed", e)
        }
    }

    /** Watchdog bookkeeping: proof of life for the gap log, and the phone-on clock once a minute. */
    private fun tick() {
        if (!repository.isProtectionActive()) return
        runCatching {
            repository.heartbeat(repository.nowMs(), screenOn = isScreenInteractive())
            val uptime = SystemClock.uptimeMillis()
            if (uptime - lastMonotonicTickUptime >= MONOTONIC_TICK_MS) {
                lastMonotonicTickUptime = uptime
                repository.tickMonotonic()
            }
            // The 7-day wait message didn't go out yet (no signal, no internet): try again now and then.
            if (repository.state.value.protection.waitNoticePending && isScreenInteractive() && !isLocked()) {
                mainHandler.post { FriendMessenger.sendWaitNoticeIfDue(this, repository, fromApp = false) }
            }
        }.onFailure { Log.w(TAG, "tick failed", it) }
    }

    private fun isLocked(): Boolean =
        runCatching { getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true }.getOrDefault(true)

    // --- Messages to the friend ---

    /** Sends [text] on WhatsApp to [number] and deletes it on this side; [callback] runs on the worker. */
    fun sendWhatsApp(pkg: String, number: String, text: String, returnToEsc: Boolean, callback: (FriendMessenger.WhatsAppResult) -> Unit) {
        worker.post {
            if (!whatsApp.start(pkg, number, text, returnToEsc, callback)) callback(FriendMessenger.WhatsAppResult.NOT_SENT)
        }
    }

    private fun leaveWhatsApp(returnToEsc: Boolean) {
        if (!returnToEsc) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            return
        }
        repository.beginSystemSettingsVisit(60_000L)
        val open = packageManager.getLaunchIntentForPackage(packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (open == null || runCatching { startActivity(open) }.isFailure) performGlobalAction(GLOBAL_ACTION_HOME)
    }

    /** Debug builds only: `adb shell am broadcast -a app.esc.hell.DEBUG_FRIEND_SEND --es text .` sends a test message. */
    private val debugReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val text = intent?.getStringExtra("text")?.takeIf { it.isNotEmpty() } ?: return
            val p = repository.state.value.protection
            // A one-off channel for the test; the saved choice doesn't change.
            val channel = app.esc.hell.model.FriendChannel.fromName(intent.getStringExtra("channel")) ?: p.friendChannel
            val started = FriendMessenger.send(this@EscAccessibilityService, p.copy(friendChannel = channel), FriendMessenger.Kind.TEST, text, fromApp = false)
            Log.i(TAG, "Debug friend message started: $started")
        }
    }

    // --- GuardHost ---

    override fun perform(action: GuardAction, delayMs: Long) {
        val run = Runnable {
            when (action) {
                GuardAction.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
                GuardAction.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
                GuardAction.BACK_THEN_HOME -> {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    mainHandler.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, HOME_AFTER_BACK_MS)
                }
            }
        }
        if (delayMs > 0L) mainHandler.postDelayed(run, delayMs) else mainHandler.post(run)
    }

    override fun notice(title: String, text: String, kind: OverlayAlertKind, pkg: String?, delayMs: Long) {
        val payload = OverlayPayload(
            packageName = pkg ?: packageName,
            appLabel = "esc",
            alertKind = kind,
            alertTitle = title,
            alertReason = text,
            themePreference = repository.state.value.themePreference,
            islamic = repository.state.value.islamicReminders
        )
        val run = Runnable { overlayManager?.showOrUpdate(payload) }
        if (delayMs > 0L) mainHandler.postDelayed(run, delayMs) else mainHandler.post(run)
    }

    override fun buzz(durationMs: Long) = vibrateShort(durationMs)

    override fun appLabel(pkg: String): String = InstalledAppsProvider.getAppLabelByPackage(this, pkg)

    // --- OverlayActionListener ---

    override fun onOpenUrgeHelp() {
        overlayManager?.hide()
        try {
            startActivity(EscLaunch.intent(this, EscLaunch.Destination.URGE).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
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
        if (instance === this) instance = null
        stopWork()
        overlayManager?.hide()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        isRunning = false
        if (instance === this) instance = null
        if (BuildConfig.DEBUG) runCatching { unregisterReceiver(debugReceiver) }
        stopWork()
        runCatching { unregisterReceiver(systemReceiver) }
        runCatching { unregisterReceiver(packageReceiver) }
        overlayManager?.destroy()
        overlayManager = null
        workerThread.quitSafely()
        policyExecutor.shutdown()
        super.onDestroy()
    }

    private fun stopWork() {
        mainHandler.removeCallbacksAndMessages(null)
        if (::worker.isInitialized) {
            worker.removeCallbacksAndMessages(null)
            worker.post { network.stop() }
        }
        evalPending.set(false)
    }

    companion object {
        private const val TAG = "EscA11y"

        /** While a guarded app, a browser or a closed app is in front. */
        private const val WATCHDOG_FAST_MS = 1_000L

        /** Otherwise: nothing on screen needs watching closely. */
        private const val WATCHDOG_SLOW_MS = 5_000L
        private const val MIN_EVAL_GAP_MS = 120L
        private const val SYSTEM_UI_WINDOW_MS = 1_500L
        private const val HOME_AFTER_BACK_MS = 150L
        private const val MONOTONIC_TICK_MS = 60_000L

        @Volatile
        var isRunning: Boolean = false

        private const val DEBUG_FRIEND_SEND = "app.esc.hell.DEBUG_FRIEND_SEND"

        /** The connected service, for sending WhatsApp messages to the friend. */
        @Volatile
        var instance: EscAccessibilityService? = null
            private set
    }
}
