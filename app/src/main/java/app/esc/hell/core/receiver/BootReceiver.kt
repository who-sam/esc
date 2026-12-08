package app.esc.hell.core.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.esc.hell.core.platform.escRepository

/**
 * Direct-Boot aware receiver that warms up the Device-Protected repository on reboot
 * (both LOCKED_BOOT_COMPLETED before first unlock and BOOT_COMPLETED / USER_UNLOCKED).
 * Android automatically rebinds enabled directBootAware AccessibilityServices on boot.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        try {
            val repo = context.escRepository()
            repo.checkAndCompleteExpiredSession()
            repo.syncLockdown()
            Log.d(TAG, "Direct-boot state restored on $action (strict=${repo.isStrictLockCurrentlyEnforced()})")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore esc state on $action", e)
        }
    }

    companion object {
        private const val TAG = "EscBootReceiver"
    }
}
