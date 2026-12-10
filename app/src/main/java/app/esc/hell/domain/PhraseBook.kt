package app.esc.hell.domain

/**
 * The words esc looks for on screen to recognise dangerous system pages, per [Category].
 *
 * [ENGLISH] is the built-in default. At runtime [app.esc.hell.core.platform.PhraseBookProvider]
 * looks the same English strings up in the phone's own Settings / installer / framework / System UI
 * / Chrome resources and adds whatever they are called in the phone's current language, so the
 * guard works on an Arabic (or any) phone, and on OEM builds that reuse the AOSP strings.
 *
 * All entries are normalised with [normalize] (lowercase, no bidi marks).
 */
class PhraseBook private constructor(private val sets: Map<Category, Set<String>>) {

    enum class Category {
        APP_INFO, DEACTIVATE, A11Y_TOGGLE, DEV, PRIVATE_DNS, VPN, RESET, USERS, PRIVATE_SPACE, DATE_TIME,
        DATE_TIME_TITLE, SAFE_MODE, BROWSER_DNS, INCOGNITO, UNINSTALL, INSTALL,
        /** Title of the Advanced Protection page (it can switch off accessibility services). */
        ADVANCED_PROTECTION,
        /** The system "Connection request" dialog that lets an app start a VPN. */
        VPN_CONSENT,
        /** The system dialog for a running VPN: it can only disconnect, so it stays open. */
        VPN_MANAGE,
        /** System UI's "Allow USB debugging?" / "Allow wireless debugging?" prompts. */
        DEBUG_PROMPT,
        /** The accessibility shortcut editor (a shortcut can switch the guard off). */
        A11Y_SHORTCUTS,
        /** The per-app language picker. */
        APP_LANGUAGE,
        /** A Wi-Fi network's manual or auto-config proxy fields (a proxy routes around the DNS filter). */
        PROXY,
        /** The package installer's "update this app?" prompt. */
        UPDATE
    }

    operator fun get(category: Category): Set<String> = sets[category].orEmpty()

    val appInfoActions get() = this[Category.APP_INFO]
    val deactivateAdmin get() = this[Category.DEACTIVATE]
    val accessibilityToggle get() = this[Category.A11Y_TOGGLE]
    val devOptions get() = this[Category.DEV]
    val privateDns get() = this[Category.PRIVATE_DNS]
    val vpn get() = this[Category.VPN]
    val factoryReset get() = this[Category.RESET]
    val users get() = this[Category.USERS]
    val privateSpaceSetup get() = this[Category.PRIVATE_SPACE]
    val dateTime get() = this[Category.DATE_TIME]

    /** Page titles (matched only against the screen's title bar). */
    val dateTimeTitle get() = this[Category.DATE_TIME_TITLE]
    val safeMode get() = this[Category.SAFE_MODE]
    val browserSecureDns get() = this[Category.BROWSER_DNS]
    val incognito get() = this[Category.INCOGNITO]
    val uninstallDialog get() = this[Category.UNINSTALL]

    /** The package installer's "install this app?" prompt (not the update prompt). */
    val installDialog get() = this[Category.INSTALL]
    val advancedProtection get() = this[Category.ADVANCED_PROTECTION]
    val vpnConsent get() = this[Category.VPN_CONSENT]
    val vpnManage get() = this[Category.VPN_MANAGE]
    val debugPrompt get() = this[Category.DEBUG_PROMPT]
    val accessibilityShortcuts get() = this[Category.A11Y_SHORTCUTS]
    val appLanguage get() = this[Category.APP_LANGUAGE]
    val proxy get() = this[Category.PROXY]

    /** The package installer's "update this app?" prompt. */
    val updateDialog get() = this[Category.UPDATE]

    operator fun plus(other: PhraseBook): PhraseBook =
        PhraseBook(Category.entries.associateWith { this[it] + other[it] })

    /** This book with [extra] phrases added to [category] (normalised on the way in). */
    fun with(category: Category, extra: Set<String>): PhraseBook {
        if (extra.isEmpty()) return this
        return PhraseBook(sets + (category to (this[category] + extra.map(::normalize).filter { it.isNotEmpty() })))
    }

    /** Number of phrases across every category (for logs). */
    val size: Int get() = sets.values.sumOf { it.size }

    override fun equals(other: Any?): Boolean =
        other is PhraseBook && Category.entries.all { this[it] == other[it] }

    override fun hashCode(): Int = Category.entries.fold(0) { acc, c -> 31 * acc + this[c].hashCode() }

