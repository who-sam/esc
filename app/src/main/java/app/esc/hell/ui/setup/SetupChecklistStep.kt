package app.esc.hell.ui.setup

import app.esc.hell.core.link.LockInstaller
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.esc.hell.core.platform.DeviceHealth
import app.esc.hell.core.platform.OemBackgroundHelper
import app.esc.hell.core.platform.launchFix
import app.esc.hell.core.platform.openAppInfo
import app.esc.hell.domain.HealthFix
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.HealthRow
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.StatusTone

/** The three switches protection can't start without, in checklist order. */
internal enum class SetupRequirement(val missingReason: String) {
    GUARD("Turn on the guard to continue. Without it esc can't close anything."),
    UNINSTALL("Turn on uninstall protection to continue. Without it esc could simply be uninstalled with no trace."),
    SCREEN_LOCK("Set a screen lock to continue. Without one, uninstall protection can be switched off in a few taps.")
}

/** What's still missing, or null while the phone is being checked. Full lockdown covers uninstall protection. */
internal fun missingRequirements(device: DeviceHealth?): List<SetupRequirement>? = device?.let { d ->
    buildList {
        if (!d.guardOn) add(SetupRequirement.GUARD)
        if (!d.adminOn && !d.deviceOwner) add(SetupRequirement.UNINSTALL)
        if (!d.secureLockScreen) add(SetupRequirement.SCREEN_LOCK)
    }
}

/** One sentence for the disabled Continue button: the first missing switch, or "checking". */
internal fun requirementsReason(device: DeviceHealth?): String? {
    val missing = missingRequirements(device) ?: return "Checking this phone…"
    return missing.firstOrNull()?.missingReason
}

private fun tone(ok: Boolean?, problem: StatusTone): StatusTone = when (ok) {
    null -> StatusTone.NEUTRAL
    true -> StatusTone.OK
    false -> problem
}

private fun word(ok: Boolean?, problemWord: String, okWord: String = "Done"): String = when (ok) {
    null -> "Checking"
    true -> okWord
    false -> problemWord
}

/**
 * 4. The live permissions checklist. Each row reflects the phone as probed on return from
 * Settings, so a row turns green (with a small pop) by itself. Three rows are required.
 */
