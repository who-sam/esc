package app.esc.link

import android.content.Context
import android.content.pm.PackageManager

/**
 * The contract between esc (`app.esc.hell`, the app and its accessibility guard) and esc lock
 * (`app.esc.hell.lock`, the device admin and, with full lockdown, the device owner).
 *
 * They are two apps because some banking apps (InstaPay, for one) refuse to start while one app
 * is both an enabled accessibility service and an active device admin. Split across two apps,
 * neither is both.
 *
 * Each app exposes a ContentProvider whose `call()` accepts only the other app, checked by
 * package name and by signing key ([isTrustedCaller]). This file is compiled into both apps
 * (see `shared/link` in each module's build file), so the names can't drift apart.
 */
object LockProtocol {
    const val ESC_PACKAGE = "app.esc.hell"
    const val LOCK_PACKAGE = "app.esc.hell.lock"
    const val LOCK_RECEIVER = "app.esc.hell.lock.LockAdminReceiver"

    /** esc lock's label in Settings and in the guard's checks. */
    const val LOCK_LABEL = "esc lock"

    /** esc lock's provider (esc calls it). */
    const val LOCK_AUTHORITY = "app.esc.hell.lock.control"

    /** esc's provider (esc lock calls it). */
    const val ESC_AUTHORITY = "app.esc.hell.link"

    // --- Methods esc lock answers ---------------------------------------------------------------

    /** Returns [KEY_ADMIN], [KEY_FORCE_LOCK], [KEY_OWNER], [KEY_HIDDEN], [KEY_DNS_HOST], [KEY_DNS_STATUS], [KEY_DNS_AT], [KEY_VERSION]. */
    const val M_STATUS = "status"

    /** [KEY_ACTIVE]: protection on or off. esc lock keeps it for its deactivation answer. */
    const val M_SET_PROTECTION = "setProtection"

    /**
     * Protection is on: [KEY_ACTIVE] = true, and, as device owner, apply full lockdown with
     * [KEY_DNS_HOST], [KEY_HIDE] (the exact set of packages to keep hidden) and [KEY_CHROME_POLICY].
     * Returns [KEY_HIDDEN].
     */
    const val M_APPLY = "apply"

    /** Protection is off: lift every full-lockdown policy. */
    const val M_RELEASE = "release"

    /** Give up device owner (protection must be off). Returns [KEY_OK]. */
    const val M_REMOVE_OWNER = "removeOwner"

    /** Deactivate the device admin (protection must be off). Returns [KEY_OK]. */
    const val M_REMOVE_ADMIN = "removeAdmin"

    // --- Methods esc answers ----------------------------------------------------------------------

    /** esc lock's admin changed: [KEY_EVENT] is one of the EVENT_ values. */
    const val M_ADMIN_EVENT = "adminEvent"

    /** Returns [KEY_ACTIVE]. esc lock asks when it has no stored state (first start, data cleared). */
    const val M_PROTECTION = "protection"

    const val EVENT_ENABLED = "enabled"
    const val EVENT_DISABLED = "disabled"
    const val EVENT_PROVISIONED = "provisioned"

    // --- Keys ---------------------------------------------------------------------------------------

    const val KEY_ACTIVE = "active"
    const val KEY_ADMIN = "admin"
    const val KEY_FORCE_LOCK = "forceLock"
    const val KEY_OWNER = "owner"
    const val KEY_HIDDEN = "hidden"
    const val KEY_HIDE = "hide"
    const val KEY_DNS_HOST = "dnsHost"
    const val KEY_DNS_STATUS = "dnsStatus"
    const val KEY_DNS_AT = "dnsAt"
    const val KEY_CHROME_POLICY = "chromePolicy"
    const val KEY_VERSION = "version"
    const val KEY_EVENT = "event"
    const val KEY_OK = "ok"

    /**
     * esc lock's deactivation warning carries this, so the guard backs out of that dialog in any
     * system language (esc lock writes the text itself).
     */
    const val ADMIN_WARNING_MARKER = "uninstall lock stays on"

    /** esc lock's answer while protection is on. Must contain [ADMIN_WARNING_MARKER]. */
    const val ADMIN_WARNING_TEXT = "Protection is on: esc's uninstall lock stays on until your friend's code turns protection off."

    /** True when [callingPackage] is esc or esc lock and is signed with the same key as this app. */
    fun isTrustedCaller(context: Context, callingPackage: String?): Boolean {
        if (callingPackage != ESC_PACKAGE && callingPackage != LOCK_PACKAGE) return false
        return runCatching {
            context.packageManager.checkSignatures(callingPackage, context.packageName) == PackageManager.SIGNATURE_MATCH
        }.getOrDefault(false)
    }
}
