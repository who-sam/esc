package app.esc.hell.domain

import android.view.accessibility.AccessibilityNodeInfo

data class TamperCheckResult(
    val isTamperAttempt: Boolean,
    val reason: String
)

/**
 * Detects the few system screens that could switch esc off: esc's own accessibility page, esc's
 * App-info page (force stop / uninstall / clear storage), the uninstall dialog for esc and the
 * device-admin deactivation page for esc. The Date & time page is blocked too, so the clock can't be
 * moved, and so are loophole pages (developer options, Private DNS, VPN, factory reset, users,
 * private space). The service only runs these checks while protection is on.
 *
 * Matching uses a [PhraseBook]: English plus the phone's own translations, so it works in any
 * system language. Everything else in Settings stays usable.
 */
object TamperGuardDetector {

    val MONITORED_PACKAGES = setOf(
        "com.android.settings",
        "com.google.android.settings",
        "com.samsung.accessibility",
        "com.samsung.android.settings",
        "com.miui.securitycenter",
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.oplus.packageinstaller"
    )

    private val WHOLE_WORD_ESC = Regex("""(?<![\p{L}\p{N}_.])esc(?![\p{L}\p{N}_])""", RegexOption.IGNORE_CASE)

    /**
     * A phrase unique to esc's accessibility-service description (strings.xml, not translated).
     * Keep in step with `accessibility_service_description`.
     */
    const val SERVICE_DESCRIPTION_MARKER = "keeps blocked sites closed in chrome"

    fun isMonitoredPackage(packageName: String?): Boolean =
        packageName != null && packageName in MONITORED_PACKAGES

    private fun List<String>.norm() = map { PhraseBook.normalize(it) }
    private fun List<String>.anyContains(set: Set<String>) = any { t -> set.any { it.isNotEmpty() && t.contains(it) } }
    private fun List<String>.anyStartsWith(set: Set<String>) = any { t -> set.any { it.isNotEmpty() && t.startsWith(it) } }
    private fun List<String>.anyEquals(set: Set<String>) = any { it in set }

    /** Returns a reason if the visible Settings page is one of the loophole pages. */
    fun evaluateProtectionPages(texts: List<String>, phrases: PhraseBook = PhraseBook.ENGLISH): String? {
        val t = texts.norm()
        return when {
            t.anyContains(phrases.devOptions) -> "developer_options_blocked"
            t.anyContains(phrases.privateDns) -> "private_dns_blocked"
            t.anyContains(phrases.vpn) -> "vpn_blocked"
            t.anyContains(phrases.factoryReset) -> "factory_reset_blocked"
            t.anyContains(phrases.users) -> "users_blocked"
            t.anyContains(phrases.privateSpaceSetup) -> "private_space_blocked"
            else -> null
        }
    }

    /** Power menu / framework dialog: the "Reboot to safe mode" confirmation. */
    fun isSafeModePrompt(texts: List<String>, phrases: PhraseBook = PhraseBook.ENGLISH): Boolean =
        texts.norm().anyContains(phrases.safeMode)

    /** Chrome pages that would weaken filtering: custom secure DNS and the Incognito start page. */
    fun evaluateBrowserPage(texts: List<String>, phrases: PhraseBook = PhraseBook.ENGLISH): String? {
        val t = texts.norm()
        return when {
            t.anyContains(phrases.browserSecureDns) -> "browser_secure_dns_blocked"
            t.anyContains(phrases.incognito) -> "incognito_blocked"
            else -> null
        }
    }

