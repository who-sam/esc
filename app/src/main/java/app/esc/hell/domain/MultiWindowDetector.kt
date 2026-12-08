package app.esc.hell.domain

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Pure snapshot of an AccessibilityWindowInfo so multi-window analysis is deterministic and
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
    val isPictureInPicture: Boolean = false,
    val windowId: Int = -1
) {
    val width: Int get() = (boundsRight - boundsLeft).coerceAtLeast(0)
    val height: Int get() = (boundsBottom - boundsTop).coerceAtLeast(0)
}

data class MultiWindowAnalysis(
    val visibleAppPackages: Set<String>,
    val blockedPackagesOnScreen: List<String>,
    val focusedPackage: String?,
    val isMultiWindowActive: Boolean,
    val isSplitScreenBypassAttempt: Boolean,
    val pipBlockedWindowIds: List<Int>,
    val reason: String
)

object MultiWindowDetector {
    const val TYPE_APPLICATION = AccessibilityWindowInfo.TYPE_APPLICATION
    const val TYPE_SPLIT_SCREEN_DIVIDER = AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER

    private const val FULL_WIDTH_RATIO = 0.85f
    private const val FULL_HEIGHT_RATIO = 0.80f

    val DEFAULT_SYSTEM_EXCLUDED_PACKAGES = setOf(
        "com.android.systemui",
        "com.android.intentresolver",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "android",
        "android.uid.system:1000",
        "com.google.android.gms",
        "com.google.android.webview",
        "com.samsung.android.app.cocktailbarservice",
        "com.miui.freeform",
        "com.oplus.exsystemservice"
    )

    fun captureSnapshots(windows: List<AccessibilityWindowInfo>?): List<WindowSnapshot> {
        if (windows.isNullOrEmpty()) return emptyList()
        val rect = Rect()
        val result = ArrayList<WindowSnapshot>(windows.size)
        for (w in windows) {
            try {
                val type = w.type
                // Only app windows and the split divider matter; skip IME/system/overlays (cheap).
                if (type != TYPE_APPLICATION && type != TYPE_SPLIT_SCREEN_DIVIDER) continue
                w.getBoundsInScreen(rect)
                val pkg = if (type == TYPE_APPLICATION) w.root?.packageName?.toString() else null
                result += WindowSnapshot(
                    packageName = pkg,
                    windowType = type,
                    boundsLeft = rect.left,
                    boundsTop = rect.top,
                    boundsRight = rect.right,
                    boundsBottom = rect.bottom,
                    isFocused = w.isFocused,
                    isActive = w.isActive,
                    isPictureInPicture = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        w.isInPictureInPictureMode,
                    windowId = w.id
                )
            } catch (_: Exception) {
                // Window vanished mid-traversal.
            }
        }
        return result
    }

    fun analyzeWindows(
        snapshots: List<WindowSnapshot>,
        displayWidth: Int,
        displayHeight: Int,
        ownPackageName: String,
        imePackages: Set<String>,
        excludedSystemPackages: Set<String> = DEFAULT_SYSTEM_EXCLUDED_PACKAGES,
        isPackageBlocked: (String) -> Boolean
    ): MultiWindowAnalysis {
        val hasSplitDivider = snapshots.any { it.windowType == TYPE_SPLIT_SCREEN_DIVIDER }

        val appWindows = snapshots.filter { w ->
            w.windowType == TYPE_APPLICATION &&
                !w.packageName.isNullOrBlank() &&
                w.packageName != ownPackageName &&
                w.packageName !in imePackages &&
                w.packageName !in excludedSystemPackages &&
                w.width > 0 && w.height > 0
        }

        val visiblePackages = linkedSetOf<String>()
        appWindows.forEach { w -> w.packageName?.let(visiblePackages::add) }

        val focusedPackage = (appWindows.firstOrNull { it.isFocused } ?: appWindows.firstOrNull { it.isActive })
            ?.packageName

        fun WindowSnapshot.isPartial(): Boolean {
            if (displayWidth <= 0 || displayHeight <= 0) return false
            // Compare against both orientations so a rotated display never looks "partial".
            val longSide = maxOf(displayWidth, displayHeight).toFloat()
            val shortSide = minOf(displayWidth, displayHeight).toFloat()
            val wLong = maxOf(width, height).toFloat()
            val wShort = minOf(width, height).toFloat()
            return wShort / shortSide < FULL_WIDTH_RATIO || wLong / longSide < FULL_HEIGHT_RATIO
        }

        val blockedCache = HashMap<String, Boolean>()
        val blockedWindows = appWindows.filter { w ->
            val pkg = w.packageName ?: return@filter false
            blockedCache.getOrPut(pkg) { isPackageBlocked(pkg) }
        }
        val blockedPackages = blockedWindows.mapNotNull { it.packageName }.distinct()

        val pipBlocked = blockedWindows.filter { it.isPictureInPicture }
        // Real multi-window evidence only: a split divider, a PiP window, or a blocked pane that is
        // partial while another app shares the screen. Plain app-switch transitions (two full
        // windows for a moment) are NOT multi-window.
        val blockedPartialBesideOther = visiblePackages.size >= 2 &&
            blockedWindows.any { it.isPartial() && !it.isPictureInPicture }
        val isMultiWindow = hasSplitDivider || pipBlocked.isNotEmpty() || blockedPartialBesideOther

        val reason = when {
            blockedPackages.isEmpty() -> "clear"
            pipBlocked.isNotEmpty() -> "pip_blocked_window"
            hasSplitDivider -> "split_screen_divider_with_blocked_app"
            blockedPartialBesideOther -> "partial_blocked_window_beside_other_app"
            else -> "fullscreen_blocked_app"
        }

        return MultiWindowAnalysis(
            visibleAppPackages = visiblePackages,
            blockedPackagesOnScreen = blockedPackages,
            focusedPackage = focusedPackage,
            isMultiWindowActive = isMultiWindow,
            isSplitScreenBypassAttempt = isMultiWindow && blockedPackages.isNotEmpty(),
            pipBlockedWindowIds = pipBlocked.map { it.windowId },
            reason = reason
        )
    }
}
