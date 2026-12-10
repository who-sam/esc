package app.esc.hell.service

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import app.esc.hell.domain.MultiWindowDetector
import app.esc.hell.domain.NodeScan
import app.esc.hell.domain.ScreenScanner
import app.esc.hell.domain.WindowSnapshot

/**
 * One window on screen during one evaluation. Its root and its scan are fetched at most once
 * (each is a binder round trip, the scan many of them).
 */
internal class LiveWindow(val info: AccessibilityWindowInfo, val displayId: Int) {
    val type: Int = runCatching { info.type }.getOrDefault(-1)
    val isApp: Boolean get() = type == MultiWindowDetector.TYPE_APPLICATION

    val root: AccessibilityNodeInfo? by lazy(LazyThreadSafetyMode.NONE) { runCatching { info.root }.getOrNull() }
    val packageName: String? by lazy(LazyThreadSafetyMode.NONE) { runCatching { root?.packageName?.toString() }.getOrNull() }
    val snapshot: WindowSnapshot? by lazy(LazyThreadSafetyMode.NONE) { MultiWindowDetector.snapshotOf(info, root, displayId) }

    private var scanned: NodeScan? = null
    private var scannedNodes = 0

    /** The window's texts and view IDs, walking at most [maxNodes] nodes (cached for larger limits). */
    fun scan(maxNodes: Int = 260): NodeScan {
        scanned?.let { if (scannedNodes >= maxNodes) return it }
        return ScreenScanner.scan(root, maxNodes).also {
            scanned = it
            scannedNodes = maxNodes
        }
    }
}

/**
 * Every window the guard can see, fetched once per evaluation. On Android 11+ that includes other
 * displays (a connected monitor, desktop windows), which `getWindows()` leaves out.
 */
internal class GuardScreen private constructor(val windows: List<LiveWindow>) {

    val appWindows: List<LiveWindow> by lazy(LazyThreadSafetyMode.NONE) { windows.filter { it.isApp && it.packageName != null } }
    val snapshots: List<WindowSnapshot> by lazy(LazyThreadSafetyMode.NONE) { appWindows.mapNotNull { it.snapshot } }
    val appPackages: Set<String> by lazy(LazyThreadSafetyMode.NONE) { appWindows.mapNotNull { it.packageName }.toSet() }

    fun appWindowsOf(pkg: String): List<LiveWindow> = appWindows.filter { it.packageName == pkg }

    /** Windows of [packages] of any type (System UI's power menu is not an app window). */
    fun windowsOf(packages: Set<String>): List<LiveWindow> = windows.filter { it.packageName in packages }

    /** Merged scan of every app window of [pkg]. */
    fun scanApp(pkg: String, maxNodes: Int = 260): NodeScan =
        appWindowsOf(pkg).fold(NodeScan.EMPTY) { acc, w -> acc + w.scan(maxNodes) }

    companion object {
        fun read(service: AccessibilityService): GuardScreen {
            val list = ArrayList<LiveWindow>()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val perDisplay = runCatching { service.windowsOnAllDisplays }.getOrNull()
                if (perDisplay != null) {
                    for (i in 0 until perDisplay.size()) {
                        val displayId = perDisplay.keyAt(i)
                        perDisplay.valueAt(i)?.forEach { list += LiveWindow(it, displayId) }
                    }
                }
            }
            if (list.isEmpty()) {
                runCatching { service.windows }.getOrNull()?.forEach { list += LiveWindow(it, Display.DEFAULT_DISPLAY) }
            }
            return GuardScreen(list)
        }
    }
}
