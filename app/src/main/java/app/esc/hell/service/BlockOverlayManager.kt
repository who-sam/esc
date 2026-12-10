package app.esc.hell.service

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.widget.FrameLayout
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.esc.hell.data.EscRepository
import app.esc.hell.model.ThemePreference
import app.esc.hell.ui.overlay.NoticeStats
import app.esc.hell.ui.overlay.NoticeOverlayScreen
import app.esc.hell.ui.theme.EscTheme
import kotlinx.coroutines.flow.MutableStateFlow

enum class OverlayAlertKind {
    /** Short-lived notice after esc backed out of a page or app that would weaken protection. */
    NOTICE,

    /** esc closed blocked content. Stays until dismissed; offers the urge helper. */
    CONTENT_BLOCKED
}

data class OverlayPayload(
    val packageName: String,
    val appLabel: String,
    val alertKind: OverlayAlertKind,
    val alertReason: String = "",
    val alertTitle: String = "",
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    /** Show a Qur'an verse on the notice (the user's "Islamic reminders" setting). */
    val islamic: Boolean = false,
    val nonce: Long = System.nanoTime()
)

interface OverlayActionListener {
    fun onOpenUrgeHelp()
    fun onDismissNotice()
}

/**
 * Hosts a full-screen TYPE_ACCESSIBILITY_OVERLAY notice above app activities.
 */
class BlockOverlayManager(
    private val context: Context,
    private val listener: OverlayActionListener
) : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner, OnBackPressedDispatcherOwner {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()
    private val handler = Handler(Looper.getMainLooper())
    private var isLifecycleCreated = false

    private var rootContainer: OverlayRootView? = null
    private val payloadFlow = MutableStateFlow<OverlayPayload?>(null)

    private val autoDismiss = Runnable { listener.onDismissNotice() }

    @Volatile
    var isShowing: Boolean = false
        private set

    val currentPackage: String? get() = payloadFlow.value?.packageName
    val currentAlertKind: OverlayAlertKind? get() = payloadFlow.value?.alertKind

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    override val onBackPressedDispatcher = OnBackPressedDispatcher { handleBack() }

    private fun handleBack() {
        if (payloadFlow.value != null) listener.onDismissNotice()
    }

    private inner class OverlayRootView(ctx: Context) : FrameLayout(ctx) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) handleBack()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }

    /** Shows [payload], replacing any notice already on screen, and restarts its auto-dismiss timer. */
    fun showOrUpdate(payload: OverlayPayload) {
        payloadFlow.value = payload
        handler.removeCallbacks(autoDismiss)
        handler.postDelayed(autoDismiss, displayDurationFor(payload.alertKind))

        if (isShowing && rootContainer != null) return
        attach()
    }

    private fun attach() {
        ensureCreated()

        val composeView = ComposeView(context).apply {
            setViewTreeLifecycleOwner(this@BlockOverlayManager)
            setViewTreeSavedStateRegistryOwner(this@BlockOverlayManager)
            setViewTreeViewModelStoreOwner(this@BlockOverlayManager)
            setContent {
                val active by payloadFlow.collectAsState()
                val current = active ?: return@setContent
                CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides this@BlockOverlayManager) {
                    EscTheme(themePreference = current.themePreference) {
                        NoticeOverlayScreen(
                            payload = current,
                            onDismiss = { listener.onDismissNotice() },
                            onRideItOut = { listener.onOpenUrgeHelp() },
                            stats = remember(current.nonce) { currentStats() }
                        )
                    }
                }
            }
        }

        val container = OverlayRootView(context).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            addView(
                composeView,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            )
            setViewTreeLifecycleOwner(this@BlockOverlayManager)
            setViewTreeSavedStateRegistryOwner(this@BlockOverlayManager)
            setViewTreeViewModelStoreOwner(this@BlockOverlayManager)
        }

        try {
            windowManager.addView(container, createFullScreenParams())
            rootContainer = container
            isShowing = true
            container.requestFocus()
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach overlay", e)
            rootContainer = null
            isShowing = false
        }
    }

    /**
     * How long a notice stays up. The base time already covers the tap guard. People who asked the
     * system for longer timeouts (Accessibility > Time to take action) get theirs.
     */
    private fun displayDurationFor(kind: OverlayAlertKind): Long {
        val base = if (kind == OverlayAlertKind.CONTENT_BLOCKED) CONTENT_NOTICE_DURATION_MS else NOTICE_DURATION_MS
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return base
        val am = context.getSystemService(AccessibilityManager::class.java) ?: return base
        return am.getRecommendedTimeoutMillis(
            base.toInt(),
            AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS
        ).toLong().coerceAtLeast(base)
    }

    /** The streak line for the notice, from the in-memory state (no disk access). Null when off. */
    private fun currentStats(): NoticeStats? = runCatching {
        val state = EscRepository.getInstance(context).state.value
        val p = state.protection
        if (!p.active && p.cleanSinceMs <= 0L) return@runCatching null
        NoticeStats(cleanDays = p.currentStreakDays(), urgesRidden = state.lifetime.urgesResisted)
    }.getOrNull()

    fun refreshLayoutBounds() {
        val container = rootContainer ?: return
        if (!isShowing) return
        try {
            windowManager.updateViewLayout(container, createFullScreenParams())
        } catch (e: Exception) {
            Log.w(TAG, "Failed to refresh overlay bounds", e)
        }
    }

    fun hide() {
        handler.removeCallbacks(autoDismiss)
        val container = rootContainer
        if (container == null) {
            isShowing = false
            payloadFlow.value = null
            return
        }
        try {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            windowManager.removeViewImmediate(container)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to remove overlay", e)
        } finally {
            rootContainer = null
            isShowing = false
            payloadFlow.value = null
        }
    }

    fun destroy() {
        hide()
        if (isLifecycleCreated) {
            try {
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            } catch (_: Exception) {
            }
            store.clear()
            isLifecycleCreated = false
        }
    }

    private fun ensureCreated() {
        if (!isLifecycleCreated) {
            savedStateRegistryController.performRestore(null)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            isLifecycleCreated = true
        }
    }

    private fun createFullScreenParams(): WindowManager.LayoutParams {
        val flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_SECURE or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED

        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            @Suppress("DEPRECATION")
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    companion object {
        private const val TAG = "BlockOverlayManager"
        // Long enough to read a title, a line and the streak, after the 700 ms tap guard.
        private const val NOTICE_DURATION_MS = 4_000L
        private const val CONTENT_NOTICE_DURATION_MS = 8_000L
    }
}
