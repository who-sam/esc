package app.esc.hell.lock

import android.app.admin.DeviceAdminInfo
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import app.esc.link.LockProtocol
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * esc lock's device admin, and the device owner once set with
 * `adb shell dpm set-device-owner app.esc.hell.lock/.LockAdminReceiver`.
 *
 * Only [onDisableRequested] answers on the main thread, because Android waits for it (about two
 * seconds, then removes the admin without asking): it reads one stored boolean and nothing else.
 */
class LockAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        inBackground(context, "enabled") { EscLink.adminEvent(it, LockProtocol.EVENT_ENABLED) }
    }

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        super.onProfileProvisioningComplete(context, intent)
        inBackground(context, "provisioned") { EscLink.adminEvent(it, LockProtocol.EVENT_PROVISIONED) }
    }

    /**
     * While protection is on the screen locks at once, so deactivating needs another unlock, and
     * the warning carries [LockProtocol.ADMIN_WARNING_MARKER], which esc's guard backs out of.
     */
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        if (LockState(context).protectionActive != true) return OFF_TEXT
        lockScreen(context)
        return LockProtocol.ADMIN_WARNING_TEXT
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        inBackground(context, "disabled") { EscLink.adminEvent(it, LockProtocol.EVENT_DISABLED) }
    }

    companion object {
        private const val TAG = "EscLock"
        private const val OFF_TEXT = "Turning this off lets esc lock be uninstalled."

        private val background: ExecutorService by lazy {
            Executors.newSingleThreadExecutor { r -> Thread(r, "esc-lock-admin").apply { isDaemon = true } }
        }

        fun component(context: Context) = ComponentName(context, LockAdminReceiver::class.java)

        /** Locks the screen when the force-lock policy was granted. */
        fun lockScreen(context: Context) {
            runCatching {
                val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return
                val admin = component(context)
                if (dpm.isAdminActive(admin) && dpm.hasGrantedPolicy(admin, DeviceAdminInfo.USES_POLICY_FORCE_LOCK)) dpm.lockNow()
            }.onFailure { Log.w(TAG, "lockNow", it) }
        }

        private fun DeviceAdminReceiver.inBackground(context: Context, what: String, block: (Context) -> Unit) {
            val app = context.applicationContext
            val pending = goAsync()
            runCatching {
                background.execute {
                    try {
                        block(app)
                    } catch (t: Throwable) {
                        Log.w(TAG, what, t)
                    } finally {
                        pending.finish()
                    }
                }
            }.onFailure {
                Log.w(TAG, "queue $what", it)
                pending.finish()
            }
        }
    }
}
