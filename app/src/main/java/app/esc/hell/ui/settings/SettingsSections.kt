package app.esc.hell.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.core.platform.SelfUpdater
import app.esc.hell.core.platform.openScreenLockSettings
import app.esc.hell.core.platform.removeDeviceAdmin
import app.esc.hell.core.platform.requestDeviceAdminIntent
import app.esc.hell.data.EscRepository
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ThemePreference
import app.esc.hell.ui.state.DeviceHealthState
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscSwitchRow
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.ListRow
import app.esc.hell.ui.theme.SegmentedControl
import app.esc.hell.ui.theme.TertiaryButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.esc.hell.core.link.LockInstaller
import app.esc.hell.ui.protection.onIo
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState

/** Shown in place of a live state until the first device probe finishes. */
internal const val CHECKING = "Checking…"

// ---------------------------------------------------------------------------------------------
// Privacy
// ---------------------------------------------------------------------------------------------

@Composable
internal fun PrivacySection(
    repo: EscRepository,
    state: EscUiState,
    health: DeviceHealthState,
    messenger: SettingsMessenger
) {
    val context = LocalContext.current
    val secure = health.device?.secureLockScreen
    val subtitle = when (secure) {
        null -> CHECKING
        true -> "Fingerprint, face or your screen lock, so nobody else can read your streak or why-note."
        false -> "This phone has no screen lock yet, so there is nothing to ask for."
    }
    EscSwitchRow(
        title = "Ask for phone unlock to open esc",
        checked = state.requireDeviceUnlock && secure == true,
        onCheckedChange = { on ->
            if (secure == true) {
                repo.setRequireDeviceUnlock(on)
                messenger.show(if (on) "esc will ask for your phone unlock." else "esc opens without asking.")
            }
        },
        subtitle = subtitle,
        enabled = secure == true,
        leading = {
            Icon(EscIcons.Lock, contentDescription = null, tint = EscTheme.colors.inkMuted, modifier = Modifier.size(22.dp))
        }
    )
    if (secure == false) {
        TertiaryButton(
            text = "Set a screen lock",
            onClick = {
                repo.beginSystemSettingsVisit()
                if (!context.openScreenLockSettings()) messenger.show("Couldn't open the lock screen settings.")
            },
            icon = EscIcons.Lock,
            color = EscTheme.colors.ink,
            modifier = Modifier.padding(bottom = EscSpacing.s)
        )
    }
    Hairline()
    ListRow(
        title = "Everything stays on this phone",
        subtitle = "esc has no internet permission. Your streak and notes never leave the phone. Codes and the 7-day wait heads-up go only to your friend.",
        leading = {
            Icon(EscIcons.ShieldCheck, contentDescription = null, tint = EscTheme.colors.inkMuted, modifier = Modifier.size(22.dp))
        }
    )
}

// ---------------------------------------------------------------------------------------------
// Faith
// ---------------------------------------------------------------------------------------------

@Composable
internal fun FaithSection(repo: EscRepository, on: Boolean) {
    EscSwitchRow(
        title = "Islamic reminders",
        checked = on,
        onCheckedChange = { repo.setIslamicReminders(it) },
        subtitle = "Qur'an verses on Home, in urge help and after a slip, and dhikr with a bead counter.",
        leading = {
            Icon(EscIcons.Star, contentDescription = null, tint = EscTheme.colors.inkMuted, modifier = Modifier.size(22.dp))
        }
    )
}

// ---------------------------------------------------------------------------------------------
// Appearance
// ---------------------------------------------------------------------------------------------

@Composable
internal fun AppearanceSection(repo: EscRepository, selected: ThemePreference) {
    val c = EscTheme.colors
    Column {
        Text("Theme", style = EscType.titleSmall, color = c.ink, modifier = Modifier.padding(start = EscSpacing.xs))
        Spacer(Modifier.height(EscSpacing.s))
        SegmentedControl(
            options = ThemePreference.entries,
            selected = selected,
            onSelect = { repo.setThemePreference(it) },
            label = { it.title }
        )
        Spacer(Modifier.height(EscSpacing.s))
        Text(
            if (selected == ThemePreference.SYSTEM) "Follows your phone's dark theme setting." else "Stays the same whatever the phone uses.",
            style = EscType.bodySmall,
            color = c.inkMuted,
            modifier = Modifier.padding(start = EscSpacing.xs)
        )
    }
}

// ---------------------------------------------------------------------------------------------
// This app: updates + uninstall protection
// ---------------------------------------------------------------------------------------------

