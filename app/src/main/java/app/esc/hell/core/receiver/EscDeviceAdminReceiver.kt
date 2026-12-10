package app.esc.hell.core.receiver

import android.app.admin.DeviceAdminInfo
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import app.esc.hell.core.notify.EscNotifications
import app.esc.hell.core.platform.deviceProtectedContext
import app.esc.hell.core.platform.escRepository
import app.esc.hell.data.EscStorage
import app.esc.hell.domain.TamperGuardDetector
import app.esc.hell.model.TamperKind
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Device admin (blocks uninstall while active) and, once set with
 * `adb shell dpm set-device-owner app.esc.hell/.core.receiver.EscDeviceAdminReceiver`, device owner.
 *
 * Only [onDisableRequested] runs on the main thread, because Android waits for its answer;
 * everything else is moved to a background thread with [goAsync].
 */
class EscDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        runInBackground(context, "enabled") { app ->
            EscNotifications.cancelGuardAlert(app, EscNotifications.AlertKind.ADMIN_OFF)
            app.escRepository().syncLockdown()
        }
    }

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        super.onProfileProvisioningComplete(context, intent)
        runInBackground(context, "provisioned") { app -> app.escRepository().syncLockdown() }
    }

    /**
     * Runs before Android shows the "deactivate?" confirmation. Android only waits about two
     * seconds for this answer and removes the admin with no dialog at all if it is late, which a
     * cold start right after a reboot can be. So this path reads one boolean straight from the
     * device-protected prefs and never builds the repository.
     *
     * While protection is on, the screen is locked at once (when the force-lock policy was
     * granted), so deactivating needs another unlock, and the warning carries
     * [TamperGuardDetector.ADMIN_WARNING_MARKER], which the accessibility guard backs out of in any
     * system language.
     */
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        if (!isProtectionOnCold(context)) return OFF_TEXT
        lockScreen(context)
        return "Protection is on: $WARNING_TEXT"
    }

    /**
     * Uninstall protection was switched off. While protection is on this is logged to the
     * timeline and a high-priority alert asks the user to switch it back on (its tap action
     * reopens the activation screen; Android doesn't let a receiver open it directly).
     */
    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        if (!isProtectionOnCold(context)) return
        runInBackground(context, "disabled") { app ->
            val repository = app.escRepository()
            if (!repository.isProtectionActive()) return@runInBackground
            repository.recordTamperEvent(TamperKind.ADMIN_DEACTIVATION)
            EscNotifications.postGuardAlert(app, EscNotifications.AlertKind.ADMIN_OFF)
        }
    }

    companion object {
        private const val TAG = "EscAdmin"

        /** Must contain [TamperGuardDetector.ADMIN_WARNING_MARKER]. */
        const val WARNING_TEXT = "esc's uninstall lock stays on until your friend's code turns protection off."

        private const val OFF_TEXT = "Turning this off lets esc be uninstalled."

        private val background: ExecutorService by lazy {
            Executors.newSingleThreadExecutor { r -> Thread(r, "esc-admin").apply { isDaemon = true } }
        }

        /** Protection on/off, read without building the repository (see [onDisableRequested]). */
        private fun isProtectionOnCold(context: Context): Boolean = runCatching {
            context.deviceProtectedContext()
                .getSharedPreferences(EscStorage.PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(EscStorage.KEY_PROT_ACTIVE, false)
        }.onFailure { Log.w(TAG, "cold read", it) }.getOrDefault(false)

        /**
         * Locks the screen. An admin activated before the force-lock policy was added doesn't hold
         * it until it is granted again, so check first instead of letting lockNow throw.
         */
        private fun lockScreen(context: Context) {
            runCatching {
                val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return
                val admin = ComponentName(context, EscDeviceAdminReceiver::class.java)
                if (dpm.hasGrantedPolicy(admin, DeviceAdminInfo.USES_POLICY_FORCE_LOCK)) {
                    dpm.lockNow()
                } else {
                    Log.w(TAG, "force-lock not granted; re-grant it from the protection checks")
                }
            }.onFailure { Log.w(TAG, "lockNow", it) }
        }

        private fun BroadcastReceiver.runInBackground(context: Context, what: String, block: (Context) -> Unit) {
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
