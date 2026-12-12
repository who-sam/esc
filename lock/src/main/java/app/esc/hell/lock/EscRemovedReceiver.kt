package app.esc.hell.lock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.esc.link.LockProtocol

/**
 * esc was uninstalled. Without full lockdown esc lock can't stop that, but while protection was on
 * it locks the screen at once, so whoever did it has to unlock again and esc can be reinstalled.
 * With full lockdown esc can't be uninstalled at all.
 */
class EscRemovedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_PACKAGE_FULLY_REMOVED) return
        if (intent.data?.schemeSpecificPart != LockProtocol.ESC_PACKAGE) return
        if (LockState(context).protectionActive == true) LockAdminReceiver.lockScreen(context)
    }
}
