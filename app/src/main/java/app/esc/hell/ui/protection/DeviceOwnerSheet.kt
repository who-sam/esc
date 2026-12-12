@file:OptIn(ExperimentalMaterial3Api::class)

package app.esc.hell.ui.protection

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.state.DeviceHealthState
import app.esc.hell.ui.setup.CodeBox
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.BulletList
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscConfirmDialog
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.IconAction
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.StatusDot
import app.esc.hell.ui.theme.StatusTone
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full lockdown (device owner): an optional upgrade set once from a computer. Shows the steps
 * with a copyable command, and switches to a success state by itself when esc comes back as owner
 * (the shell re-probes health on resume).
 */
@Composable
internal fun DeviceOwnerSheet(
    p: ProtectionState,
    health: DeviceHealthState,
    onDismiss: () -> Unit
) {
    val owner = health.device?.deviceOwner == true
    var confirmGiveUp by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    EscBottomSheet(
        onDismiss = onDismiss,
        title = "Full lockdown",
        subtitle = "An optional upgrade. esc lock becomes the phone's device owner, which closes the last ways around it and keeps esc itself installed."
    ) {
        AnimatedContent(
            targetState = owner,
            transitionSpec = {
                (fadeIn(EscMotion.standard()) + scaleIn(EscMotion.emphasized(), initialScale = 0.96f)) togetherWith fadeOut(EscMotion.standard())
            },
            label = "ownerState"
        ) { isOwner ->
            if (isOwner) OwnerOn(p) else OwnerSteps()
        }
        Spacer(Modifier.height(EscSpacing.xl))
        PrimaryButton(if (owner) "Done" else "Close", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        if (owner && !p.active) {
            Spacer(Modifier.height(EscSpacing.m))
            SecondaryButton("Give up full lockdown", onClick = { confirmGiveUp = true }, modifier = Modifier.fillMaxWidth())
        }
    }

    if (confirmGiveUp) {
        EscConfirmDialog(
            title = "Give up full lockdown?",
            text = "esc lock stops being the device owner. Setting full lockdown up again means signing out of every account " +
                "and running the computer steps. Do this only if you are uninstalling esc.",
            confirmLabel = "Give it up",
            destructive = true,
            onConfirm = {
                confirmGiveUp = false
                scope.launch {
                    onIo { LockdownController.removeDeviceOwner(context.applicationContext) }
                    health.refresh()
                }
            },
            onDismiss = { confirmGiveUp = false }
        )
    }
}

@Composable
private fun OwnerOn(p: ProtectionState) {
    val c = EscTheme.colors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        StatusDot(StatusTone.OK, size = 56.dp)
        Spacer(Modifier.height(EscSpacing.m))
        Text("esc lock is the device owner", style = EscType.title, color = c.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(EscSpacing.l))
        BulletList(
            listOf(
                "Safe mode and factory reset are off.",
                if (LockdownController.blocksDebugging) "USB debugging and installing downloaded apps are off."
                else "Installing downloaded apps is off. This test build leaves USB debugging on: install the release build for full lockdown.",
                "VPN and Private DNS settings are locked, and esc sets the DNS filter itself.",
                "Other browsers are hidden, and esc can't be force-stopped.",
                "The phone's language and network reset are locked, and the clock stays automatic."
            )
        )
        Spacer(Modifier.height(EscSpacing.s))
        Text(
            if (p.active) "All of this lifts by itself when protection turns off." else "These apply while protection is on.",
            style = EscType.bodySmall,
            color = c.inkMuted
        )
    }
}

@Composable
private fun OwnerSteps() {
    val c = EscTheme.colors
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2_500)
            copied = false
        }
    }
    Column {
        Banner(
            "Nothing is erased. You sign out of your accounts for a few minutes, run one command, then sign back in. Your data stays in the cloud.",
            tone = BannerTone.GROWTH,
            icon = EscIcons.ShieldCheck
        )
        Spacer(Modifier.height(EscSpacing.l))
        Text(
            "Android only allows this on a phone with no accounts signed in. It also turns off safe mode, factory reset, " +
                (if (LockdownController.blocksDebugging) "USB debugging " else "") + "and installing downloaded apps.",
            style = EscType.body,
            color = c.inkMuted
        )
        Spacer(Modifier.height(EscSpacing.l))
        listOf(
            "Turn uninstall protection on first: that installs esc lock, which becomes the device owner.",
            "On a computer, install Android platform-tools (adb). Connect the phone with USB debugging on.",
            "On the phone, open Settings › Passwords & accounts and remove every account. Remove a private space too, if you have one.",
            "Run the command below. It should say \"Success\".",
            "Sign back in to your accounts.",
            "Open esc. This sheet updates by itself."
        ).forEachIndexed { i, s -> NumberedStep(i + 1, s) }
        Spacer(Modifier.height(EscSpacing.l))
        SectionLabel("Command")
        Spacer(Modifier.height(EscSpacing.s))
        CodeBox(LockdownController.SET_OWNER_COMMAND_DISPLAY)
        Spacer(Modifier.height(EscSpacing.s))
        SecondaryButton(
            if (copied) "Copied" else "Copy command",
            onClick = {
                clipboard.setText(AnnotatedString(LockdownController.SET_OWNER_COMMAND))
                copied = true
            },
            icon = if (copied) EscIcons.Check else EscIcons.Copy,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(EscSpacing.m))
        Text(
            "\"Not allowed… already some accounts on the device\" means an account is still signed in. " +
                "The command adb shell dumpsys account lists them.",
            style = EscType.bodySmall,
            color = c.inkMuted
        )
    }
}
