@file:OptIn(ExperimentalMaterial3Api::class)

package app.esc.hell.ui.protection

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.setup.CodeBox
import app.esc.hell.ui.setup.copyText
import app.esc.hell.ui.state.DeviceHealthState
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.StatusDot
import app.esc.hell.ui.theme.StatusTone
import kotlinx.coroutines.delay

/**
 * Why some banking apps close themselves while the guard is on, and the one computer command that
 * fixes it: reinstalling esc on record as a Play Store install. Turns into a success state by
 * itself once the shell re-probes health on resume.
 */
@Composable
internal fun BankingAppsSheet(p: ProtectionState, health: DeviceHealthState, onDismiss: () -> Unit) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val fixed = health.device?.storeInstalled == true
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2_500)
            copied = false
        }
    }
    // Release builds switch USB debugging off under full lockdown while protection is on.
    val adbClosed = p.active && health.device?.deviceOwner == true && LockdownController.blocksDebugging

    EscBottomSheet(
        onDismiss = onDismiss,
        title = "Banking apps",
        subtitle = "Some banking apps, like InstaPay, close themselves while an accessibility service they don't trust is on."
    ) {
        if (fixed) {
            Column(Modifier.fillMaxWidth()) {
                StatusDot(StatusTone.OK, size = 40.dp)
                Spacer(Modifier.height(EscSpacing.m))
                Text("Banking apps accept the guard now.", style = EscType.title, color = c.ink)
            }
        } else {
            Text(
                "They trust accessibility services from apps installed by Google Play. esc was installed from a file, " +
                    "so they refuse to start. Nothing is wrong with the bank or the guard.",
                style = EscType.body,
                color = c.inkMuted
            )
            Spacer(Modifier.height(EscSpacing.l))
            Banner(
                "Reinstalling esc over itself keeps everything: your streak, settings and protection stay as they are.",
                tone = BannerTone.GROWTH,
                icon = EscIcons.ShieldCheck
            )
            Spacer(Modifier.height(EscSpacing.l))
            listOf(
                "On a computer, install Android platform-tools (adb) and connect the phone with USB debugging on.",
                "Put esc's file (app-release.apk) in the folder you run the command from.",
                "Run the command below. It should say \"Success\".",
                "Open your banking app again."
            ).forEachIndexed { i, s -> NumberedStep(i + 1, s) }
            Spacer(Modifier.height(EscSpacing.l))
            SectionLabel("Command")
            Spacer(Modifier.height(EscSpacing.s))
            CodeBox(LockdownController.STORE_INSTALL_COMMAND_DISPLAY)
            Spacer(Modifier.height(EscSpacing.s))
            SecondaryButton(
                if (copied) "Copied" else "Copy command",
                onClick = {
                    context.copyText("Command", LockdownController.STORE_INSTALL_COMMAND)
                    copied = true
                },
                icon = if (copied) EscIcons.Check else EscIcons.Copy,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(EscSpacing.m))
            Text(
                (if (adbClosed) "Full lockdown keeps USB debugging off while protection is on, so do this when you next turn protection off. " else "") +
                    "Updating esc from a file inside esc undoes this; update from a computer with the same command instead.",
                style = EscType.bodySmall,
                color = c.inkMuted
            )
        }
        Spacer(Modifier.height(EscSpacing.xl))
        PrimaryButton(if (fixed) "Done" else "Close", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
    }
}
