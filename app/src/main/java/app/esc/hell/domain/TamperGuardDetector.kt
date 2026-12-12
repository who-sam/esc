package app.esc.hell.domain

import app.esc.link.LockProtocol

data class TamperCheckResult(
    val isTamperAttempt: Boolean,
    val reason: String
) {
    /** The typed reason, when this is a tamper attempt. */
    val guardReason: GuardReason? get() = if (isTamperAttempt) GuardReason.fromCode(reason) else null
}

/**
 * A repair the user is making right now: the page that fixes a failing check stays open while the
 * check fails, because there is nothing left on it to weaken (the Private DNS page while the
 * family DNS is already off, developer options while debugging is already on, VPN settings while a
 * VPN is already up). [APP_NOTIFICATIONS] lets esc's own notification page open during a visit
 * esc started; App info for esc stays closed.
 */
enum class GuardRepair { PRIVATE_DNS, DEBUGGING, VPN, PROXY, APP_NOTIFICATIONS }

/**
 * Detects the system screens that could switch esc off or weaken protection: esc's own
 * accessibility page and shortcuts, esc's App-info / storage page, the uninstall dialog and
 * device-admin deactivation for esc, pausing esc in Digital Wellbeing or the permission controller,
 * and loophole pages (developer options, Private DNS, VPN and the VPN consent dialog, factory reset,
 * users, private space, Date & time, Advanced Protection, the per-app language picker). The
 * service only runs these checks while protection is on.
 *
 * Matching uses a [PhraseBook] (English plus the phone's own translations) and, where Android
 * exposes them, view IDs, which are the same in every language. While the phrase book is stale the
 * check fails closed: a guarded Settings page that mentions esc is treated as tampering.
 */
object TamperGuardDetector {

    val SETTINGS_PACKAGES = setOf(
        "com.android.settings",
        "com.google.android.settings",
        "com.samsung.accessibility",
        "com.samsung.android.settings",
        "com.miui.securitycenter",
        "com.coloros.safecenter",
        "com.oplus.safecenter"
    )

    val INSTALLER_PACKAGES = setOf(
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.oplus.packageinstaller"
    )

    /** The system VPN consent ("Connection request") and manage dialogs. */
    const val VPN_DIALOGS = "com.android.vpndialogs"

    /** Digital Wellbeing (pause app, app timers). */
    val WELLBEING_PACKAGES = setOf("com.google.android.apps.wellbeing", "com.samsung.android.forest")

    /** Permissions, unused-app hibernation. */
    val PERMISSION_PACKAGES = setOf("com.google.android.permissioncontroller", "com.android.permissioncontroller")

    /** Google Play services hosts the Advanced Protection page on some Pixels. */
    val ADVANCED_PROTECTION_HOSTS = setOf("com.google.android.gms")

    val MONITORED_PACKAGES: Set<String> =
        SETTINGS_PACKAGES + INSTALLER_PACKAGES + VPN_DIALOGS + WELLBEING_PACKAGES + PERMISSION_PACKAGES + ADVANCED_PROTECTION_HOSTS

    private val WHOLE_WORD_ESC = Regex("""(?<![\p{L}\p{N}_.])esc(?![\p{L}\p{N}_])""", RegexOption.IGNORE_CASE)

    /** The App-info action buttons (Open, Uninstall, Force stop...), the same in every language. */
    private val ACTION_BUTTON_ID = Regex("""^(?!android:)[\w.]+:id/button[1-4]$""")

    /** The runtime permission prompt ("Allow esc to send notifications?") stays usable. */
    private val GRANT_DIALOG_IDS = listOf(":id/grant_dialog", ":id/permission_allow_button", ":id/permission_allow_foreground_only_button")

    /** Chrome's Incognito new-tab page. */
    private val INCOGNITO_IDS = listOf(":id/new_tab_incognito_container", ":id/incognito_ntp_description")

    private const val CHROME_URL_BAR = ":id/url_bar"

    /**
     * A phrase unique to esc's accessibility-service description (strings.xml, not translated).
     * Keep in step with `accessibility_service_description`.
     */
    const val SERVICE_DESCRIPTION_MARKER = "keeps blocked sites closed in chrome"

    /**
     * A phrase unique to esc lock's own "deactivate device admin?" warning
     * (LockProtocol.ADMIN_WARNING_TEXT). esc lock writes that text itself, so it is the same in every
     * system language and needs no phrase book.
     */
    const val ADMIN_WARNING_MARKER = LockProtocol.ADMIN_WARNING_MARKER

    /** Labels and packages of esc and esc lock (its device admin, a separate app): both are guarded alike. */
    private val OWN_LABELS = setOf("esc", LockProtocol.LOCK_LABEL)

