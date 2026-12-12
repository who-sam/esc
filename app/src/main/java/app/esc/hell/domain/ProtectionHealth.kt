package app.esc.hell.domain

import app.esc.hell.core.platform.DeviceHealth
import app.esc.hell.model.ProtectionState

/** Rows of the health checklist, in display order. */
enum class HealthItem {
    GUARD,
    UNINSTALL_PROTECTION,
    FORCE_LOCK,
    SCREEN_LOCK,
    DNS,
    OTHER_BROWSERS,
    PROFILES,
    BATTERY,
    NOTIFICATIONS,
    HIBERNATION,
    USB_DEBUGGING,
    VPN,
    PROXY,
    GUARD_SHORTCUT,
    BANKING_APPS,
    FULL_LOCKDOWN
}

/**
 * Row state. Never shown by color alone: pair it with [word] and an icon.
 */
enum class HealthStatus(val word: String) {
    OK("OK"),
    /** Works, but weaker than it should be. */
    ATTENTION("Needs attention"),
    /** A layer is missing. */
    FAIL("Off"),
    /** Not needed; an upgrade. */
    OPTIONAL("Optional");

    val isProblem: Boolean get() = this == ATTENTION || this == FAIL
}

/** What fixes a row. Map it to a screen with `Context.intentFor(fix)` / `Context.launchFix(fix)`. */
enum class HealthFix(val label: String) {
    GUARD_SETTINGS("Open Accessibility"),
    UNINSTALL_PROTECTION("Turn on"),
    /** In-app: installs esc lock from the copy esc carries. */
    INSTALL_LOCK("Install"),
    FORCE_LOCK_REGRANT("Allow"),
    SCREEN_LOCK("Set a screen lock"),
    /** In-app: the Private DNS steps with copy-hostname. */
    DNS_STEPS("Show steps"),
    PROFILES("Open Settings"),
    BATTERY("Allow"),
    NOTIFICATIONS("Allow"),
    HIBERNATION("Open settings"),
    DEVELOPER_OPTIONS("Open settings"),
    VPN_SETTINGS("Open VPN settings"),
    /** Wi-Fi settings, to set a network's proxy back to None. */
    WIFI_SETTINGS("Open Wi-Fi settings"),
    /** In-app: the full-lockdown (device owner) sheet. */
    FULL_LOCKDOWN_SHEET("Learn more"),
    /** In-app: how to reinstall esc so banking apps accept the guard. */
    BANKING_STEPS("Show steps")
}

/** One checklist row. [title] and [detail] are neutral, user-facing text. */
data class HealthCheck(
    val item: HealthItem,
    val status: HealthStatus,
    val title: String,
    val detail: String,
    val fix: HealthFix? = null
)

/** The one-line summary for the hero, the top-bar pill and notifications. */
sealed interface HealthVerdict {
    /** Short label for the pill. */
    val label: String

    /** Sentence for the hero. */
    val headline: String

    data object FullyProtected : HealthVerdict {
        override val label = "PROTECTED"
        override val headline = "Fully protected"
    }

    /**
     * Protection is on with [count] problems. [critical] when a core layer (guard or uninstall
     * protection) is off.
     */
    data class Attention(val count: Int, val critical: Boolean) : HealthVerdict {
        override val label = "NEEDS ATTENTION"
        override val headline = if (count == 1) "1 thing needs attention" else "$count things need attention"
    }

    data object Off : HealthVerdict {
        override val label = "OFF"
        override val headline = "Protection is off"
    }
}

/** The health checklist and its verdict, from the device facts and the protection state. */
data class ProtectionHealth(val checks: List<HealthCheck>, val verdict: HealthVerdict) {

    /** Rows that need action, failures first. */
    val problems: List<HealthCheck> get() = checks.filter { it.status.isProblem }.sortedBy { if (it.status == HealthStatus.FAIL) 0 else 1 }

    operator fun get(item: HealthItem): HealthCheck? = checks.firstOrNull { it.item == item }

