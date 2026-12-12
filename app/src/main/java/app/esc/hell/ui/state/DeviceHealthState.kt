package app.esc.hell.ui.state

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.esc.hell.core.link.LockInstaller
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import app.esc.hell.core.platform.DeviceHealth
import app.esc.hell.core.platform.DeviceHealthProbe
import app.esc.hell.domain.ProtectionHealth
import app.esc.hell.model.ProtectionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Live device health for the UI. One instance is created by the shell and passed down, so Home,
 * Protection, Setup and Settings always agree.
 *
 * [device] is null until the first probe finishes (a few milliseconds after first composition);
 * show a neutral "Checking…" state rather than green or red until then.
 */
@Stable
class DeviceHealthState internal constructor(protection: ProtectionState) {
    /** The latest probe, or null before the first one. */
    var device: DeviceHealth? by mutableStateOf(null)
        internal set

    internal var protection: ProtectionState by mutableStateOf(protection)

    internal var refreshRequests by mutableIntStateOf(0)
        private set

    /** The checklist and verdict, or null before the first probe. */
    val health: ProtectionHealth? by derivedStateOf { device?.let { ProtectionHealth.from(it, this.protection) } }

    /** Probes again now, e.g. right after a fix dialog returns inside esc. */
    fun refresh() {
        refreshRequests++
    }

    companion object {
        /** A fixed state for previews and screenshot tests. */
        fun preview(device: DeviceHealth, protection: ProtectionState): DeviceHealthState =
            DeviceHealthState(protection).also { it.device = device }
    }
}

/**
 * Remembers [DeviceHealthState] and re-probes (on a background thread) whenever [resumeTick]
 * changes (the activity resumed), the screen turns on, [protection] changes, or
 * [DeviceHealthState.refresh] is called.
 */
@Composable
fun rememberDeviceHealth(resumeTick: Int, protection: ProtectionState): DeviceHealthState {
    val context = LocalContext.current.applicationContext
    val holder = remember { DeviceHealthState(protection) }
    SideEffect { holder.protection = protection }
    if (LocalInspectionMode.current) return holder

    var screenOnTick by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                screenOnTick++
            }
        }
        val registered = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_ON), Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_ON))
            }
        }.isSuccess
        onDispose { if (registered) runCatching { context.unregisterReceiver(receiver) } }
    }

    // esc lock finishing its install changes several rows.
    val lockInstall by LockInstaller.status.collectAsState()

    // Only fields the probe reads: other protection changes (streak, logs) don't trigger work.
    LaunchedEffect(resumeTick, screenOnTick, holder.refreshRequests, protection.blockAllBrowsers, protection.active, lockInstall?.phase) {
        holder.device = withContext(Dispatchers.IO) { DeviceHealthProbe.probe(context, protection) }
    }
    return holder
}
