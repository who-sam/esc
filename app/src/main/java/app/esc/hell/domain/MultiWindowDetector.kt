package app.esc.hell.domain

import android.graphics.Rect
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
    val windowId: Int = -1
)

object MultiWindowDetector {
    const val TYPE_APPLICATION = AccessibilityWindowInfo.TYPE_APPLICATION

    /** Snapshots of the app windows on screen; IME, system and overlay windows are skipped. */
    fun captureSnapshots(windows: List<AccessibilityWindowInfo>?): List<WindowSnapshot> {
        if (windows.isNullOrEmpty()) return emptyList()
        val rect = Rect()
        val result = ArrayList<WindowSnapshot>(windows.size)
        for (w in windows) {
            try {
                if (w.type != TYPE_APPLICATION) continue
                w.getBoundsInScreen(rect)
                result += WindowSnapshot(
                    packageName = w.root?.packageName?.toString(),
                    windowType = TYPE_APPLICATION,
                    boundsLeft = rect.left,
                    boundsTop = rect.top,
                    boundsRight = rect.right,
                    boundsBottom = rect.bottom,
                    isFocused = w.isFocused,
                    isActive = w.isActive,
                    windowId = w.id
                )
            } catch (_: Exception) {
                // Window vanished mid-traversal.
            }
        }
        return result
    }
}
