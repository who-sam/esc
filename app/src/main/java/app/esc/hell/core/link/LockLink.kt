package app.esc.hell.core.link

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.annotation.WorkerThread
import app.esc.link.LockProtocol

/** What esc lock reports about itself. */
data class LockStatus(
    val adminActive: Boolean,
    val forceLock: Boolean,
    val deviceOwner: Boolean,
    val hidden: Set<String>,
    val dnsHost: String?,
    val dnsStatus: String?,
    val dnsAtMs: Long,
    val version: Long
) {
    companion object {
        fun from(b: Bundle): LockStatus = LockStatus(
            adminActive = b.getBoolean(LockProtocol.KEY_ADMIN),
            forceLock = b.getBoolean(LockProtocol.KEY_FORCE_LOCK),
            deviceOwner = b.getBoolean(LockProtocol.KEY_OWNER),
            hidden = b.getStringArrayList(LockProtocol.KEY_HIDDEN)?.toSet().orEmpty(),
            dnsHost = b.getString(LockProtocol.KEY_DNS_HOST),
            dnsStatus = b.getString(LockProtocol.KEY_DNS_STATUS),
            dnsAtMs = b.getLong(LockProtocol.KEY_DNS_AT),
            version = b.getLong(LockProtocol.KEY_VERSION)
        )
    }
}

/**
 * esc's side of the link to esc lock, the separate app that holds device admin and device owner
 * (see [LockProtocol] for why). Provider calls cross into esc lock's process and may start it:
 * call them off the main thread. The `is…` checks are local and cheap.
 */
object LockLink {
    private const val TAG = "EscLockLink"
    private val uri: Uri = Uri.parse("content://${LockProtocol.LOCK_AUTHORITY}")

    val adminComponent = ComponentName(LockProtocol.LOCK_PACKAGE, LockProtocol.LOCK_RECEIVER)

    /** esc lock is installed and signed with esc's key (a look-alike doesn't count). */
    fun isInstalled(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(LockProtocol.LOCK_PACKAGE, 0)
        context.packageManager.checkSignatures(LockProtocol.LOCK_PACKAGE, context.packageName) == PackageManager.SIGNATURE_MATCH
    }.getOrDefault(false)

    /** esc lock's device admin is active. No IPC. */
    fun isAdminActive(context: Context): Boolean = runCatching {
        context.getSystemService(DevicePolicyManager::class.java)?.isAdminActive(adminComponent) == true
    }.getOrDefault(false) && isInstalled(context)

    /** esc lock is the device owner. No IPC. */
    fun isDeviceOwner(context: Context): Boolean = runCatching {
        context.getSystemService(DevicePolicyManager::class.java)?.isDeviceOwnerApp(LockProtocol.LOCK_PACKAGE) == true
    }.getOrDefault(false) && isInstalled(context)

    @WorkerThread
    fun status(context: Context): LockStatus? = call(context, LockProtocol.M_STATUS)?.let(LockStatus::from)

    @WorkerThread
    fun setProtection(context: Context, active: Boolean): LockStatus? =
        call(context, LockProtocol.M_SET_PROTECTION, Bundle().apply { putBoolean(LockProtocol.KEY_ACTIVE, active) })?.let(LockStatus::from)

    @WorkerThread
    fun apply(context: Context, dnsHost: String?, hide: Set<String>, chromePolicy: Bundle): LockStatus? =
        call(context, LockProtocol.M_APPLY, Bundle().apply {
            putString(LockProtocol.KEY_DNS_HOST, dnsHost)
            putStringArrayList(LockProtocol.KEY_HIDE, ArrayList(hide))
            putBundle(LockProtocol.KEY_CHROME_POLICY, chromePolicy)
        })?.let(LockStatus::from)

    @WorkerThread
    fun release(context: Context): LockStatus? = call(context, LockProtocol.M_RELEASE)?.let(LockStatus::from)

    @WorkerThread
    fun removeDeviceOwner(context: Context): Boolean = call(context, LockProtocol.M_REMOVE_OWNER)?.getBoolean(LockProtocol.KEY_OK) == true

    @WorkerThread
    fun removeAdmin(context: Context): Boolean = call(context, LockProtocol.M_REMOVE_ADMIN)?.getBoolean(LockProtocol.KEY_OK) == true

    /** Android's "activate device admin" screen for esc lock. */
    fun activateIntent(explanation: String): Intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
        putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
        putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, explanation)
    }

    private fun call(context: Context, method: String, extras: Bundle? = null): Bundle? {
        if (!isInstalled(context)) return null
        return runCatching { context.contentResolver.call(uri, method, null, extras) }
            .onFailure { Log.w(TAG, method, it) }
            .getOrNull()
    }
}