@Composable
internal fun ChecklistStep(env: SetupEnv) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val d = env.health.device
    val oem = remember { OemBackgroundHelper.stepFor(context) }

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        env.health.refresh()
    }
    fun fix(f: HealthFix) {
        context.launchFix(f)
    }

    // Installing esc lock is the first half of uninstall protection: once it is in, ask Android to activate it.
    val lockInstall by LockInstaller.status.collectAsState()
    LaunchedEffect(lockInstall?.phase) {
        if (lockInstall?.phase == LockInstaller.Phase.DONE && d?.adminOn != true) fix(HealthFix.UNINSTALL_PROTECTION)
    }

    val missing = missingRequirements(d)
    Text(
        when {
            missing == null -> "Checking this phone…"
            missing.isEmpty() -> "All 3 required switches are on."
            else -> "${3 - missing.size} of 3 required switches on."
        },
        style = EscType.label,
        color = if (missing?.isEmpty() == true) c.growth else c.inkMuted,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
    Spacer(Modifier.height(EscSpacing.xl))

    SectionLabel("Required")
    Spacer(Modifier.height(EscSpacing.s))
    EscCard(contentPadding = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.xs)) {
        val guard = d?.guardOn
        PopWhenDone(guard) {
            HealthRow(
                title = "Guard",
                tone = tone(guard, StatusTone.ALERT),
                stateLabel = word(guard, "Off", "On"),
                detail = if (guard == true) "Closes blocked sites and searches as you type."
                else "Android's accessibility service. It reads what's on screen only to spot blocked pages, search boxes and settings that would switch esc off. It also sends your messages to your friend on WhatsApp. Nothing it reads is saved, and esc has no internet permission.",
                actionLabel = if (guard == false) "Turn on" else null,
                onAction = if (guard == false) ({ fix(HealthFix.GUARD_SETTINGS) }) else null
            )
        }
        Hairline()
        val uninstall = d?.let { it.adminOn || it.deviceOwner }
        PopWhenDone(uninstall) {
            HealthRow(
                title = "Uninstall protection",
                tone = tone(uninstall, StatusTone.ALERT),
                stateLabel = word(uninstall, "Off", "On"),
                detail = when {
                    d?.deviceOwner == true -> "Covered by full lockdown."
                    uninstall == true -> "esc lock can't be removed while protection is on, and it locks the screen if esc is."
                    lockInstall?.phase == LockInstaller.Phase.FAILED -> lockInstall!!.text
                    d?.lockInstalled == false -> "Installs esc lock, a small companion app that holds the uninstall lock. It is separate from esc so banking apps keep working."
                    else -> "Stops esc lock from being removed while protection is on, and locks the screen if esc is."
                },
                actionLabel = if (uninstall == false) (if (d?.lockInstalled == false) "Install" else "Turn on") else null,
                onAction = if (uninstall == false) ({ fix(if (d?.lockInstalled == false) HealthFix.INSTALL_LOCK else HealthFix.UNINSTALL_PROTECTION) }) else null
            )
        }
        Hairline()
        val lock = d?.secureLockScreen
        PopWhenDone(lock) {
            HealthRow(
                title = "Screen lock",
                tone = tone(lock, StatusTone.ALERT),
                stateLabel = word(lock, "Not set", "Set"),
                detail = if (lock == true) "Switching protection layers off needs your unlock."
                else "A PIN, pattern or password. Without one, uninstall protection can be switched off in a few taps.",
                actionLabel = if (lock == false) "Set one" else null,
                onAction = if (lock == false) ({ fix(HealthFix.SCREEN_LOCK) }) else null
            )
        }
    }

    AnimatedVisibility(visible = d?.guardOn == false) {
        EscCard(Modifier.padding(top = EscSpacing.m)) {
            Text("Guard switch greyed out?", style = EscType.titleSmall, color = c.ink)
            Spacer(Modifier.height(6.dp))
            Text(
                "Android restricts this for apps installed from a file. Open App info, tap the ⋮ menu in the top corner, choose Allow restricted settings, then try again.",
                style = EscType.bodySmall,
                color = c.inkMuted
            )
            Spacer(Modifier.height(EscSpacing.m))
            SecondaryButton(
                "Open App info",
                onClick = {
                    env.repo.beginSystemSettingsVisit()
                    context.openAppInfo()
                },
                compact = true
            )
        }
    }

    Spacer(Modifier.height(EscSpacing.xl))
    SectionLabel("Recommended")
    Spacer(Modifier.height(EscSpacing.s))
    EscCard(contentPadding = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.xs)) {
        val battery = d?.batteryUnrestricted
        PopWhenDone(battery) {
            HealthRow(
                title = "Battery",
                tone = tone(battery, StatusTone.ATTENTION),
                stateLabel = word(battery, "Restricted", "Unrestricted"),
                detail = if (battery == true) "Android won't stop esc to save power." else "Let esc run in the background so Android never pauses the guard.",
                actionLabel = if (battery == false) "Allow" else null,
                onAction = if (battery == false) ({ fix(HealthFix.BATTERY) }) else null
            )
        }
        if (oem != null) {
            Hairline()
            HealthRow(
                title = "${oem.brand}: keep esc running",
                tone = StatusTone.OPTIONAL,
                stateLabel = "Check once",
                detail = oem.instruction + ".",
                actionLabel = "Open",
                onAction = {
                    env.repo.beginSystemSettingsVisit()
                    OemBackgroundHelper.open(context, oem)
                }
            )
        }
        Hairline()
        val notify = d?.notificationsAllowed
        PopWhenDone(notify) {
            HealthRow(
                title = "Notifications",
                tone = tone(notify, StatusTone.ATTENTION),
                stateLabel = word(notify, "Off", "Allowed"),
                detail = if (notify == true) "esc can tell you if the guard stops." else "So esc can tell you right away if the guard stops.",
                actionLabel = if (notify == false) "Allow" else null,
                onAction = if (notify == false) ({
                    if (Build.VERSION.SDK_INT >= 33 && !env.draft.notificationAsked) {
                        env.draft.notificationAsked = true
                        notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        fix(HealthFix.NOTIFICATIONS)
                    }
                }) else null
            )
        }
        d?.hibernationExempt?.let { exempt ->
            Hairline()
            PopWhenDone(exempt) {
                HealthRow(
                    title = "Unused-app pause",
                    tone = tone(exempt, StatusTone.ATTENTION),
                    stateLabel = word(exempt, "On", "Off for esc"),
                    detail = if (exempt) "Android won't pause esc." else "Switch off \"Pause app activity if unused\" so Android never pauses esc.",
                    actionLabel = if (!exempt) "Open" else null,
                    onAction = if (!exempt) ({ fix(HealthFix.HIBERNATION) }) else null
                )
            }
        }
        Hairline()
        val debugOff = d?.let { !it.debuggingOn }
        PopWhenDone(debugOff) {
            HealthRow(
                title = "USB debugging",
                tone = tone(debugOff, StatusTone.ATTENTION),
                stateLabel = word(debugOff, "On", "Off"),
                detail = if (debugOff == true) "A computer can't switch esc off."
                else "While it's on, a computer could switch esc off. Turn it off in Developer options now; it's locked once protection is on.",
                actionLabel = if (debugOff == false) "Turn off" else null,
                onAction = if (debugOff == false) ({ fix(HealthFix.DEVELOPER_OPTIONS) }) else null
            )
        }
    }
}
