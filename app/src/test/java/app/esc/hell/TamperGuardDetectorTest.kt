package app.esc.hell

import app.esc.hell.domain.EditableField
import app.esc.hell.domain.GuardAction
import app.esc.hell.domain.GuardReason
import app.esc.hell.domain.GuardRepair
import app.esc.hell.domain.MultiWindowDetector
import app.esc.hell.domain.NodeScan
import app.esc.hell.domain.PhraseBook
import app.esc.hell.domain.TamperCheckResult
import app.esc.hell.domain.TamperGuardDetector
import app.esc.hell.domain.WindowSnapshot
import app.esc.hell.model.TamperKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TamperGuardDetectorTest {

    private val settings = "com.android.settings"

    /** The contract overload, as the guard calls it. */
    private fun screen(
        texts: List<String>,
        pkg: String = settings,
        ids: Map<String, String> = emptyMap(),
        stale: Boolean = false,
        active: Boolean = true,
        title: String? = null,
        phrases: PhraseBook = PhraseBook.ENGLISH,
        repairs: Set<GuardRepair> = emptySet(),
        blockInstalls: Boolean = false
    ): TamperCheckResult = TamperGuardDetector.evaluateScreen(
        packageName = pkg,
        visibleTexts = texts,
        viewIds = ids,
        phrases = phrases,
        stale = stale,
        protectionActive = active,
        pageTitle = title,
        blockInstalls = blockInstalls,
        repairs = repairs
    )

    private fun TamperCheckResult.reason(): GuardReason? = guardReason

    @Test
    fun tamperGuardDoesNotFalseTriggerOnDescriptionOrScreenWords() {
        val benign = TamperGuardDetector.evaluateScreen(
            packageName = settings,
            className = "com.android.settings.SubSettings",
            visibleTexts = listOf("Display", "Screen timeout", "Description", "Force stop")
        )
        assertFalse(benign.isTamperAttempt)

        val realTamper = TamperGuardDetector.evaluateScreen(
            packageName = settings,
            className = "com.android.settings.applications.InstalledAppDetails",
            visibleTexts = listOf("App info", "esc", "Force stop", "Uninstall")
        )
        assertTrue(realTamper.isTamperAttempt)
        assertEquals(GuardReason.APP_INFO, realTamper.guardReason)
    }

    @Test
    fun tamperGuardAllowsSetupAndListsButBlocksDangerousPages() {
        // Activating device admin is allowed; deactivating is not.
        assertFalse(TamperGuardDetector.evaluateScreen(settings, listOf("esc", "Activate this device admin app", "Cancel")).isTamperAttempt)
        assertTrue(TamperGuardDetector.evaluateScreen(settings, listOf("esc", "Deactivate this device admin app", "Cancel")).isTamperAttempt)
        // esc lock's own deactivation warning, with Settings in a language the phrase book lacks.
        val warning = app.esc.link.LockProtocol.ADMIN_WARNING_TEXT
        assertTrue(TamperGuardDetector.evaluateScreen(settings, listOf(warning, "إلغاء", "حسنًا")).isTamperAttempt)
        // esc lock (the separate admin app) is guarded like esc: its deactivation, App info and uninstall dialog.
        assertTrue(TamperGuardDetector.evaluateScreen(settings, listOf("esc lock", "Deactivate this device admin app", "Cancel")).isTamperAttempt)
        assertFalse(TamperGuardDetector.evaluateScreen(settings, listOf("esc lock", "Activate this device admin app", "Cancel")).isTamperAttempt)
        assertEquals(
            GuardReason.APP_INFO,
            TamperGuardDetector.evaluateScreen(settings, listOf("App info", "esc lock", "Force stop", "Uninstall")).guardReason
        )
        assertTrue(TamperGuardDetector.evaluateScreen("com.google.android.packageinstaller", listOf("esc lock", "Do you want to uninstall this app?", "Cancel", "OK")).isTamperAttempt)
        // App list containing esc is fine.
        assertFalse(TamperGuardDetector.evaluateScreen(settings, listOf("All apps", "Chrome", "esc", "Gmail")).isTamperAttempt)
        // esc's accessibility page.
        assertTrue(TamperGuardDetector.evaluateScreen(settings, listOf("esc", "Use esc", "esc shortcut")).isTamperAttempt)
        // Uninstall dialog.
        assertTrue(TamperGuardDetector.evaluateScreen("com.google.android.packageinstaller", listOf("esc", "Do you want to uninstall this app?", "Cancel", "OK")).isTamperAttempt)
        // Another app's App info page.
        assertFalse(TamperGuardDetector.evaluateScreen(settings, listOf("App info", "Chrome", "Force stop", "Uninstall")).isTamperAttempt)
        // Words that merely contain "esc".
        assertFalse(TamperGuardDetector.evaluateScreen(settings, listOf("Escape key", "Description", "Force stop")).isTamperAttempt)
        // Date & time only while protection is on.
        assertFalse(TamperGuardDetector.evaluateScreen(settings, listOf("Date & time", "Set time automatically")).isTamperAttempt)
        assertTrue(TamperGuardDetector.evaluateScreen(settings, listOf("Date & time", "Set time automatically"), protectionActive = true).isTamperAttempt)
        // esc's accessibility page, recognised by its service description alone.
        assertTrue(TamperGuardDetector.evaluateScreen(settings, listOf("Keeps blocked sites closed in Chrome and in other apps' search boxes, keeps other browsers closed, and stops protection from being switched off in Settings while it's on.")).isTamperAttempt)
    }

    // --- App info by view ID (any language) -------------------------------------------------------

    @Test
    fun appInfoForEscIsRecognisedByHeaderViewInAnyLanguage() {
        // Japanese App info: the phrase book has no Japanese, but the header view is the same everywhere.
        val ids = mapOf(
            "com.android.settings:id/entity_header_title" to "esc",
            "com.android.settings:id/button1" to "開く",
            "com.android.settings:id/button3" to "強制停止"
        )
        val texts = listOf("アプリ情報", "esc", "開く", "アンインストール", "強制停止")
        assertEquals(GuardReason.APP_INFO, screen(texts, ids = ids).reason())
        // Text-only, the unknown language would slip through: that's the gap the view ID closes.
        assertFalse(TamperGuardDetector.evaluateScreen(settings, texts, protectionActive = true).isTamperAttempt)
    }

    @Test
    fun appStoragePageForEscIsBlockedWithoutActionWords() {
        val ids = mapOf("com.android.settings:id/entity_header_title" to "esc")
        assertEquals(GuardReason.APP_INFO, screen(listOf("Speicher", "esc", "12 MB"), ids = ids).reason())
    }

    @Test
    fun otherAppsHeadersStayOpen() {
        val ids = mapOf(
            "com.android.settings:id/entity_header_title" to "Chrome",
            "com.android.settings:id/button3" to "Force stop"
        )
        assertFalse(screen(listOf("App info", "Chrome", "Force stop"), ids = ids).isTamperAttempt)
    }

    @Test
    fun escNotificationPageOpensOnlyDuringAVisitEscStarted() {
        val ids = mapOf("com.android.settings:id/entity_header_title" to "esc", "android:id/switch_widget" to "")
        val texts = listOf("esc", "All esc notifications", "Alerts")
        assertTrue(screen(texts, ids = ids).isTamperAttempt)
        assertFalse(screen(texts, ids = ids, repairs = setOf(GuardRepair.APP_NOTIFICATIONS)).isTamperAttempt)
        // The visit never opens App info itself: it has the action buttons.
        val appInfo = ids + ("com.android.settings:id/button2" to "Uninstall")
        assertTrue(screen(texts, ids = appInfo, repairs = setOf(GuardRepair.APP_NOTIFICATIONS)).isTamperAttempt)
    }

    @Test
    fun dialogPositiveButtonIsNotAnAppInfoAction() {
        // android:id/button1 is any dialog's OK button, not App info's action row.
        val ids = mapOf("com.android.settings:id/entity_header_title" to "esc", "android:id/button1" to "OK")
        assertFalse(screen(listOf("esc", "Allow notifications"), ids = ids, repairs = setOf(GuardRepair.APP_NOTIFICATIONS)).isTamperAttempt)
    }

    // --- Fail closed while the phrase book is stale ----------------------------------------------

    @Test
    fun unknownLanguagePageMentioningEscFailsClosedWhileStale() {
        val page = listOf("Accessibilité", "esc", "Raccourci", "Désactivé")
        assertFalse(screen(page).isTamperAttempt)
        assertEquals(GuardReason.STALE_PHRASES, screen(page, stale = true).reason())
        // Only while protection is on.
        assertFalse(screen(page, stale = true, active = false).isTamperAttempt)
        // Pages that don't mention esc stay open.
        assertFalse(screen(listOf("Affichage", "Luminosité"), stale = true).isTamperAttempt)
        // The installer is not a Settings page.
        assertFalse(screen(listOf("esc", "Mettre à jour"), pkg = "com.google.android.packageinstaller", stale = true).isTamperAttempt)
    }

    // --- New guarded pages (D3) -------------------------------------------------------------------

    @Test
    fun vpnConsentDialogIsClosedButDisconnectStaysOpen() {
        val vpn = TamperGuardDetector.VPN_DIALOGS
        val consent = listOf("Connection request", "SomeVPN wants to set up a VPN connection that allows it to monitor network traffic.", "Cancel", "OK")
        assertEquals(GuardReason.VPN_CONSENT, screen(consent, pkg = vpn).reason())
        // Unknown language: fail closed.
        assertTrue(screen(listOf("Verbindungsanfrage", "Abbrechen", "OK"), pkg = vpn).isTamperAttempt)
        // The dialog for a running VPN only disconnects it.
        assertFalse(screen(listOf("SomeVPN", "Session", "Duration", "Disconnect", "Cancel"), pkg = vpn).isTamperAttempt)
        assertFalse(screen(consent, pkg = vpn, active = false).isTamperAttempt)
    }

    @Test
    fun debuggingPromptIsRecognised() {
        assertTrue(TamperGuardDetector.isDebuggingPrompt(listOf("Allow USB debugging?", "The computer's RSA key fingerprint is:", "Allow")))
        assertTrue(TamperGuardDetector.isDebuggingPrompt(listOf("Allow wireless debugging on this network?")))
        assertEquals(GuardReason.DEBUGGING_PROMPT.code, TamperGuardDetector.evaluateSystemDialog(listOf("Allow USB debugging?")))
        assertEquals(GuardReason.SAFE_MODE.code, TamperGuardDetector.evaluateSystemDialog(listOf("Reboot to safe mode", "OK")))
        assertNull(TamperGuardDetector.evaluateSystemDialog(listOf("Power off", "Restart", "Screenshot")))
        assertNull(TamperGuardDetector.evaluateSystemDialog(listOf("USB charging this device", "Tap for more options")))
    }

    @Test
    fun accessibilityShortcutEditorListingEscIsClosed() {
        val editor = listOf("Edit shortcuts", "Hold volume keys", "esc", "TalkBack", "Magnification")
        assertEquals(GuardReason.ACCESSIBILITY_SHORTCUT, screen(editor).reason())
        // The same editor without esc in it stays open.
        assertFalse(screen(listOf("Edit shortcuts", "Hold volume keys", "TalkBack")).isTamperAttempt)
    }

    @Test
    fun wellbeingAndPermissionPagesMentioningEscAreClosed() {
        val pause = listOf("Pause esc?", "esc's notifications will be hidden until tomorrow.", "Cancel", "Pause app")
        assertEquals(GuardReason.APP_PAUSE, screen(pause, pkg = "com.google.android.apps.wellbeing").reason())
        assertFalse(screen(listOf("Dashboard", "Chrome", "YouTube"), pkg = "com.google.android.apps.wellbeing").isTamperAttempt)

        val perms = listOf("App permissions", "esc", "Notifications", "Pause app activity if unused")
        assertEquals(GuardReason.APP_PERMISSIONS, screen(perms, pkg = "com.google.android.permissioncontroller").reason())
        assertFalse(screen(perms, pkg = "com.google.android.permissioncontroller", active = false).isTamperAttempt)

        // The runtime prompt "Allow esc to send you notifications?" stays usable.
        val grant = mapOf("com.android.permissioncontroller:id/permission_allow_button" to "Allow")
        assertFalse(screen(listOf("Allow esc to send you notifications?", "Allow", "Don't allow"), pkg = "com.android.permissioncontroller", ids = grant).isTamperAttempt)
    }

    @Test
    fun advancedProtectionPageIsClosed() {
        assertEquals(GuardReason.ADVANCED_PROTECTION, screen(listOf("Advanced Protection", "Device protection"), title = "Advanced Protection").reason())
        // A row linking to it on the Security page stays open.
        assertFalse(screen(listOf("Security & privacy", "Advanced Protection", "Off"), title = "Security & privacy").isTamperAttempt)
        assertTrue(screen(listOf("Advanced Protection", "Turn on"), pkg = "com.google.android.gms").isTamperAttempt)
        assertFalse(screen(listOf("Google Account", "Security"), pkg = "com.google.android.gms").isTamperAttempt)
        val de = PhraseBook.ENGLISH.with(PhraseBook.Category.ADVANCED_PROTECTION, setOf("Erweiterter Schutz"))
        assertTrue(screen(listOf("Erweiterter Schutz"), title = "Erweiterter Schutz", phrases = de).isTamperAttempt)
    }

    @Test
    fun appLanguagePickerForChromeOrEscIsClosed() {
        assertEquals(GuardReason.APP_LANGUAGE, screen(listOf("App language", "Chrome", "System default", "Suggested", "All languages")).reason())
        assertEquals(GuardReason.APP_LANGUAGE, screen(listOf("App language", "esc", "System default")).reason())
        assertFalse(screen(listOf("App language", "Gmail", "System default")).isTamperAttempt)
        assertFalse(screen(listOf("App language", "Chrome", "System default"), active = false).isTamperAttempt)
    }

    // --- Repairs: the page that fixes a failing check stays open ---------------------------------

    @Test
    fun repairPagesOpenOnlyWhileTheirCheckFails() {
        val dns = listOf("Private DNS", "Private DNS provider hostname", "Save")
        assertEquals(GuardReason.PRIVATE_DNS, screen(dns).reason())
        assertFalse(screen(dns, repairs = setOf(GuardRepair.PRIVATE_DNS)).isTamperAttempt)

        val dev = listOf("Developer options", "USB debugging")
        assertTrue(screen(dev, repairs = setOf(GuardRepair.PRIVATE_DNS)).isTamperAttempt)
        assertFalse(screen(dev, repairs = setOf(GuardRepair.DEBUGGING)).isTamperAttempt)

        val vpn = listOf("VPN", "Add VPN", "Always-on VPN")
        assertFalse(screen(vpn, repairs = setOf(GuardRepair.VPN)).isTamperAttempt)
        // Factory reset never opens.
        assertTrue(screen(listOf("Erase all data (factory reset)"), repairs = GuardRepair.entries.toSet()).isTamperAttempt)
    }

    // --- Chrome pages in any language -------------------------------------------------------------

    @Test
    fun chromeSecureDnsFieldIsRecognisedWithoutLanguage() {
        val settingsScreen = NodeScan(
            texts = listOf("DNS sicuro", "Personalizzato"),
            viewIds = mapOf("com.android.chrome:id/custom_server" to ""),
            editableFields = listOf(EditableField("com.android.chrome:id/custom_server", null, "https://dns.example/dns-query"))
        )
        assertEquals(GuardReason.BROWSER_SECURE_DNS.code, TamperGuardDetector.evaluateBrowserScreen(settingsScreen))

        // The address bar holding a https:// address is an ordinary page.
        val page = NodeScan(
            texts = listOf("https://example.com"),
            viewIds = mapOf("com.android.chrome:id/url_bar" to "https://example.com"),
            editableFields = listOf(EditableField("com.android.chrome:id/url_bar", "https://example.com", null))
        )
        assertNull(TamperGuardDetector.evaluateBrowserScreen(page))

        // A web form field on a page (address bar present) stays usable.
        val form = page.copy(editableFields = page.editableFields + EditableField(null, "https://my.site", "Your website"))
        assertNull(TamperGuardDetector.evaluateBrowserScreen(form))
    }

    @Test
    fun chromeIncognitoIsRecognisedByViewId() {
        val ntp = NodeScan(viewIds = mapOf("com.android.chrome:id/new_tab_incognito_container" to "", "com.android.chrome:id/url_bar" to ""))
        assertEquals(GuardReason.INCOGNITO.code, TamperGuardDetector.evaluateBrowserScreen(ntp))
        assertEquals(GuardReason.INCOGNITO.code, TamperGuardDetector.evaluateBrowserScreen(NodeScan(texts = listOf("You’ve gone Incognito"))))
    }

    // --- Reasons -------------------------------------------------------------------------------------

    @Test
    fun everyReasonHasNeutralCopyAndAKind() {
        GuardReason.entries.forEach { r ->
            assertEquals(r, GuardReason.fromCode(r.code))
            assertTrue(r.label.isNotBlank() && r.noticeTitle.isNotBlank() && r.noticeText.isNotBlank())
            assertFalse("No em dashes in UI text: ${r.name}", (r.noticeTitle + r.noticeText).contains('—'))
        }
        assertEquals(TamperKind.APP_INFO, GuardReason.APP_INFO.kind)
        assertEquals(TamperKind.SAFE_MODE, GuardReason.SAFE_MODE.kind)
        assertNull(TamperCheckResult(false, "benign_settings_screen").guardReason)
    }

    @Test
    fun phraseBookTranslationsCoverEveryCategory() {
        PhraseBook.Category.entries.forEach { c ->
            assertTrue("English phrases for $c", PhraseBook.ENGLISH[c].isNotEmpty())
        }
        PhraseBook.Category.entries.filter { it != PhraseBook.Category.BROWSER_DNS && it != PhraseBook.Category.INCOGNITO }.forEach { c ->
            assertTrue("Resource names for $c", PhraseBook.KNOWN_RESOURCE_NAMES[c].orEmpty().isNotEmpty())
        }
        assertTrue(PhraseBook.TRANSLATION_SOURCES.getValue(PhraseBook.Category.DEACTIVATE).contains("Deactivate & uninstall"))
        val book = PhraseBook.EMPTY.with(PhraseBook.Category.VPN, setOf("  VPN‏ Hinzufügen "))
        assertEquals(setOf("vpn hinzufügen"), book.vpn)
        assertEquals(PhraseBook.ENGLISH, PhraseBook.ENGLISH + PhraseBook.EMPTY)
    }

    // --- Windows: split screen and other displays ---------------------------------------------

    private fun win(pkg: String, focused: Boolean, active: Boolean = focused, display: Int = 0, id: Int = pkg.hashCode()) =
        WindowSnapshot(pkg, MultiWindowDetector.TYPE_APPLICATION, 0, 0, 100, 100, focused, active, id, display)

    @Test
    fun backOnlyWhenItReachesTheOffendingWindow() {
        val settingsWin = win(settings, focused = false)
        val notes = win("com.example.notes", focused = true)
        val split = listOf(settingsWin, notes)
        assertTrue(MultiWindowDetector.isMultiWindow(split))
        assertEquals(GuardAction.HOME, MultiWindowDetector.actionFor(settingsWin, split, GuardAction.BACK))
        assertEquals(GuardAction.HOME, MultiWindowDetector.actionFor(settingsWin, split, GuardAction.BACK_THEN_HOME))
        assertEquals(GuardAction.BACK, MultiWindowDetector.actionFor(notes, split, GuardAction.BACK))

        val alone = listOf(win(settings, focused = false))
        assertEquals(GuardAction.BACK_THEN_HOME, MultiWindowDetector.actionFor(alone[0], alone, GuardAction.BACK_THEN_HOME))

        // A window on a connected display never gets BACK.
        val external = win("com.android.chrome", focused = true, display = 2)
        assertEquals(GuardAction.HOME, MultiWindowDetector.actionFor(external, listOf(external), GuardAction.BACK))
        assertFalse(MultiWindowDetector.isMultiWindow(listOf(external, win(settings, focused = true))))
        assertEquals(setOf("com.android.chrome", settings), MultiWindowDetector.appPackages(listOf(external, win(settings, focused = true))))
    }
}