    companion object {
        private val CORE = setOf(HealthItem.GUARD, HealthItem.UNINSTALL_PROTECTION)

        fun from(health: DeviceHealth, state: ProtectionState): ProtectionHealth {
            val checks = checks(health, state)
            val problems = checks.filter { it.status.isProblem }
            val verdict = when {
                !state.active -> HealthVerdict.Off
                problems.isEmpty() -> HealthVerdict.FullyProtected
                else -> HealthVerdict.Attention(problems.size, critical = problems.any { it.item in CORE && it.status == HealthStatus.FAIL })
            }
            return ProtectionHealth(checks, verdict)
        }

        /** The rows, in [HealthItem] order. Rows that only matter when something is wrong are left out when it isn't. */
        fun checks(h: DeviceHealth, p: ProtectionState): List<HealthCheck> = buildList {
            add(
                if (h.guardOn) HealthCheck(HealthItem.GUARD, HealthStatus.OK, "Guard", "On. Closes blocked sites and searches as you type.")
                else HealthCheck(HealthItem.GUARD, HealthStatus.FAIL, "Guard", "Off. Turn esc back on in Accessibility settings.", HealthFix.GUARD_SETTINGS)
            )
            add(
                when {
                    !h.lockInstalled -> HealthCheck(
                        HealthItem.UNINSTALL_PROTECTION, HealthStatus.FAIL, "Uninstall protection",
                        "esc lock isn't installed. It holds the uninstall lock in a separate app, so banking apps keep working.",
                        HealthFix.INSTALL_LOCK
                    )
                    !h.adminOn -> HealthCheck(
                        HealthItem.UNINSTALL_PROTECTION, HealthStatus.FAIL, "Uninstall protection",
                        "Off. esc lock could be removed.", HealthFix.UNINSTALL_PROTECTION
                    )
                    h.deviceOwner -> HealthCheck(
                        HealthItem.UNINSTALL_PROTECTION, HealthStatus.OK, "Uninstall protection",
                        "On. Full lockdown keeps esc and esc lock installed."
                    )
                    else -> HealthCheck(
                        HealthItem.UNINSTALL_PROTECTION, HealthStatus.OK, "Uninstall protection",
                        "On. esc lock can't be removed, and it locks the screen if esc is. Full lockdown keeps esc itself installed too."
                    )
                }
            )
            if (h.adminOn && !h.forceLockGranted) {
                add(
                    HealthCheck(
                        HealthItem.FORCE_LOCK, HealthStatus.ATTENTION, "Screen lock on switch-off",
                        "Allow esc lock to lock the screen when someone tries to switch uninstall protection off.",
                        HealthFix.FORCE_LOCK_REGRANT
                    )
                )
            }
            add(
                if (h.secureLockScreen) HealthCheck(HealthItem.SCREEN_LOCK, HealthStatus.OK, "Screen lock", "Set. Switching protection layers off needs your unlock.")
                else HealthCheck(
                    HealthItem.SCREEN_LOCK, HealthStatus.FAIL, "Screen lock",
                    "None set. Without a PIN, pattern or password, uninstall protection can be switched off in a few taps.",
                    HealthFix.SCREEN_LOCK
                )
            )
            add(dnsCheck(h, p))
            add(browsersCheck(h, p))
            if (h.extraProfiles > 0) {
                add(
                    HealthCheck(
                        HealthItem.PROFILES, HealthStatus.ATTENTION, "Private space or second profile",
                        "Browsers in it are closed on sight too, but it's safest to delete it in Settings.",
                        HealthFix.PROFILES
                    )
                )
            }
            add(
                if (h.batteryUnrestricted) HealthCheck(HealthItem.BATTERY, HealthStatus.OK, "Battery", "Unrestricted. Android won't stop esc to save power.")
                else HealthCheck(HealthItem.BATTERY, HealthStatus.ATTENTION, "Battery", "Restricted. Android may stop esc to save power.", HealthFix.BATTERY)
            )
            add(
                when {
                    !h.notificationsAllowed -> HealthCheck(HealthItem.NOTIFICATIONS, HealthStatus.ATTENTION, "Notifications", "Off. esc can't tell you if the guard stops.", HealthFix.NOTIFICATIONS)
                    !h.alertsChannelOn -> HealthCheck(
                        HealthItem.NOTIFICATIONS, HealthStatus.ATTENTION, "Notifications",
                        "Protection alerts are off. esc can't tell you if the guard stops.", HealthFix.NOTIFICATIONS
                    )
                    else -> HealthCheck(HealthItem.NOTIFICATIONS, HealthStatus.OK, "Notifications", "Allowed. esc can tell you if the guard stops.")
                }
            )
            when (h.hibernationExempt) {
                true -> add(HealthCheck(HealthItem.HIBERNATION, HealthStatus.OK, "Unused-app pause", "Off for esc. Android won't pause it."))
                // The switch sits on esc's App info page, which stays closed while protection is
                // on (it also has Force stop), so it can only be changed before protection starts.
                false -> add(
                    if (p.active) HealthCheck(
                        HealthItem.HIBERNATION, HealthStatus.OPTIONAL, "Unused-app pause",
                        "On. Set before protection starts. Opening esc now and then keeps Android from pausing it."
                    ) else HealthCheck(
                        HealthItem.HIBERNATION, HealthStatus.ATTENTION, "Unused-app pause",
                        "On. Android may pause esc if you don't open it for a while.",
                        HealthFix.HIBERNATION
                    )
                )
                null -> Unit
            }
            add(
                if (!h.debuggingOn) HealthCheck(HealthItem.USB_DEBUGGING, HealthStatus.OK, "Debugging", "Off.")
                else HealthCheck(
                    HealthItem.USB_DEBUGGING,
                    // Full lockdown is meant to rule this out: debugging still on then is a real hole.
                    if (h.deviceOwner && p.active) HealthStatus.FAIL else HealthStatus.ATTENTION,
                    "Debugging",
                    "${if (h.adbWifiEnabled && !h.adbEnabled) "Wireless" else "USB"} debugging is on. A computer could switch protection off.",
                    HealthFix.DEVELOPER_OPTIONS
                )
            )
            if (h.vpnActive) {
                add(
                    HealthCheck(
                        HealthItem.VPN, HealthStatus.ATTENTION, "VPN",
                        "A VPN is on. It can send traffic around the DNS filter.",
                        HealthFix.VPN_SETTINGS
                    )
                )
            }
            if (h.proxyActive) {
                add(
                    HealthCheck(
                        HealthItem.PROXY, HealthStatus.ATTENTION, "Proxy",
                        "A proxy is set for this network. It can send traffic around the DNS filter, so Chrome stays closed. Set the network's proxy to None.",
                        HealthFix.WIFI_SETTINGS
                    )
                )
            }
            if (h.guardOnShortcut == true) {
                add(
                    HealthCheck(
                        HealthItem.GUARD_SHORTCUT, HealthStatus.ATTENTION, "Accessibility shortcut",
                        "A shortcut can switch the guard off. Remove esc from the accessibility shortcut.",
                        HealthFix.GUARD_SETTINGS
                    )
                )
            }
            if (h.storeInstalled == false) {
                // Not a protection gap, so it never turns the verdict to "needs attention".
                add(
                    HealthCheck(
                        HealthItem.BANKING_APPS, HealthStatus.OPTIONAL, "Banking apps",
                        if (h.guardOn) "Some banking apps, like InstaPay, won't open while the guard is on, because esc wasn't installed from a store. Reinstall it from a computer to fix this."
                        else "Some banking apps, like InstaPay, won't open once the guard is on, because esc wasn't installed from a store. Reinstall it from a computer first.",
                        HealthFix.BANKING_STEPS
                    )
                )
            }
            add(
                if (h.deviceOwner) HealthCheck(
                    HealthItem.FULL_LOCKDOWN, HealthStatus.OK, "Full lockdown",
                    if (h.lockdownBlocksDebugging) "On. Safe mode, factory reset, sideloading and USB debugging are off."
                    else "On. Safe mode, factory reset and sideloading are off. This test build leaves USB debugging on."
                )
                else HealthCheck(
                    HealthItem.FULL_LOCKDOWN, HealthStatus.OPTIONAL, "Full lockdown",
                    "Optional upgrade. Closes safe mode and factory reset too. Set once from a computer.",
                    HealthFix.FULL_LOCKDOWN_SHEET
                )
            )
        }

        private fun dnsCheck(h: DeviceHealth, p: ProtectionState): HealthCheck {
            val inUse = h.dnsFilterInUse
            return when {
                !h.privateDnsSupported -> HealthCheck(
                    HealthItem.DNS, HealthStatus.OPTIONAL, "Family DNS filter",
                    "Needs Android 9 or later. This phone doesn't have Private DNS, so the guard and Chrome's own filters cover it."
                )
                inUse != null -> HealthCheck(HealthItem.DNS, HealthStatus.OK, "Family DNS filter", "${inUse.title}. Phone-wide, in every app and browser.")
                h.deviceOwner && p.active -> HealthCheck(
                    HealthItem.DNS, HealthStatus.ATTENTION, "Family DNS filter",
                    "Being applied. If this stays, check the network connection."
                )
                else -> HealthCheck(
                    HealthItem.DNS, HealthStatus.FAIL, "Family DNS filter",
                    "Not set. Private DNS is a phone-wide setting: set it to ${p.dnsFilter.title}.",
                    HealthFix.DNS_STEPS
                )
            }
        }

        private fun browsersCheck(h: DeviceHealth, p: ProtectionState): HealthCheck {
            val title = if (p.blockAllBrowsers) "Every browser" else "Other browsers"
            val visible = h.visibleOtherBrowsers.size
            return when {
                h.otherBrowsers.isEmpty() -> HealthCheck(
                    HealthItem.OTHER_BROWSERS, HealthStatus.OK, title,
                    if (p.blockAllBrowsers) "None installed." else "None installed. Chrome only."
                )
                visible == 0 -> HealthCheck(HealthItem.OTHER_BROWSERS, HealthStatus.OK, title, "Hidden by full lockdown.")
                h.guardOn -> HealthCheck(
                    HealthItem.OTHER_BROWSERS, HealthStatus.OK, title,
                    "${countPhrase(visible)} installed. Closed on sight."
                )
                else -> HealthCheck(
                    HealthItem.OTHER_BROWSERS, HealthStatus.FAIL, title,
                    "${countPhrase(visible)} installed and usable while the guard is off.",
                    HealthFix.GUARD_SETTINGS
                )
            }
        }

        private fun countPhrase(n: Int) = if (n == 1) "1 browser" else "$n browsers"
    }
}
