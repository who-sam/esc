package app.esc.hell.lock

import android.content.Context
import android.content.SharedPreferences

/**
 * What esc lock remembers, in device-protected storage so it answers before the first unlock
 * after a reboot: whether protection is on (esc pushes it on every change) and which packages it
 * hid as device owner.
 */
internal class LockState(context: Context) {
    private val prefs: SharedPreferences = context.createDeviceProtectedStorageContext()
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Protection on, or null when esc hasn't said yet (fresh install, data cleared). */
    var protectionActive: Boolean?
        get() = if (prefs.contains(KEY_ACTIVE)) prefs.getBoolean(KEY_ACTIVE, false) else null
        set(value) {
            prefs.edit().apply { if (value == null) remove(KEY_ACTIVE) else putBoolean(KEY_ACTIVE, value) }.commit()
        }

    var hiddenPackages: Set<String>
        get() = prefs.getStringSet(KEY_HIDDEN, emptySet())?.toSet() ?: emptySet()
        set(value) {
            prefs.edit().putStringSet(KEY_HIDDEN, value).apply()
        }

    private companion object {
        const val PREFS = "esc_lock"
        const val KEY_ACTIVE = "protection_active"
        const val KEY_HIDDEN = "hidden_packages"
    }
}
