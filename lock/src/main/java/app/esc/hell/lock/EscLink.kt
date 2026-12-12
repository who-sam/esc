package app.esc.hell.lock

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.Log
import app.esc.link.LockProtocol

/** Calls into esc's provider. Every call may start esc's process: never call on the main thread. */
internal object EscLink {
    private const val TAG = "EscLock"
    private val uri: Uri = Uri.parse("content://${LockProtocol.ESC_AUTHORITY}")

    fun call(context: Context, method: String, extras: Bundle? = null): Bundle? = runCatching {
        context.contentResolver.call(uri, method, null, extras)
    }.onFailure { Log.w(TAG, "esc $method", it) }.getOrNull()

    fun adminEvent(context: Context, event: String) {
        call(context, LockProtocol.M_ADMIN_EVENT, Bundle().apply { putString(LockProtocol.KEY_EVENT, event) })
    }

    /** Asks esc whether protection is on; null when esc can't be reached. */
    fun protectionActive(context: Context): Boolean? =
        call(context, LockProtocol.M_PROTECTION)?.takeIf { it.containsKey(LockProtocol.KEY_ACTIVE) }?.getBoolean(LockProtocol.KEY_ACTIVE)
}