@Composable
internal fun AppSection(
    repo: EscRepository,
    state: EscUiState,
    health: DeviceHealthState,
    messenger: SettingsMessenger,
    onOpenUpdate: () -> Unit
) {
    val context = LocalContext.current
    val version = remember { SelfUpdater.installedVersionName(context) }
    ListRow(
        title = "Update esc",
        subtitle = buildString {
            append("Install a newer esc from a file.")
            if (version != null) append(" This is version $version.")
            if (state.protection.active) append(" Needs your friend's code or a one-time code while protection is on.")
        },
        leading = {
            Icon(EscIcons.External, contentDescription = null, tint = EscTheme.colors.inkMuted, modifier = Modifier.size(22.dp))
        },
        onClick = onOpenUpdate,
        trailing = {
            Icon(EscIcons.ChevronRight, contentDescription = null, tint = EscTheme.colors.inkMuted, modifier = Modifier.size(20.dp))
        }
    )
    Hairline()
    UninstallProtectionRow(repo, state, health, messenger)
}

/**
 * Device admin ("Uninstall protection"), held by esc lock, the separate app esc installs from its
 * own copy (see LockProtocol for why it is separate). Locked while protection is on. Switching it off is applied
 * at once on screen and kept until a fresh probe confirms it, so the switch never flickers back.
 */
@Composable
private fun UninstallProtectionRow(
    repo: EscRepository,
    state: EscUiState,
    health: DeviceHealthState,
    messenger: SettingsMessenger
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val device = health.device
    val probed = device?.adminOn
    val install by LockInstaller.status.collectAsState()
    LaunchedEffect(install?.phase) {
        when (install?.phase) {
            LockInstaller.Phase.DONE -> {
                health.refresh()
                messenger.show("esc lock is installed. Turn uninstall protection on again to finish.")
            }
            LockInstaller.Phase.FAILED -> messenger.show(install!!.text)
            else -> Unit
        }
    }
    // The value the user just chose, shown until the probe agrees (or a few seconds pass).
    var pending by rememberSaveable { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(probed, pending) {
        val want = pending ?: return@LaunchedEffect
        if (probed == want) {
            pending = null
        } else {
            delay(1_200)
            health.refresh()
            delay(4_000)
            pending = null
        }
    }
    val addAdmin = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        health.refresh()
    }

    val on = pending ?: probed ?: false
    val protectionOn = state.protection.active
    val subtitle = when {
        device == null && pending == null -> CHECKING
        install?.phase == LockInstaller.Phase.WORKING || install?.phase == LockInstaller.Phase.NEEDS_YOU -> install!!.text
        device?.lockInstalled == false -> "Off. Turning it on installs esc lock, a small companion app that holds the lock."
        on -> "On. esc lock holds it, and locks the screen if esc is uninstalled."
        else -> "Off. esc can be uninstalled like any other app."
    }
    EscSwitchRow(
        title = "Uninstall protection",
        checked = on,
        onCheckedChange = { want ->
            when {
                protectionOn -> messenger.show("Locked while protection is on. Your friend's code turns protection off on the Protection tab.")
                device == null -> Unit
                want && !device.lockInstalled -> LockInstaller.installAsync(context)
                want -> {
                    repo.beginSystemSettingsVisit()
                    val started = runCatching { addAdmin.launch(context.requestDeviceAdminIntent()) }.isSuccess
                    if (!started) messenger.show("This phone doesn't allow uninstall protection.")
                }
                device.deviceOwner -> messenger.show("Full lockdown is set up. Remove it on the Protection tab first.")
                else -> scope.launch {
                    val off = onIo { context.removeDeviceAdmin() }
                    if (off) {
                        pending = false
                        messenger.show("Uninstall protection is off.")
                    } else {
                        health.refresh()
                        messenger.show("esc lock didn't answer. Try again.")
                    }
                }
            }
        },
        subtitle = subtitle,
        lockedReason = if (protectionOn) "Locked while protection is on" else null,
        leading = {
            Icon(EscIcons.Shield, contentDescription = null, tint = EscTheme.colors.inkMuted, modifier = Modifier.size(22.dp))
        }
    )
}

// ---------------------------------------------------------------------------------------------
// About
// ---------------------------------------------------------------------------------------------

@Composable
internal fun AboutSection(onOpenHowItWorks: () -> Unit) {
    ListRow(
        title = "How esc works",
        subtitle = "What each layer does, what it can't do, and the privacy promise.",
        leading = {
            Icon(EscIcons.Info, contentDescription = null, tint = EscTheme.colors.inkMuted, modifier = Modifier.size(22.dp))
        },
        onClick = onOpenHowItWorks,
        trailing = {
            Icon(EscIcons.ChevronRight, contentDescription = null, tint = EscTheme.colors.inkMuted, modifier = Modifier.size(20.dp))
        }
    )
}

@Composable
internal fun VersionFooter() {
    val context = LocalContext.current
    val version = remember { SelfUpdater.installedVersionName(context) }
    Text(
        text = listOfNotNull("esc", version).joinToString(" ") + " · escape from hell",
        style = EscType.label,
        color = EscTheme.colors.inkMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = EscSpacing.xl)
    )
}
