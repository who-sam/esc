package app.esc.hell.core.receiver

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import app.esc.hell.core.platform.escRepository

/**
 * Device admin (blocks uninstall while active) and, once set with
 * `adb shell dpm set-device-owner app.esc.hell/.core.receiver.EscDeviceAdminReceiver`, device owner.
 */
class EscDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        val repo = context.escRepository()
        repo.setAntiTamperEnabled(true)
        repo.syncLockdown()
    }

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        super.onProfileProvisioningComplete(context, intent)
        context.escRepository().syncLockdown()
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return if (context.escRepository().isProtectionActive()) {
            "Protection is on. Turning this off lets esc be uninstalled."
        } else {
            "Turning this off lets esc be uninstalled."
        }
    }
}
