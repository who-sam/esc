@file:OptIn(ExperimentalMaterial3Api::class)

package app.esc.hell.ui.protection

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.esc.hell.core.platform.DeviceHealth
import app.esc.hell.core.platform.openPrivateDnsSettings
import app.esc.hell.core.policy.DnsApplyStatus
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.data.ChangeResult
import app.esc.hell.domain.HealthFix
import app.esc.hell.data.EscRepository
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.LooseningChange
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.IconAction
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.SegmentedControl
import app.esc.hell.ui.theme.StatusDot
import app.esc.hell.ui.theme.StatusTone
import app.esc.hell.ui.theme.TertiaryButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The family DNS filter: which provider, whether it's in use, and the way to set it. Switching
 * provider while protection is on is a loosening change (D5) and only possible with full lockdown,
 * since Android's Private DNS page stays locked otherwise.
 */
@Composable
internal fun DnsCard(
    repo: EscRepository,
    p: ProtectionState,
    device: DeviceHealth?,
    onShowSteps: () -> Unit,
    onNeedsApproval: (LooseningChange) -> Unit,
    onChanged: () -> Unit,
    /** True when the health list above already shows the DNS row with its fix: no second status. */
    statusShownAbove: Boolean = false
) {
    val c = EscTheme.colors
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    val inUse = device?.dnsFilterInUse
    val owner = device?.deviceOwner == true
    val pending = p.pendingLoosening.firstNotNullOfOrNull { it.change as? LooseningChange.ChangeDns }
    val ownerApply by LockdownController.lastDnsApplyResult.collectAsState()

    EscCard {
        if (statusShownAbove) {
            Text("Family DNS filter", style = EscType.titleSmall, color = c.ink)
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            val tone = when {
                device == null -> StatusTone.NEUTRAL
                !device.privateDnsSupported -> StatusTone.OPTIONAL
                inUse != null -> StatusTone.OK
                owner && p.active -> StatusTone.ATTENTION
                else -> StatusTone.ALERT
            }
            StatusDot(tone)
            Spacer(Modifier.width(EscSpacing.m))
            Column(Modifier.weight(1f)) {
                Text("Family DNS filter", style = EscType.titleSmall, color = c.ink)
                Text(
                    when {
                        device == null -> "Checking…"
                        !device.privateDnsSupported -> "Needs Android 9 or later. The guard and Chrome's own filters cover this phone."
                        inUse != null -> "${inUse.title} is on. Phone-wide, in every app and browser."
                        owner && p.active -> when (ownerApply?.status) {
                            DnsApplyStatus.WAITING_FOR_NETWORK -> "Full lockdown sets it as soon as the network is back."
                            DnsApplyStatus.FAILED -> "Full lockdown couldn't set it yet. It keeps retrying."
                            else -> "Being applied by full lockdown."
                        }
                        else -> "Not set. Private DNS is a phone-wide setting you set once."
                    },
                    style = EscType.bodySmall,
                    color = c.inkMuted
                )
            }
        }
        Spacer(Modifier.height(EscSpacing.l))
        SectionLabel("Provider")
        Spacer(Modifier.height(EscSpacing.s))
        SegmentedControl(
            options = DnsFilter.entries.toList(),
            selected = p.dnsFilter,
            onSelect = { f ->
                message = null
                scope.launch {
                    when (val r = onIo { repo.changeDnsFilter(f) }) {
                        ChangeResult.NeedsApproval -> onNeedsApproval(LooseningChange.ChangeDns(f))
                        is ChangeResult.Unavailable -> message = r.reason
                        else -> onChanged()
                    }
                }
            },
            label = { it.title }
        )
        Spacer(Modifier.height(EscSpacing.s))
        Text(p.dnsFilter.description, style = EscType.bodySmall, color = c.inkMuted)
        if (pending != null) {
            Spacer(Modifier.height(EscSpacing.s))
            Text("Switching to ${pending.filter.title} after the 24-hour wait.", style = EscType.bodySmall, color = c.inkMuted)
        }
        message?.let {
            Spacer(Modifier.height(EscSpacing.m))
            Banner(it, tone = BannerTone.INFO)
        }
        if (!statusShownAbove && !owner && inUse != p.dnsFilter) {
            Spacer(Modifier.height(EscSpacing.l))
            SecondaryButton(HealthFix.DNS_STEPS.label, onClick = onShowSteps, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** The Private DNS steps: copy the hostname, open settings, paste. Ticks itself off. */
@Composable
internal fun DnsStepsSheet(
    repo: EscRepository,
    p: ProtectionState,
    device: DeviceHealth?,
    onDismiss: () -> Unit
) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2_500)
            copied = false
        }
    }
    val host = p.dnsFilter.hostname
    val on = device?.dnsFilterInUse != null

    EscBottomSheet(
        onDismiss = onDismiss,
        title = "Set the DNS filter",
        subtitle = "Private DNS is a phone-wide setting. Once it points to ${p.dnsFilter.title}, the sites are blocked in every app and browser, not only in Chrome."
    ) {
        SectionLabel("Hostname")
        Spacer(Modifier.height(EscSpacing.s))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(EscShapes.medium)
                .background(c.surfaceSunken)
                .padding(start = EscSpacing.l, end = EscSpacing.xs, top = EscSpacing.xs, bottom = EscSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SelectionContainer(Modifier.weight(1f)) {
                Text(host, style = EscType.body.copy(fontFamily = EscType.label.fontFamily), color = c.ink)
            }
            IconAction(
                icon = if (copied) EscIcons.Check else EscIcons.Copy,
                contentDescription = if (copied) "Copied" else "Copy hostname",
                onClick = {
                    clipboard.setText(AnnotatedString(host))
                    copied = true
                }
            )
        }
        Spacer(Modifier.height(EscSpacing.l))
        listOf(
            "Copy the hostname. The button below does it for you.",
            "Open Private DNS. It's in Network & internet, or search Settings for \"Private DNS\".",
            "Choose \"Private DNS provider hostname\", paste, and Save.",
            "Come back here. This ticks itself off."
        ).forEachIndexed { i, s -> NumberedStep(i + 1, s) }
        Spacer(Modifier.height(EscSpacing.l))
        Banner(
            text = if (on) "The filter is on." else "Not detected yet. Once it's saved, this changes by itself.",
            tone = if (on) BannerTone.GROWTH else BannerTone.ATTENTION,
            icon = if (on) EscIcons.Check else null,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        Spacer(Modifier.height(EscSpacing.m))
        Text(
            "If a Wi-Fi network then shows \"No internet\", that network blocks Private DNS. Mobile data and most networks work fine.",
            style = EscType.bodySmall,
            color = c.inkMuted
        )
        Spacer(Modifier.height(EscSpacing.xl))
        if (on) {
            PrimaryButton("Done", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        } else {
            PrimaryButton(
                "Copy and open settings",
                icon = EscIcons.External,
                onClick = {
                    clipboard.setText(AnnotatedString(host))
                    copied = true
                    repo.beginSystemSettingsVisit()
                    context.openPrivateDnsSettings()
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(EscSpacing.s))
            TertiaryButton("Close", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun NumberedStep(n: Int, text: String) {
    val c = EscTheme.colors
    Row(Modifier.padding(vertical = 6.dp)) {
        Text("$n", style = EscType.titleSmall.copy(fontFamily = EscType.label.fontFamily), color = c.ink, modifier = Modifier.padding(end = EscSpacing.m))
        Text(text, style = EscType.body, color = c.ink)
    }
}
