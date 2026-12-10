package app.esc.hell.core.surface

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import app.esc.hell.MainActivity

/**
 * The intents every system surface (notifications, the Quick Settings tile, the widget and the
 * launcher shortcut) uses to open esc at a given place.
 *
 * Each destination is a boolean extra on an explicit MainActivity intent. MainActivity (singleTask)
 * reads it in onCreate and onNewIntent. [Destination.URGE] is shown before the unlock gate, like
 * the notice overlay's path. Each destination also has its own action, so PendingIntents for
 * different destinations never replace one another.
 */
object EscLaunch {

    const val EXTRA_OPEN_URGE = "open_urge"
    const val EXTRA_OPEN_CHECKIN = "open_checkin"
    const val EXTRA_OPEN_HEALTH = "open_health"

    enum class Destination(val action: String, val extra: String?, internal val requestCode: Int) {
        HOME("app.esc.hell.action.OPEN", null, 500),
        URGE("app.esc.hell.action.OPEN_URGE", EXTRA_OPEN_URGE, 501),
        CHECK_IN("app.esc.hell.action.OPEN_CHECKIN", EXTRA_OPEN_CHECKIN, 502),
        HEALTH("app.esc.hell.action.OPEN_HEALTH", EXTRA_OPEN_HEALTH, 503)
    }

    /** An explicit intent that opens esc at [destination], ready for startActivity from any context. */
    fun intent(context: Context, destination: Destination): Intent =
        Intent(context, MainActivity::class.java).apply {
            action = destination.action
            destination.extra?.let { putExtra(it, true) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }

    /** An immutable PendingIntent for [intent]; [requestCode] keeps different surfaces apart. */
    fun pendingIntent(context: Context, destination: Destination, requestCode: Int = destination.requestCode): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode,
            intent(context, destination),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
