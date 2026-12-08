package app.esc.hell

import app.esc.hell.domain.MultiWindowDetector
import app.esc.hell.domain.TamperGuardDetector
import app.esc.hell.domain.WindowSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiWindowDetectorTest {

    private val blocked = setOf("com.instagram.android", "com.google.android.youtube")

    @Test
    fun detectsUnfocusedBlockedAppInSplitScreenWithDivider() {
        // 1080x2400 phone: Top pane is blocked Instagram (unfocused), bottom pane is unlocked Notes (focused)
        val windows = listOf(
            WindowSnapshot(
                packageName = "com.instagram.android",
                windowType = MultiWindowDetector.TYPE_APPLICATION,
                boundsLeft = 0, boundsTop = 0, boundsRight = 1080, boundsBottom = 1150,
                isFocused = false, isActive = false
            ),
            WindowSnapshot(
                packageName = null,
                windowType = MultiWindowDetector.TYPE_SPLIT_SCREEN_DIVIDER,
                boundsLeft = 0, boundsTop = 1150, boundsRight = 1080, boundsBottom = 1180,
                isFocused = false, isActive = false
            ),
            WindowSnapshot(
                packageName = "com.example.notes",
                windowType = MultiWindowDetector.TYPE_APPLICATION,
                boundsLeft = 0, boundsTop = 1180, boundsRight = 1080, boundsBottom = 2400,
                isFocused = true, isActive = true
            )
        )

        val analysis = MultiWindowDetector.analyzeWindows(
            snapshots = windows,
            displayWidth = 1080,
            displayHeight = 2400,
            ownPackageName = "app.esc.hell",
            imePackages = setOf("com.google.android.inputmethod.latin"),
            isPackageBlocked = { it in blocked }
        )

        assertTrue(analysis.isMultiWindowActive)
        assertTrue(analysis.isSplitScreenBypassAttempt)
        assertEquals(listOf("com.instagram.android"), analysis.blockedPackagesOnScreen)
    }

    @Test
    fun detectsFloatingPopupWindowWithoutDivider() {
        // Samsung Pop-up View / Xiaomi Floating Window / PiP covering small box without divider
        val windows = listOf(
            WindowSnapshot(
                packageName = "com.android.launcher3",
                windowType = MultiWindowDetector.TYPE_APPLICATION,
                boundsLeft = 0, boundsTop = 0, boundsRight = 1080, boundsBottom = 2400,
                isFocused = true, isActive = true
            ),
            WindowSnapshot(
                packageName = "com.google.android.youtube",
                windowType = MultiWindowDetector.TYPE_APPLICATION,
                boundsLeft = 200, boundsTop = 300, boundsRight = 900, boundsBottom = 1100,
                isFocused = false, isActive = false
            )
        )

        val analysis = MultiWindowDetector.analyzeWindows(
            snapshots = windows,
            displayWidth = 1080,
            displayHeight = 2400,
            ownPackageName = "app.esc.hell",
            imePackages = emptySet(),
            isPackageBlocked = { it in blocked }
        )

        assertTrue(analysis.isMultiWindowActive)
        assertTrue(analysis.isSplitScreenBypassAttempt)
        assertEquals(listOf("com.google.android.youtube"), analysis.blockedPackagesOnScreen)
    }

    @Test
    fun allowsNormalFullScreenUnlockedApp() {
        val windows = listOf(
            WindowSnapshot(
                packageName = "com.example.calendar",
                windowType = MultiWindowDetector.TYPE_APPLICATION,
                boundsLeft = 0, boundsTop = 0, boundsRight = 1080, boundsBottom = 2340,
                isFocused = true, isActive = true
            )
        )

        val analysis = MultiWindowDetector.analyzeWindows(
            snapshots = windows,
            displayWidth = 1080,
            displayHeight = 2400,
            ownPackageName = "app.esc.hell",
            imePackages = emptySet(),
            isPackageBlocked = { it in blocked }
        )

        assertFalse(analysis.isMultiWindowActive)
        assertFalse(analysis.isSplitScreenBypassAttempt)
        assertTrue(analysis.blockedPackagesOnScreen.isEmpty())
    }

    @Test
    fun tamperGuardDoesNotFalseTriggerOnDescriptionOrScreenWords() {
        val benign = TamperGuardDetector.evaluateScreen(
            packageName = "com.android.settings",
            className = "com.android.settings.SubSettings",
            visibleTexts = listOf("Display", "Screen timeout", "Description", "Force stop")
        )
        assertFalse(benign.isTamperAttempt)

        val realTamper = TamperGuardDetector.evaluateScreen(
            packageName = "com.android.settings",
            className = "com.android.settings.applications.InstalledAppDetails",
            visibleTexts = listOf("App info", "esc", "Force stop", "Uninstall")
        )
        assertTrue(realTamper.isTamperAttempt)
    }

    @Test
    fun appSwitchTransitionIsNotMultiWindow() {
        // Leaving a blocked app: launcher + blocked app both full-screen for a frame.
        val windows = listOf(
            WindowSnapshot("com.google.android.apps.nexuslauncher", MultiWindowDetector.TYPE_APPLICATION, 0, 0, 1080, 2424, true, true),
            WindowSnapshot("com.instagram.android", MultiWindowDetector.TYPE_APPLICATION, 0, 0, 1080, 2424, false, false)
        )
        val analysis = MultiWindowDetector.analyzeWindows(
            snapshots = windows, displayWidth = 1080, displayHeight = 2424,
            ownPackageName = "app.esc.hell", imePackages = emptySet(),
            isPackageBlocked = { it in blocked }
        )
        assertFalse(analysis.isSplitScreenBypassAttempt)
        assertEquals(listOf("com.instagram.android"), analysis.blockedPackagesOnScreen)
    }

    @Test
    fun landscapeFullScreenIsNotPartial() {
        val windows = listOf(
            WindowSnapshot("com.google.android.youtube", MultiWindowDetector.TYPE_APPLICATION, 0, 0, 2424, 1080, true, true),
            WindowSnapshot("com.example.notes", MultiWindowDetector.TYPE_APPLICATION, 0, 0, 2424, 1080, false, false)
        )
        val analysis = MultiWindowDetector.analyzeWindows(
            snapshots = windows, displayWidth = 1080, displayHeight = 2424,
            ownPackageName = "app.esc.hell", imePackages = emptySet(),
            isPackageBlocked = { it in blocked }
        )
        assertFalse(analysis.isSplitScreenBypassAttempt)
    }

    @Test
    fun pipWindowIsMultiWindow() {
        val windows = listOf(
            WindowSnapshot("com.google.android.youtube", MultiWindowDetector.TYPE_APPLICATION, 600, 1600, 1040, 1850, false, false, isPictureInPicture = true, windowId = 7)
        )
        val analysis = MultiWindowDetector.analyzeWindows(
            snapshots = windows, displayWidth = 1080, displayHeight = 2424,
            ownPackageName = "app.esc.hell", imePackages = emptySet(),
            isPackageBlocked = { it in blocked }
        )
        assertTrue(analysis.isSplitScreenBypassAttempt)
        assertEquals(listOf(7), analysis.pipBlockedWindowIds)
    }

    @Test
    fun tamperGuardAllowsSetupAndListsButBlocksDangerousPages() {
        // Activating device admin is allowed; deactivating is not.
        assertFalse(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("esc", "Activate this device admin app", "Cancel")).isTamperAttempt)
        assertTrue(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("esc", "Deactivate this device admin app", "Cancel")).isTamperAttempt)
        // App list containing esc is fine.
        assertFalse(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("All apps", "Chrome", "esc", "Gmail")).isTamperAttempt)
        // esc's accessibility page.
        assertTrue(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("esc", "Use esc", "esc shortcut")).isTamperAttempt)
        // Uninstall dialog.
        assertTrue(TamperGuardDetector.evaluateScreen("com.google.android.packageinstaller", listOf("esc", "Do you want to uninstall this app?", "Cancel", "OK")).isTamperAttempt)
        // Another app's App info page.
        assertFalse(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("App info", "Chrome", "Force stop", "Uninstall")).isTamperAttempt)
        // Words that merely contain "esc".
        assertFalse(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("Escape key", "Description", "Force stop")).isTamperAttempt)
        // Date & time only during strict.
        assertFalse(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("Date & time", "Set time automatically")).isTamperAttempt)
        assertTrue(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("Date & time", "Set time automatically"), strictActive = true).isTamperAttempt)
    }
}