    companion object {
        // Declared first: ENGLISH below is normalised with these while the companion initialises.
        private val BIDI = Regex("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069\\u00A0]")
        private val SPACES = Regex("\\s+")

        /** A book with no phrases at all (the base a translation scan fills in). */
        val EMPTY = PhraseBook(emptyMap())

        val ENGLISH: PhraseBook = EMPTY
            .with(Category.APP_INFO, setOf("force stop", "uninstall", "clear storage", "clear data", "disable", "deactivate & uninstall"))
            .with(Category.DEACTIVATE, setOf("deactivate"))
            .with(Category.A11Y_TOGGLE, setOf("use esc", "stop esc", "turn off esc", "esc shortcut"))
            .with(Category.DEV, setOf("usb debugging", "wireless debugging", "use developer options", "oem unlocking"))
            .with(Category.PRIVATE_DNS, setOf("private dns provider hostname", "hostname of dns provider"))
            .with(Category.VPN, setOf("add vpn", "edit vpn profile", "always-on vpn", "block connections without vpn"))
            .with(Category.RESET, setOf("erase all data (factory reset)", "erase all data", "factory data reset"))
            .with(Category.USERS, setOf("allow multiple users", "add user", "add guest", "add users from lock screen"))
            .with(
                Category.PRIVATE_SPACE,
                setOf(
                    "set up private space", "set up a private space", "create a private space",
                    "choose a lock for your private space", "setting up private space"
                )
            )
            .with(Category.DATE_TIME, setOf("set time automatically", "automatic date & time", "automatic date and time", "set date"))
            .with(Category.DATE_TIME_TITLE, setOf("date & time", "date and time"))
            .with(Category.SAFE_MODE, setOf("safe mode"))
            .with(Category.BROWSER_DNS, setOf("choose another provider", "use your current service provider"))
            .with(Category.INCOGNITO, setOf("you've gone incognito"))
            .with(Category.UNINSTALL, setOf("uninstall", "delete", "remove"))
            .with(Category.INSTALL, setOf("do you want to install this app", "do you want to install this application"))
            .with(Category.ADVANCED_PROTECTION, setOf("advanced protection"))
            .with(Category.VPN_CONSENT, setOf("connection request", "wants to set up a vpn connection"))
            .with(Category.VPN_MANAGE, setOf("disconnect"))
            .with(Category.DEBUG_PROMPT, setOf("allow usb debugging", "allow wireless debugging", "rsa key fingerprint"))
            .with(Category.A11Y_SHORTCUTS, setOf("edit shortcuts", "choose shortcuts", "hold volume keys", "volume key shortcut"))
            .with(Category.APP_LANGUAGE, setOf("app language", "app languages"))
            .with(Category.PROXY, setOf("proxy hostname", "proxy auto-config", "pac url", "bypass proxy for"))
            .with(
                Category.UPDATE,
                setOf("do you want to update this app", "do you want to install an update to this existing application")
            )

        /**
         * English source strings (exactly as the system / Chrome ship them) whose translations are
         * looked up at runtime. "%1$s" / "%s" are replaced by "esc" after translation.
         */
        val TRANSLATION_SOURCES: Map<Category, List<String>> = mapOf(
            Category.APP_INFO to listOf("Force stop", "Uninstall", "Clear storage", "Clear data", "Disable", "Deactivate & uninstall"),
            // Bare "Deactivate" translates to generic words like "Stop".
            Category.DEACTIVATE to listOf("Deactivate this device admin app", "Deactivate & uninstall"),
            Category.A11Y_TOGGLE to listOf("Use %1\$s", "Turn off %1\$s", "Turn off %1\$s?", "Stop %1\$s?", "%1\$s shortcut"),
            Category.DEV to listOf("USB debugging", "Wireless debugging", "Use developer options", "OEM unlocking"),
            Category.PRIVATE_DNS to listOf("Private DNS provider hostname", "Enter hostname of DNS provider"),
            Category.VPN to listOf("Add VPN profile", "Add VPN", "Edit VPN profile", "Always-on VPN", "Block connections without VPN"),
            Category.RESET to listOf("Erase all data (factory reset)", "Erase all data", "Factory data reset"),
            Category.USERS to listOf("Add user", "Add guest", "Allow multiple users", "Add users from lock screen"),
            Category.PRIVATE_SPACE to listOf("Choose a lock for your private space", "Setting up private space…", "Set up private space"),
            Category.DATE_TIME to listOf("Automatic date and time", "Set time automatically", "Set date"),
            Category.DATE_TIME_TITLE to listOf("Date & time", "Date and time"),
            Category.SAFE_MODE to listOf("Reboot to safe mode", "Safe mode"),
            Category.BROWSER_DNS to listOf("Choose another provider", "Use your current service provider"),
            Category.INCOGNITO to listOf("You’ve gone Incognito", "You've gone Incognito"),
            Category.UNINSTALL to listOf("Uninstall", "Do you want to uninstall this app?"),
            Category.INSTALL to listOf("Do you want to install this app?", "Do you want to install this application?"),
            Category.ADVANCED_PROTECTION to listOf("Advanced Protection", "Advanced protection"),
            Category.VPN_CONSENT to listOf("Connection request"),
            Category.VPN_MANAGE to listOf("Disconnect"),
            Category.DEBUG_PROMPT to listOf("Allow USB debugging?", "Allow wireless debugging on this network?"),
            Category.A11Y_SHORTCUTS to listOf("Edit shortcuts", "Choose shortcuts", "Hold volume keys"),
            Category.APP_LANGUAGE to listOf("App language", "App languages"),
            Category.PROXY to listOf("Proxy hostname", "PAC URL: ", "Bypass proxy for"),
            Category.UPDATE to listOf("Do you want to update this app?", "Do you want to install an update to this existing application?")
        )

        /**
         * The resource names these source strings have in AOSP, tried first with
         * `Resources.getIdentifier` (fast) before the full string-table walk. A wrong or missing
         * name costs nothing: every hit is checked against the English source text.
         */
        val KNOWN_RESOURCE_NAMES: Map<Category, List<String>> = mapOf(
            Category.APP_INFO to listOf("force_stop", "uninstall_text", "clear_user_data_text", "clear_storage", "disable_text", "uninstall_device_admin"),
            Category.DEACTIVATE to listOf("remove_device_admin", "uninstall_device_admin"),
            Category.A11Y_TOGGLE to listOf(
                "accessibility_service_primary_switch_title", "accessibility_service_master_switch_title",
                "disable_service_title", "accessibility_service_disable_warning_title", "accessibility_shortcut_title"
            ),
            Category.DEV to listOf("enable_adb", "enable_adb_wireless", "development_settings_enable", "oem_unlock_enable"),
            Category.PRIVATE_DNS to listOf("private_dns_mode_provider", "private_dns_mode_provider_hostname_hint"),
            Category.VPN to listOf("vpn_create", "vpn_menu_edit", "vpn_always_on_summary", "vpn_require_connection", "vpn_add"),
            Category.RESET to listOf("main_clear_title", "master_clear_title", "main_clear_short_title"),
            Category.USERS to listOf("user_add_user_menu", "user_add_guest", "user_settings_title", "user_add_on_lockscreen_menu", "user_add_user"),
            Category.PRIVATE_SPACE to listOf("private_space_lock_setup_title", "private_space_setting_up_text", "private_space_setup_title"),
            Category.DATE_TIME to listOf("date_time_auto", "date_time_auto_title", "date_time_set_date"),
            Category.DATE_TIME_TITLE to listOf("date_and_time", "date_and_time_settings_title"),
            Category.SAFE_MODE to listOf("reboot_safemode_title", "safeMode"),
            Category.UNINSTALL to listOf("uninstall_application_title", "uninstall_application_text"),
            Category.INSTALL to listOf("install_confirm_question"),
            Category.ADVANCED_PROTECTION to listOf("advanced_protection_title", "advanced_protection_settings_title"),
            Category.VPN_CONSENT to listOf("prompt"),
            Category.VPN_MANAGE to listOf("disconnect"),
            Category.DEBUG_PROMPT to listOf("usb_debugging_title", "wifi_debugging_title"),
            Category.A11Y_SHORTCUTS to listOf("accessibility_shortcut_edit_screen_title", "accessibility_shortcut_edit_dialog_title", "accessibility_shortcut_hardware_keyword"),
            Category.APP_LANGUAGE to listOf("app_locale_picker_title", "app_locales_picker_menu_title"),
            Category.PROXY to listOf("proxy_hostname_label", "proxy_url_title", "proxy_exclusionlist_label"),
            Category.UPDATE to listOf("install_confirm_question_update")
        )

        /** Lowercase, straight apostrophes, no bidi marks (Arabic/Hebrew strings carry them around placeholders). */
        fun normalize(s: String): String =
            s.replace(BIDI, " ").lowercase().replace('’', '\'').replace('…', ' ').replace(SPACES, " ").trim()
    }
}
