package app.esc.hell

import app.esc.hell.domain.TamperGuardDetector
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TamperGuardDetectorTest {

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
        // Date & time only while protection is on.
        assertFalse(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("Date & time", "Set time automatically")).isTamperAttempt)
        assertTrue(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("Date & time", "Set time automatically"), protectionActive = true).isTamperAttempt)
        // esc's accessibility page, recognised by its service description alone.
        assertTrue(TamperGuardDetector.evaluateScreen("com.android.settings", listOf("Keeps blocked sites closed in Chrome and in other apps' search boxes, keeps other browsers closed, and stops protection from being switched off in Settings while it's on.")).isTamperAttempt)
    }
}