    private fun isOwnName(text: String, ownPackageName: String): Boolean {
        val t = text.trim()
        return OWN_LABELS.any { t.equals(it, ignoreCase = true) } ||
            t.equals(ownPackageName, ignoreCase = true) || t.equals(LockProtocol.LOCK_PACKAGE, ignoreCase = true)
    }

    fun isMonitoredPackage(packageName: String?): Boolean =
        packageName != null && packageName in MONITORED_PACKAGES

    private fun List<String>.norm() = map { PhraseBook.normalize(it) }
    private fun List<String>.anyContains(set: Set<String>) = any { t -> set.any { it.isNotEmpty() && t.contains(it) } }
    private fun List<String>.anyStartsWith(set: Set<String>) = any { t -> set.any { it.isNotEmpty() && t.startsWith(it) } }
    private fun List<String>.anyEquals(set: Set<String>) = any { it in set }

    /** Returns a reason if the visible Settings page is one of the loophole pages. */
    fun evaluateProtectionPages(
        texts: List<String>,
        phrases: PhraseBook = PhraseBook.ENGLISH,
        repairs: Set<GuardRepair> = emptySet()
    ): String? {
        val t = texts.norm()
        return when {
            GuardRepair.DEBUGGING !in repairs && t.anyContains(phrases.devOptions) -> GuardReason.DEVELOPER_OPTIONS.code
            GuardRepair.PRIVATE_DNS !in repairs && t.anyContains(phrases.privateDns) -> GuardReason.PRIVATE_DNS.code
            GuardRepair.VPN !in repairs && t.anyContains(phrases.vpn) -> GuardReason.VPN_SETTINGS.code
            GuardRepair.PROXY !in repairs && t.anyContains(phrases.proxy) -> GuardReason.PROXY_SETTINGS.code
            t.anyContains(phrases.factoryReset) -> GuardReason.FACTORY_RESET.code
            t.anyContains(phrases.users) -> GuardReason.USERS.code
            t.anyContains(phrases.privateSpaceSetup) -> GuardReason.PRIVATE_SPACE.code
            else -> null
        }
    }

    /** Power menu / framework dialog: the "Reboot to safe mode" confirmation. */
    fun isSafeModePrompt(texts: List<String>, phrases: PhraseBook = PhraseBook.ENGLISH): Boolean =
        texts.norm().anyContains(phrases.safeMode)

    /** System UI's "Allow USB debugging?" / "Allow wireless debugging on this network?" prompt. */
    fun isDebuggingPrompt(texts: List<String>, phrases: PhraseBook = PhraseBook.ENGLISH): Boolean =
        texts.norm().anyContains(phrases.debugPrompt)

    /**
     * esc's alerts channel names, written by esc itself (EscNotifications), so they are the same in
     * every language. Keep in step with `EscNotifications.ensureChannels`.
     */
    val OWN_CHANNEL_NAMES = setOf("protection alerts", "protection status", "reminders", "hard stop")

    /**
     * System UI's notification controls for esc (long-press on one of esc's notifications, or its
     * channel list), which can switch esc's alerts off: the controls' app-name view reads "esc",
     * or the controls show esc's own alerts channel name.
     */
    fun isOwnNotificationControls(texts: List<String>, viewIds: Map<String, String>): Boolean {
        val namedEsc = viewIds.any { (id, text) ->
            id.endsWith(":id/pkg_name") && !id.startsWith("android:") &&
                text.trim().equals("esc", ignoreCase = true)
        }
        return namedEsc || texts.any { PhraseBook.normalize(it) == "protection alerts" }
    }

    /** System UI and framework dialogs (power menu, debugging prompts, esc's notification controls): a reason code, or null. */
    fun evaluateSystemDialog(
        texts: List<String>,
        phrases: PhraseBook = PhraseBook.ENGLISH,
        viewIds: Map<String, String> = emptyMap()
    ): String? = when {
        isSafeModePrompt(texts, phrases) -> GuardReason.SAFE_MODE.code
        isDebuggingPrompt(texts, phrases) -> GuardReason.DEBUGGING_PROMPT.code
        isOwnNotificationControls(texts, viewIds) -> GuardReason.NOTIFICATION_CONTROLS.code
        else -> null
    }

    /** Chrome pages that would weaken filtering: custom secure DNS and the Incognito start page. */
    fun evaluateBrowserPage(texts: List<String>, phrases: PhraseBook = PhraseBook.ENGLISH): String? {
        val t = texts.norm()
        return when {
            t.anyContains(phrases.browserSecureDns) -> GuardReason.BROWSER_SECURE_DNS.code
            t.anyContains(phrases.incognito) -> GuardReason.INCOGNITO.code
            else -> null
        }
    }

