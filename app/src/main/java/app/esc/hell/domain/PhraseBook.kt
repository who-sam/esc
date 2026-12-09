package app.esc.hell.domain

/**
 * The words esc looks for on screen to recognise dangerous system pages, per category.
 *
 * [ENGLISH] is the built-in default. At runtime [app.esc.hell.core.platform.PhraseBookProvider]
 * looks the same English strings up in the phone's own Settings / installer / framework / Chrome
 * resources and adds whatever they are called in the phone's current language, so the guard
 * works on an Arabic (or any) phone, and on OEM builds that reuse the AOSP strings.
 *
 * All entries are lowercase.
 */
data class PhraseBook(
    val appInfoActions: Set<String>,
    val deactivateAdmin: Set<String>,
    val accessibilityToggle: Set<String>,
    val devOptions: Set<String>,
    val privateDns: Set<String>,
    val vpn: Set<String>,
    val factoryReset: Set<String>,
    val users: Set<String>,
    val privateSpaceSetup: Set<String>,
    val dateTime: Set<String>,
    /** Page titles (matched only against the screen's title bar). */
    val dateTimeTitle: Set<String>,
    val safeMode: Set<String>,
    val browserSecureDns: Set<String>,
    val incognito: Set<String>,
    val uninstallDialog: Set<String>,
    /** The package installer's "install this app?" prompt (not the update prompt). */
    val installDialog: Set<String> = emptySet()
) {
    operator fun plus(other: PhraseBook) = PhraseBook(
        appInfoActions = appInfoActions + other.appInfoActions,
        deactivateAdmin = deactivateAdmin + other.deactivateAdmin,
        accessibilityToggle = accessibilityToggle + other.accessibilityToggle,
        devOptions = devOptions + other.devOptions,
        privateDns = privateDns + other.privateDns,
        vpn = vpn + other.vpn,
        factoryReset = factoryReset + other.factoryReset,
        users = users + other.users,
        privateSpaceSetup = privateSpaceSetup + other.privateSpaceSetup,
        dateTime = dateTime + other.dateTime,
        dateTimeTitle = dateTimeTitle + other.dateTimeTitle,
        safeMode = safeMode + other.safeMode,
        browserSecureDns = browserSecureDns + other.browserSecureDns,
        incognito = incognito + other.incognito,
        uninstallDialog = uninstallDialog + other.uninstallDialog,
        installDialog = installDialog + other.installDialog
    )

    enum class Category { APP_INFO, DEACTIVATE, A11Y_TOGGLE, DEV, PRIVATE_DNS, VPN, RESET, USERS, PRIVATE_SPACE, DATE_TIME, DATE_TIME_TITLE, SAFE_MODE, BROWSER_DNS, INCOGNITO, UNINSTALL, INSTALL }

    fun with(category: Category, extra: Set<String>): PhraseBook = when (category) {
        Category.APP_INFO -> copy(appInfoActions = appInfoActions + extra)
        Category.DEACTIVATE -> copy(deactivateAdmin = deactivateAdmin + extra)
        Category.A11Y_TOGGLE -> copy(accessibilityToggle = accessibilityToggle + extra)
        Category.DEV -> copy(devOptions = devOptions + extra)
        Category.PRIVATE_DNS -> copy(privateDns = privateDns + extra)
        Category.VPN -> copy(vpn = vpn + extra)
        Category.RESET -> copy(factoryReset = factoryReset + extra)
        Category.USERS -> copy(users = users + extra)
        Category.PRIVATE_SPACE -> copy(privateSpaceSetup = privateSpaceSetup + extra)
        Category.DATE_TIME -> copy(dateTime = dateTime + extra)
        Category.DATE_TIME_TITLE -> copy(dateTimeTitle = dateTimeTitle + extra)
        Category.SAFE_MODE -> copy(safeMode = safeMode + extra)
        Category.BROWSER_DNS -> copy(browserSecureDns = browserSecureDns + extra)
        Category.INCOGNITO -> copy(incognito = incognito + extra)
        Category.UNINSTALL -> copy(uninstallDialog = uninstallDialog + extra)
        Category.INSTALL -> copy(installDialog = installDialog + extra)
    }

    companion object {
        val ENGLISH = PhraseBook(
            appInfoActions = setOf("force stop", "uninstall", "clear storage", "clear data", "disable"),
            deactivateAdmin = setOf("deactivate"),
            accessibilityToggle = setOf("use esc", "stop esc", "turn off esc", "esc shortcut"),
            devOptions = setOf("usb debugging", "wireless debugging", "use developer options", "oem unlocking"),
            privateDns = setOf("private dns provider hostname", "hostname of dns provider"),
            vpn = setOf("add vpn", "edit vpn profile", "always-on vpn", "block connections without vpn"),
            factoryReset = setOf("erase all data (factory reset)", "erase all data", "factory data reset"),
            users = setOf("allow multiple users", "add user", "add guest", "add users from lock screen"),
            privateSpaceSetup = setOf(
                "set up private space", "set up a private space", "create a private space",
                "choose a lock for your private space", "setting up private space"
            ),
            dateTime = setOf("set time automatically", "automatic date & time", "automatic date and time", "set date"),
            dateTimeTitle = setOf("date & time", "date and time"),
            safeMode = setOf("safe mode"),
            browserSecureDns = setOf("choose another provider", "use your current service provider"),
            incognito = setOf("you've gone incognito"),
            uninstallDialog = setOf("uninstall", "delete", "remove"),
            installDialog = setOf("do you want to install this app", "do you want to install this application")
        )

        /**
         * English source strings (exactly as the system / Chrome ship them) whose translations are
         * looked up at runtime. "%1$s" / "%s" are replaced by "esc" after translation.
         */
        val TRANSLATION_SOURCES: Map<Category, List<String>> = mapOf(
            Category.APP_INFO to listOf("Force stop", "Uninstall", "Clear storage", "Clear data", "Disable"),
            Category.DEACTIVATE to listOf("Deactivate this device admin app"), // bare "Deactivate" translates to generic words like "Stop"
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
            Category.INSTALL to listOf("Do you want to install this app?", "Do you want to install this application?")
        )

        private val BIDI = Regex("[\u200E\u200F\u202A-\u202E\u2066-\u2069\u00A0]")

        /** Lowercase, straight apostrophes, no bidi marks (Arabic/Hebrew strings carry them around placeholders). */
        fun normalize(s: String): String =
            s.replace(BIDI, " ").lowercase().replace('’', '\'').replace('…', ' ').replace(Regex("\\s+"), " ").trim()
    }
}
