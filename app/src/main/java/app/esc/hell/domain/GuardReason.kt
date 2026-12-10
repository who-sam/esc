package app.esc.hell.domain

import app.esc.hell.model.TamperKind

/**
 * Every reason the guard can back out of a screen, with what esc tells the user about it.
 *
 * [code] is the stable string carried in [TamperCheckResult.reason]. [label] is the short, neutral
 * detail stored on the protection timeline. [noticeTitle] / [noticeText] are the overlay notice.
 */
enum class GuardReason(
    val code: String,
    val label: String,
    val kind: TamperKind = TamperKind.SETTINGS_PAGE,
    val noticeTitle: String = LOCKED_TITLE,
    val noticeText: String = LOCKED_TEXT
) {
    DEVELOPER_OPTIONS("developer_options_blocked", "Developer options"),
    PRIVATE_DNS("private_dns_blocked", "Private DNS"),
    VPN_SETTINGS("vpn_blocked", "VPN settings"),
    PROXY_SETTINGS(
        "proxy_blocked", "Proxy settings",
        noticeText = "A proxy can send traffic around the family DNS filter, so proxy settings stay locked while protection is on."
    ),
    FACTORY_RESET("factory_reset_blocked", "Factory reset"),
    USERS("users_blocked", "Multiple users"),
    PRIVATE_SPACE("private_space_blocked", "Private space"),
    DATE_TIME("date_time_blocked", "Date & time"),
    ADVANCED_PROTECTION(
        "advanced_protection_blocked", "Advanced Protection",
        noticeText = "Advanced Protection can switch esc's guard off, so it stays locked while protection is on."
    ),
    INSTALL(
        "install_blocked", "App install prompt",
        noticeTitle = "Installing apps is off",
        noticeText = "You chose to keep app stores closed while protection is on, so new apps can't be installed."
    ),
    SELF_UPDATE(
        "self_update_blocked", "Update prompt",
        noticeTitle = "Updates need a code",
        noticeText = "Protection is on, so updating esc needs your friend's code or a one-time code first. Update from esc's Settings."
    ),
    NOTIFICATION_CONTROLS(
        "notification_controls_blocked", "esc's notification controls",
        noticeText = "esc's alerts tell you when protection stops, so they stay on while protection is on."
    ),
    ADMIN_DEACTIVATION("device_admin_deactivation_blocked", "Uninstall protection page"),
    UNINSTALL_DIALOG("uninstall_dialog_blocked", "Uninstall prompt for esc"),
    ACCESSIBILITY_TOGGLE("accessibility_toggle_blocked", "Guard settings"),
    ACCESSIBILITY_SHORTCUT("accessibility_shortcut_blocked", "Accessibility shortcuts"),
    APP_INFO("app_info_blocked", "App info for esc", kind = TamperKind.APP_INFO),
    APP_LANGUAGE("app_language_blocked", "App language"),
    APP_PAUSE("app_pause_blocked", "Pause or limit esc"),
    APP_PERMISSIONS("app_permissions_blocked", "esc's permissions"),
    VPN_CONSENT(
        "vpn_consent_blocked", "VPN connection request",
        noticeTitle = "New VPNs are off",
        noticeText = "A VPN can send traffic around the family DNS filter, so new VPN connections stay closed while protection is on."
    ),
    STALE_PHRASES(
        "esc_page_while_updating", "Settings page about esc",
        noticeTitle = "One moment",
        noticeText = "esc is catching up with a change to this phone's language or apps. Pages about esc stay closed until it's done. This takes a few seconds."
    ),
    SAFE_MODE(
        "safe_mode_blocked", "Safe mode prompt", kind = TamperKind.SAFE_MODE,
        noticeTitle = "Safe mode is off",
        noticeText = "Protection is on, so esc keeps running. Your friend's code turns it off."
    ),
    DEBUGGING_PROMPT(
        "debugging_prompt_blocked", "Debugging prompt",
        noticeTitle = "Debugging stays off",
        noticeText = "Protection is on, so a computer can't be given control of this phone."
    ),
    BROWSER_SECURE_DNS(
        "browser_secure_dns_blocked", "Chrome secure DNS",
        noticeText = "Protection is on, so Chrome stays filtered."
    ),
    INCOGNITO(
        "incognito_blocked", "Incognito",
        noticeTitle = "Incognito is off",
        noticeText = "Protection is on, so Chrome stays filtered."
    );

    companion object {
        const val LOCKED_TITLE = "This setting is locked"
        const val LOCKED_TEXT = "Protection is on, so this setting stays locked. Your friend's code turns it off."

        private val BY_CODE = entries.associateBy { it.code }

        fun fromCode(code: String?): GuardReason? = code?.let(BY_CODE::get)
    }
}
