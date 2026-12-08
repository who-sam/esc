package app.esc.hell.service

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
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
import app.esc.hell.data.PinCheck
import app.esc.hell.model.BlockSource
import app.esc.hell.model.PinLockout
import app.esc.hell.model.StrictnessMode
import app.esc.hell.model.ThemePreference
import app.esc.hell.ui.overlay.BlockOverlayScreen
import app.esc.hell.ui.overlay.NoticeOverlayScreen
import app.esc.hell.ui.theme.EscTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class OverlayAlertKind {
    /** A blocked app is on screen: unlock UI (PIN / friction) or strict countdown. */
    STANDARD_BLOCK,

    /** Short-lived notice after esc collapsed split-screen / PiP. Auto-dismisses. */
    SPLIT_SCREEN_INTERCEPTED,

    /** Short-lived notice after esc backed out of a settings page that would disable it. */
    TAMPER_INTERCEPTED,

    /** esc closed blocked content. Stays until dismissed; offers the urge helper. */
    CONTENT_BLOCKED
}

data class OverlayPayload(
    val packageName: String,
    val appLabel: String,
    val appIcon: ImageBitmap? = null,
    val strictness: StrictnessMode,
    val source: BlockSource,
    val sourceLabel: String,
    val remainingMs: Long?,
    val totalMs: Long? = null,
    val alertKind: OverlayAlertKind,
    val alertReason: String = "",
    val alertTitle: String = "",
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val nonce: Long = System.nanoTime()
)

interface OverlayActionListener {
    fun onVerifyPin(packageName: String, pin: String): PinCheck
    fun onFrictionCompleted(packageName: String)
    fun onOpenUrgeHelp()
    fun onGoHome(packageName: String, countAsWalkAway: Boolean)
    fun onDismissNotice()
}

/**
 * Hosts a full-screen TYPE_ACCESSIBILITY_OVERLAY above split panes, PiP and app activities.
 */
class BlockOverlayManager(
    private val context: Context,
    private val listener: OverlayActionListener,
    private val pinLockout: StateFlow<PinLockout>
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
        val p = payloadFlow.value ?: return
        if (p.alertKind == OverlayAlertKind.STANDARD_BLOCK) {
            listener.onGoHome(p.packageName, countAsWalkAway = true)
        } else {
            listener.onDismissNotice()
        }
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

    /**
     * Shows [payload] or refreshes the one already on screen.
     * Returns true when this is a *new* block for a package (used for stats).
     */
    fun showOrUpdate(payload: OverlayPayload): Boolean {
        val existing = payloadFlow.value
        if (isShowing && existing != null &&
            existing.packageName == payload.packageName &&
            existing.alertKind == payload.alertKind &&
            existing.strictness == payload.strictness
        ) {
            // Keep nonce so typing / cooldown state survives refreshes.
            payloadFlow.value = existing.copy(
                remainingMs = payload.remainingMs,
                totalMs = payload.totalMs,
                sourceLabel = payload.sourceLabel,
                source = payload.source,
                themePreference = payload.themePreference
            )
            return false
        }

        payloadFlow.value = payload
        handler.removeCallbacks(autoDismiss)
        if (payload.alertKind != OverlayAlertKind.STANDARD_BLOCK) {
            val duration = if (payload.alertKind == OverlayAlertKind.CONTENT_BLOCKED) CONTENT_NOTICE_DURATION_MS else NOTICE_DURATION_MS
            handler.postDelayed(autoDismiss, duration)
        }

        if (isShowing && rootContainer != null) return existing?.packageName != payload.packageName
        attach()
        return true
    }

    private fun attach() {
        ensureCreated()

        val composeView = ComposeView(context).apply {
            setViewTreeLifecycleOwner(this@BlockOverlayManager)
            setViewTreeSavedStateRegistryOwner(this@BlockOverlayManager)
            setViewTreeViewModelStoreOwner(this@BlockOverlayManager)
            setContent {
                val active by payloadFlow.collectAsState()
                val lockout by pinLockout.collectAsState()
                val current = active ?: return@setContent
                CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides this@BlockOverlayManager) {
                    EscTheme(themePreference = current.themePreference) {
                        if (current.alertKind == OverlayAlertKind.STANDARD_BLOCK) {
                            BlockOverlayScreen(
                                payload = current,
                                lockout = lockout,
                                onVerifyPin = { pin -> listener.onVerifyPin(current.packageName, pin) },
                                onFrictionCompleted = { listener.onFrictionCompleted(current.packageName) },
                                onGoHome = { listener.onGoHome(current.packageName, countAsWalkAway = true) }
                            )
                        } else {
                            NoticeOverlayScreen(
                                payload = current,
                                onDismiss = { listener.onDismissNotice() },
                                onRideItOut = { listener.onOpenUrgeHelp() }
                            )
                        }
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
        private const val NOTICE_DURATION_MS = 2_600L
        private const val CONTENT_NOTICE_DURATION_MS = 8_000L
    }
}
