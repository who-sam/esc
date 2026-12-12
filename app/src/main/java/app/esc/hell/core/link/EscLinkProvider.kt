package app.esc.hell.core.link

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.util.Log
import app.esc.hell.core.notify.EscNotifications
import app.esc.hell.core.platform.escRepository
import app.esc.hell.core.surface.EscWidgets
import app.esc.hell.core.surface.ShieldWidget
import app.esc.hell.model.TamperKind
import app.esc.link.LockProtocol

/**
 * esc lock's way back into esc: its admin was switched on or off, and "is protection on?".
 * Answers only esc lock (package name and signing key), see [LockProtocol.isTrustedCaller].
 */
class EscLinkProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val context = context?.applicationContext ?: return null
        if (!LockProtocol.isTrustedCaller(context, callingPackage)) {
            Log.w(TAG, "refused $method from $callingPackage")
            return null
        }
        val repo = context.escRepository()
        return when (method) {
            LockProtocol.M_PROTECTION -> Bundle().apply { putBoolean(LockProtocol.KEY_ACTIVE, repo.isProtectionActive()) }
            LockProtocol.M_ADMIN_EVENT -> {
                when (extras?.getString(LockProtocol.KEY_EVENT)) {
                    LockProtocol.EVENT_ENABLED, LockProtocol.EVENT_PROVISIONED -> {
                        EscNotifications.cancelGuardAlert(context, EscNotifications.AlertKind.ADMIN_OFF)
                        repo.syncLockdown()
                    }
                    LockProtocol.EVENT_DISABLED -> if (repo.isProtectionActive()) {
                        repo.recordTamperEvent(TamperKind.ADMIN_DEACTIVATION)
                        EscNotifications.postGuardAlert(context, EscNotifications.AlertKind.ADMIN_OFF)
                    }
                }
                // The shield widget lists the uninstall lock.
                EscWidgets.update(context, ShieldWidget::class.java) { ShieldWidget.views(context, repo.state.value) }
                Bundle()
            }
            else -> null
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private companion object {
        const val TAG = "EscLink"
    }
}