    /**
     * The title of a Settings page (its collapsing toolbar / action bar), or null. Separate from the
     * page's list items, so "Date & time" as a page differs from "Date & time" as a row in System.
     */
    fun findPageTitle(root: AccessibilityNodeInfo?): String? {
        if (root == null) return null
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 60) {
            val node = queue.removeFirst()
            visited++
            val id = node.viewIdResourceName.orEmpty()
            if (id.endsWith(":id/collapsing_toolbar")) {
                node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { return it }
            }
            if (id.endsWith(":id/action_bar") || id.endsWith(":id/toolbar")) {
                for (i in 0 until node.childCount) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    if (child.className?.toString() == "android.widget.TextView") {
                        child.text?.toString()?.takeIf { it.isNotBlank() }?.let { return it }
                    }
                }
            }
            for (i in 0 until node.childCount.coerceAtMost(20)) {
                runCatching { node.getChild(i) }.getOrNull()?.let(queue::add)
            }
        }
        return null
    }

    /**
     * Texts of a window that contains a web view (an app's built-in browser), or null when it has
     * none. Breadth-first, so the app's own toolbar (address / page title) comes first.
     */
    fun collectWebViewTexts(root: AccessibilityNodeInfo?, maxNodes: Int = 150): List<String>? {
        if (root == null) return null
        val texts = ArrayList<String>(32)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        var hasWebView = false
        while (queue.isNotEmpty() && visited < maxNodes) {
            val node = queue.removeFirst()
            visited++
            if (node.className?.toString() == "android.webkit.WebView") hasWebView = true
            node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 300 }?.let(texts::add)
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 300 }?.let(texts::add)
            for (i in 0 until node.childCount.coerceAtMost(40)) {
                runCatching { node.getChild(i) }.getOrNull()?.let(queue::add)
            }
        }
        return if (hasWebView) texts else null
    }

    fun collectWindowTexts(root: AccessibilityNodeInfo?, maxNodes: Int = 260): List<String> {
        if (root == null) return emptyList()
        val texts = ArrayList<String>(48)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < maxNodes) {
            val node = queue.removeFirst()
            visited++
            node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(texts::add)
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(texts::add)
            val childCount = node.childCount.coerceAtMost(40)
            for (i in 0 until childCount) {
                val child = try {
                    node.getChild(i)
                } catch (_: Exception) {
                    null
                }
                if (child != null) queue.add(child)
            }
        }
        return texts
    }

    fun evaluateScreen(
        packageName: String?,
        visibleTexts: List<String>,
        ownPackageName: String = "app.esc.hell",
        protectionActive: Boolean = false,
        phrases: PhraseBook = PhraseBook.ENGLISH,
        pageTitle: String? = null,
        @Suppress("UNUSED_PARAMETER") className: String? = null,
        blockInstalls: Boolean = false
    ): TamperCheckResult {
        if (!isMonitoredPackage(packageName)) return TamperCheckResult(false, "unmonitored_package")
        val pkg = packageName!!
        val lower = visibleTexts.norm()
        val isInstaller = pkg.contains("packageinstaller")

        if (protectionActive && !isInstaller) {
            evaluateProtectionPages(visibleTexts, phrases)?.let { return TamperCheckResult(true, it) }
        }

        // The Date & time page itself (its "Automatic date and time" switch), not the System list that links to it.
        // Android 14+ hides the "Automatic date and time" switch from non-tool services, so the page title counts too.
        val title = pageTitle?.let { PhraseBook.normalize(it) }
        if (protectionActive && !isInstaller &&
            (lower.anyStartsWith(phrases.dateTime) || (title != null && title in phrases.dateTimeTitle))
        ) {
            return TamperCheckResult(true, "date_time_blocked")
        }

        // App stores are closed: so is installing a downloaded app. Updating an installed one
        // (esc's own update from a file) uses a different prompt and stays open.
        if (protectionActive && blockInstalls && isInstaller && lower.anyContains(phrases.installDialog)) {
            return TamperCheckResult(true, "install_blocked")
        }

        val mentionsEsc = visibleTexts.any { t ->
            t.equals("esc", ignoreCase = true) ||
                t.contains(ownPackageName, ignoreCase = true) ||
                (t.length <= 120 && WHOLE_WORD_ESC.containsMatchIn(t))
        }
        val hasServiceDescription = lower.any { it.contains(SERVICE_DESCRIPTION_MARKER) }
        if (!mentionsEsc && !hasServiceDescription) return TamperCheckResult(false, "esc_not_referenced")

        // 1. Uninstall confirmation dialog for esc.
        if (isInstaller) {
            return if (lower.anyContains(phrases.uninstallDialog)) {
                TamperCheckResult(true, "uninstall_dialog_blocked")
            } else {
                TamperCheckResult(false, "benign_installer_screen")
            }
        }

        // 2. Device-admin deactivation for esc ("Activate" pages stay allowed).
        if (lower.anyContains(phrases.deactivateAdmin)) {
            return TamperCheckResult(true, "device_admin_deactivation_blocked")
        }

        // 3. esc's own accessibility page / stop dialog.
        if (hasServiceDescription || lower.anyContains(phrases.accessibilityToggle)) {
            return TamperCheckResult(true, "accessibility_toggle_blocked")
        }

        // 4. esc's App-info / storage page: title "esc" plus a destructive action button.
        val titledEsc = visibleTexts.any { it.trim().equals("esc", ignoreCase = true) }
        if (titledEsc && lower.anyEquals(phrases.appInfoActions)) {
            return TamperCheckResult(true, "app_info_blocked")
        }

        return TamperCheckResult(false, "benign_settings_screen")
    }
}
