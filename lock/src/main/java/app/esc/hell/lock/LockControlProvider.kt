package app.esc.hell.lock

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import app.esc.link.LockProtocol

/**
 * esc's remote control for esc lock. Answers `call()` only from esc (or esc lock itself), checked
 * by package name and signing key; every other caller gets null. No rows: query/insert do nothing.
 */
class LockControlProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val context = context ?: return null
        if (!LockProtocol.isTrustedCaller(context, callingPackage)) {
            Log.w(TAG, "refused $method from $callingPackage")
            return null
        }
        val state = LockState(context)
        return when (method) {
            LockProtocol.M_STATUS -> status(context)
            LockProtocol.M_SET_PROTECTION -> {
                state.protectionActive = extras?.getBoolean(LockProtocol.KEY_ACTIVE) == true
                status(context)
            }
            LockProtocol.M_APPLY -> {
                state.protectionActive = true
                LockPolicy.apply(
                    context,
                    host = extras?.getString(LockProtocol.KEY_DNS_HOST),
                    hide = extras?.getStringArrayList(LockProtocol.KEY_HIDE)?.toSet().orEmpty(),
                    chromePolicy = extras?.getBundle(LockProtocol.KEY_CHROME_POLICY)
                )
                status(context)
            }
            LockProtocol.M_RELEASE -> {
                state.protectionActive = false
                LockPolicy.release(context)
                status(context)
            }
            LockProtocol.M_REMOVE_OWNER -> Bundle().apply {
                putBoolean(LockProtocol.KEY_OK, state.protectionActive != true && LockPolicy.removeDeviceOwner(context))
            }
            LockProtocol.M_REMOVE_ADMIN -> Bundle().apply {
                putBoolean(LockProtocol.KEY_OK, state.protectionActive != true && LockPolicy.removeAdmin(context))
            }
            else -> null
        }
    }

    private fun status(context: android.content.Context): Bundle = Bundle().apply {
        putBoolean(LockProtocol.KEY_ADMIN, LockPolicy.isAdminActive(context))
        putBoolean(LockProtocol.KEY_FORCE_LOCK, LockPolicy.hasForceLock(context))
        putBoolean(LockProtocol.KEY_OWNER, LockPolicy.isDeviceOwner(context))
        putStringArrayList(LockProtocol.KEY_HIDDEN, ArrayList(LockState(context).hiddenPackages))
        LockPolicy.lastDnsResult?.let {
            putString(LockProtocol.KEY_DNS_HOST, it.host)
            putString(LockProtocol.KEY_DNS_STATUS, it.status.name)
            putLong(LockProtocol.KEY_DNS_AT, it.atMs)
        }
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        putLong(LockProtocol.KEY_VERSION, if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong())
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private companion object {
        const val TAG = "EscLock"
    }
}