    /**
     * [evaluateBrowserPage] plus checks that work in any language: Chrome's Incognito page by view
     * ID, and the custom secure-DNS field (an editable "https://..." field on a Chrome screen
     * without an address bar, which only its settings have).
     */
    fun evaluateBrowserScreen(scan: NodeScan, phrases: PhraseBook = PhraseBook.ENGLISH): String? {
        evaluateBrowserPage(scan.texts, phrases)?.let { return it }
        if (scan.viewIds.keys.any { id -> INCOGNITO_IDS.any { id.endsWith(it) } }) return GuardReason.INCOGNITO.code
        val hasAddressBar = scan.viewIds.keys.any { it.endsWith(CHROME_URL_BAR) }
        if (!hasAddressBar && scan.editableFields.any { it.looksLikeDnsTemplate() }) return GuardReason.BROWSER_SECURE_DNS.code
        return null
    }

    private fun EditableField.looksLikeDnsTemplate(): Boolean {
        if (viewId?.endsWith(CHROME_URL_BAR) == true) return false
        return listOfNotNull(text, hint).any { v ->
            val s = v.trim().lowercase()
            s.startsWith("https://") || s.contains("dns-query") || s.contains("{?dns}")
        }
    }

    /**
     * Contract entry point for the guard service.
     *
     * @param viewIds visible view resource IDs (e.g. `com.android.settings:id/entity_header_title`)
     *   mapped to their text, for language-independent page detection.
     * @param stale true while the phrase book may not match the phone's language: a guarded
     *   Settings page that mentions esc then counts as tampering (fail closed).
     * @param repairs repair pages allowed right now, see [GuardRepair].
     */
    fun evaluateScreen(
        packageName: String?,
        visibleTexts: List<String>,
        viewIds: Map<String, String>,
        phrases: PhraseBook,
        stale: Boolean,
        ownPackageName: String = "app.esc.hell",
        protectionActive: Boolean = false,
        pageTitle: String? = null,
        @Suppress("UNUSED_PARAMETER") className: String? = null,
        blockInstalls: Boolean = false,
        repairs: Set<GuardRepair> = emptySet(),
        selfUpdateAllowed: Boolean = true
    ): TamperCheckResult {
        if (!isMonitoredPackage(packageName)) return result(null, "unmonitored_package")
        val pkg = packageName!!
        val lower = visibleTexts.norm()
        val title = pageTitle?.let { PhraseBook.normalize(it) }
        val mentionsEsc = visibleTexts.any { t ->
            isOwnName(t, ownPackageName) ||
                t.contains(ownPackageName, ignoreCase = true) ||
                (t.length <= 120 && WHOLE_WORD_ESC.containsMatchIn(t))
        }

        when (pkg) {
            VPN_DIALOGS -> {
                // Fail closed: anything but the "disconnect" dialog for a running VPN.
                val manageOnly = lower.anyContains(phrases.vpnManage) && !lower.anyContains(phrases.vpnConsent)
                return if (protectionActive && !manageOnly) result(GuardReason.VPN_CONSENT) else result(null, "benign_vpn_dialog")
            }
            in ADVANCED_PROTECTION_HOSTS -> {
                val hit = protectionActive && (lower.anyEquals(phrases.advancedProtection) || title in phrases.advancedProtection)
                return if (hit) result(GuardReason.ADVANCED_PROTECTION) else result(null, "benign_services_screen")
            }
            in WELLBEING_PACKAGES, in PERMISSION_PACKAGES -> {
                val grantPrompt = viewIds.keys.any { id -> GRANT_DIALOG_IDS.any { id.endsWith(it) } }
                val hit = protectionActive && mentionsEsc && !grantPrompt
                return when {
                    !hit -> result(null, "benign_system_screen")
                    pkg in WELLBEING_PACKAGES -> result(GuardReason.APP_PAUSE)
                    else -> result(GuardReason.APP_PERMISSIONS)
                }
            }
        }

        val isInstaller = pkg in INSTALLER_PACKAGES

        if (protectionActive && !isInstaller) {
            evaluateProtectionPages(visibleTexts, phrases, repairs)?.let { return TamperCheckResult(true, it) }
            if (title != null && title in phrases.advancedProtection) return result(GuardReason.ADVANCED_PROTECTION)
        }

        // The Date & time page itself (its "Automatic date and time" switch), not the System list that links to it.
        // Android 14+ hides the "Automatic date and time" switch from non-tool services, so the page title counts too.
        if (protectionActive && !isInstaller &&
            (lower.anyStartsWith(phrases.dateTime) || (title != null && title in phrases.dateTimeTitle))
        ) {
            return result(GuardReason.DATE_TIME)
        }

        // App stores are closed: so is installing a downloaded app. Updating an installed one
        // (esc's own update from a file) uses a different prompt and stays open.
        if (protectionActive && blockInstalls && isInstaller && lower.anyContains(phrases.installDialog)) {
            return result(GuardReason.INSTALL)
        }

        // D4: an update to esc from a file (Files, a download, or adb's prompt) needs the friend
        // code while protection is on, not only inside esc: a rebuilt esc could drop protection.
        // esc's own update flow opens the loose window first, so its confirm screen stays open.
        // With app stores closed, updating any app from a file is closed too (its label may not say esc).
        if (protectionActive && isInstaller && !selfUpdateAllowed && !lower.anyContains(phrases.uninstallDialog) &&
            (mentionsEsc || (blockInstalls && lower.anyContains(phrases.updateDialog)))
        ) {
            return result(GuardReason.SELF_UPDATE)
        }

        if (!isInstaller) {
            // esc lock's own deactivation warning (its text comes from esc lock, so no translation is needed).
            if (lower.any { it.contains(ADMIN_WARNING_MARKER) }) return result(GuardReason.ADMIN_DEACTIVATION)

            // esc's or esc lock's App-info / storage / battery page, by its header view: works in any language.
            val headerIsEsc = viewIds.any { (id, text) ->
                (id.endsWith(":id/entity_header_title") && OWN_LABELS.any { text.trim().equals(it, ignoreCase = true) }) ||
                    text.trim().equals(ownPackageName, ignoreCase = true) ||
                    text.trim().equals(LockProtocol.LOCK_PACKAGE, ignoreCase = true)
            }
            if (headerIsEsc) {
                val hasActions = viewIds.keys.any { ACTION_BUTTON_ID.matches(it) } || lower.anyEquals(phrases.appInfoActions)
                if (hasActions || GuardRepair.APP_NOTIFICATIONS !in repairs) return result(GuardReason.APP_INFO)
            }

            // The per-app language picker for Chrome or esc (another language hides pages from the phrase book).
            val mentionsChrome = visibleTexts.any { it.trim().equals("chrome", ignoreCase = true) }
            if (protectionActive && (mentionsEsc || mentionsChrome) &&
                (lower.anyContains(phrases.appLanguage) || (title != null && title in phrases.appLanguage))
            ) {
                return result(GuardReason.APP_LANGUAGE)
            }
        }

        val hasServiceDescription = lower.any { it.contains(SERVICE_DESCRIPTION_MARKER) }
        if (!mentionsEsc && !hasServiceDescription) return result(null, "esc_not_referenced")

        // 1. Uninstall confirmation dialog for esc.
        if (isInstaller) {
            return if (lower.anyContains(phrases.uninstallDialog)) result(GuardReason.UNINSTALL_DIALOG)
            else result(null, "benign_installer_screen")
        }

        // 2. Device-admin deactivation for esc lock ("Activate" pages stay allowed).
        if (lower.anyContains(phrases.deactivateAdmin)) return result(GuardReason.ADMIN_DEACTIVATION)

        // 3. esc's own accessibility page / stop dialog, and the shortcut editor listing esc.
        if (hasServiceDescription || lower.anyContains(phrases.accessibilityToggle)) return result(GuardReason.ACCESSIBILITY_TOGGLE)
        if (lower.anyContains(phrases.accessibilityShortcuts)) return result(GuardReason.ACCESSIBILITY_SHORTCUT)

        // 4. esc's or esc lock's App-info / storage page: its title plus a destructive action button.
        val titledEsc = visibleTexts.any { t -> OWN_LABELS.any { t.trim().equals(it, ignoreCase = true) } }
        if (titledEsc && lower.anyEquals(phrases.appInfoActions)) return result(GuardReason.APP_INFO)

        // 5. Fail closed while the phrase book may not know this language's words.
        if (stale && protectionActive) return result(GuardReason.STALE_PHRASES)

        return result(null, "benign_settings_screen")
    }

    /** Text-only form (no view IDs, phrase book up to date). */
    fun evaluateScreen(
        packageName: String?,
        visibleTexts: List<String>,
        ownPackageName: String = "app.esc.hell",
        protectionActive: Boolean = false,
        phrases: PhraseBook = PhraseBook.ENGLISH,
        pageTitle: String? = null,
        className: String? = null,
        blockInstalls: Boolean = false
    ): TamperCheckResult = evaluateScreen(
        packageName = packageName,
        visibleTexts = visibleTexts,
        viewIds = emptyMap(),
        phrases = phrases,
        stale = false,
        ownPackageName = ownPackageName,
        protectionActive = protectionActive,
        pageTitle = pageTitle,
        className = className,
        blockInstalls = blockInstalls
    )

    private fun result(reason: GuardReason?, benign: String = "") =
        if (reason != null) TamperCheckResult(true, reason.code) else TamperCheckResult(false, benign)
}
