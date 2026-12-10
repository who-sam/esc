package app.esc.hell.core.surface

import android.annotation.SuppressLint
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.esc.hell.R
import app.esc.hell.core.surface.EscLaunch.Destination
import app.esc.hell.core.watchdog.EscBackground

/**
 * Quick Settings tile "Urge help": one tap opens the urge flow. It is an action tile, not a
 * toggle, so it always shows as inactive (the system's look for a plain button).
 *
 * On the lock screen, the phone is unlocked first (the system's own prompt, not esc's gate).
 * esc then opens straight to urge help.
 */
class UrgeTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        EscBackground.start(this)
        val tile = qsTile ?: return
        tile.state = Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_urge_label)
        tile.contentDescription = getString(R.string.shortcut_urge_long)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_stat_urge)
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = null
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { openUrge() } else openUrge()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openUrge() {
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(EscLaunch.pendingIntent(this, Destination.URGE, 580))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(EscLaunch.intent(this, Destination.URGE))
        }
    }
}
