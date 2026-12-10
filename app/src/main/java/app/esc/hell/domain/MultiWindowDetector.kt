package app.esc.hell.domain

import android.graphics.Rect
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Pure snapshot of an AccessibilityWindowInfo, so window handling is deterministic and
 * unit-testable on the JVM.
 */
data class WindowSnapshot(
    val packageName: String?,
    val windowType: Int,
    val boundsLeft: Int,
    val boundsTop: Int,
    val boundsRight: Int,
    val boundsBottom: Int,
    val isFocused: Boolean,
    val isActive: Boolean,
    val windowId: Int = -1,
    val displayId: Int = Display.DEFAULT_DISPLAY
)

/** What the guard does to get a screen out of the way. */
enum class GuardAction {
    /** BACK: closes the page, keeps the app (only when BACK reaches the offending window). */
    BACK,

    /** HOME: leaves the app. Used when BACK would land in another window or display. */
    HOME,

    /** BACK, then HOME a moment later: a guarded Settings page can't be reopened from its parent. */
    BACK_THEN_HOME
}

object MultiWindowDetector {
    const val TYPE_APPLICATION = AccessibilityWindowInfo.TYPE_APPLICATION

    /** A snapshot of [window], whose root is [root] (fetched once by the caller). */
    fun snapshotOf(window: AccessibilityWindowInfo, root: AccessibilityNodeInfo?, displayId: Int): WindowSnapshot? = try {
        val rect = Rect()
        window.getBoundsInScreen(rect)
        WindowSnapshot(
            packageName = root?.packageName?.toString(),
            windowType = window.type,
            boundsLeft = rect.left,
            boundsTop = rect.top,
            boundsRight = rect.right,
            boundsBottom = rect.bottom,
            isFocused = window.isFocused,
            isActive = window.isActive,
            windowId = window.id,
            displayId = displayId
        )
    } catch (_: Exception) {
        null // Window vanished mid-traversal.
    }

    /** Snapshots of the app windows on screen; IME, system and overlay windows are skipped. */
    fun captureSnapshots(windows: List<AccessibilityWindowInfo>?): List<WindowSnapshot> =
        windows.orEmpty().mapNotNull { w ->
            if (runCatching { w.type }.getOrNull() != TYPE_APPLICATION) return@mapNotNull null
            snapshotOf(w, runCatching { w.root }.getOrNull(), Display.DEFAULT_DISPLAY)
        }

    /** Packages of the app windows in [snapshots]. */
    fun appPackages(snapshots: List<WindowSnapshot>): Set<String> =
        snapshots.asSequence().filter { it.windowType == TYPE_APPLICATION }.mapNotNull { it.packageName }.toSet()

    /** More than one app window shares a display (split screen, pop-up or desktop windows). */
    fun isMultiWindow(snapshots: List<WindowSnapshot>): Boolean =
        snapshots.filter { it.windowType == TYPE_APPLICATION }.groupBy { it.displayId }.values.any { it.size > 1 }

    /**
     * True when a BACK press reaches [target]: it is on the main display and is the focused
     * window, or the only app window there. Global actions go to the focused window of the main
     * display, so in split screen BACK may close the other app instead.
     */
    fun backReaches(target: WindowSnapshot, snapshots: List<WindowSnapshot>): Boolean {
        if (target.displayId != Display.DEFAULT_DISPLAY) return false
        val apps = snapshots.filter { it.windowType == TYPE_APPLICATION && it.displayId == Display.DEFAULT_DISPLAY }
        if (apps.size <= 1) return true
        return target.isFocused || (target.isActive && apps.none { it.isFocused })
    }

    /**
     * How to close [target]: [preferred] when BACK reaches it, otherwise HOME (it also leaves split
     * screen and windows on other displays behind the launcher).
     */
    fun actionFor(target: WindowSnapshot?, snapshots: List<WindowSnapshot>, preferred: GuardAction): GuardAction = when {
        preferred == GuardAction.HOME -> GuardAction.HOME
        target == null -> preferred
        backReaches(target, snapshots) -> preferred
        else -> GuardAction.HOME
    }
}
