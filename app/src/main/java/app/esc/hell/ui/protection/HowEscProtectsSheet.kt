@file:OptIn(ExperimentalMaterial3Api::class)

package app.esc.hell.ui.protection

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import app.esc.hell.ui.theme.BulletList
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.domain.HealthItem
import app.esc.hell.domain.ProtectionHealth
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.StatusDot
import app.esc.hell.ui.theme.StatusTone

private data class Layer(val title: String, val does: String, val cant: String, val tone: StatusTone, val state: String)

/**
 * "How esc works", the one explainer, opened from the Protection tab and from Settings: the privacy
 * promise, then each layer of protection with what it does, what it can't do, and how it is right
 * now. Layer names match the health list and setup.
 */
@Composable
internal fun HowEscProtectsSheet(p: ProtectionState, health: ProtectionHealth?, now: Long, onDismiss: () -> Unit) {
    val c = EscTheme.colors
    val layers = layers(p, health, now)
    EscBottomSheet(
        onDismiss = onDismiss,
        title = "How esc works",
        subtitle = "Several layers, each covering what the others can't. None of them is perfect alone."
    ) {
        PrivacyCard()
        Spacer(Modifier.height(EscSpacing.xl))
        layers.forEachIndexed { i, layer ->
            if (i > 0) Hairline(Modifier.padding(vertical = EscSpacing.l))
            LayerBlock(layer)
        }
        Spacer(Modifier.height(EscSpacing.xl))
        Text(
            "The guard reads what's on screen only to spot blocked pages, search boxes and settings that would switch esc off. " +
                "Nothing it reads is saved. esc keeps only counts and a short log of what it closed.",
            style = EscType.bodySmall,
            color = c.inkMuted
        )
        Spacer(Modifier.height(EscSpacing.xl))
        PrimaryButton("Close", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun PrivacyCard() {
    val c = EscTheme.colors
    EscCard(containerColor = c.growthMuted, borderColor = c.growthMuted) {
        Row {
            Icon(EscIcons.ShieldCheck, contentDescription = null, tint = c.growth, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(EscSpacing.m))
            Column(Modifier.weight(1f)) {
                Text(
                    "Everything stays on this phone",
                    style = EscType.titleSmall,
                    color = c.ink,
                    modifier = Modifier.semantics { heading() }
                )
                Spacer(Modifier.height(EscSpacing.xs))
                BulletList(
                    listOf(
                        "esc has no internet permission. The only thing it sends is your messages to your friend: as a text message, or on WhatsApp through WhatsApp itself.",
                        "No account, no ads, no tracking.",
                        "Your streak, notes and codes are stored only in esc's private storage."
                    )
                )
            }
        }
    }
}

@Composable
private fun LayerBlock(layer: Layer) {
    val c = EscTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(layer.tone, size = 28.dp)
            Spacer(Modifier.width(EscSpacing.m))
            Column(Modifier.weight(1f)) {
                Text(layer.title, style = EscType.titleSmall, color = c.ink, modifier = Modifier.semantics { heading() })
                Text(layer.state.uppercase(), style = EscType.label, color = c.inkMuted)
            }
        }
        Spacer(Modifier.height(EscSpacing.s))
        Text(layer.does, style = EscType.body, color = c.ink)
        Spacer(Modifier.height(EscSpacing.xs))
        Text("Can't: " + layer.cant, style = EscType.bodySmall, color = c.inkMuted)
    }
}

private fun layers(p: ProtectionState, health: ProtectionHealth?, now: Long): List<Layer> {
    fun fromCheck(item: HealthItem, needsActive: Boolean = true): Pair<StatusTone, String> {
        val check = health?.get(item) ?: return StatusTone.NEUTRAL to "Checking"
        if (needsActive && !p.active) return StatusTone.ALERT to "Off until protection is on"
        return check.status.tone() to check.status.word
    }
    val off = StatusTone.ALERT to "Off"
    val guard = fromCheck(HealthItem.GUARD)
    val anyLock = p.blockAllBrowsers || p.blockAppStores || p.blockSocialMedia || p.isPanicActive(now)
    val lockCount = listOf(p.blockAllBrowsers, p.blockAppStores, p.blockSocialMedia).count { it }
    val locks = when {
        !p.active -> off
        p.isPanicActive(now) -> StatusTone.OK to "All on for the hard stop"
        anyLock -> StatusTone.OK to "$lockCount of 3 on"
        else -> StatusTone.OPTIONAL to "Optional"
    }
    val exit = if (p.active && p.hasFriendCode) {
        StatusTone.OK to if (p.exitPending) "7-day wait running" else "On"
    } else {
        off
    }
    val owner = fromCheck(HealthItem.FULL_LOCKDOWN, needsActive = false).let { (t, w) ->
        if (t == StatusTone.OPTIONAL) t to "Optional upgrade" else t to w
    }
    return listOf(
        Layer(
            "Guard",
            "Closes blocked sites and searches as you type: Chrome's address bar, search boxes in pages and apps, and pages in other apps' built-in browsers. " +
                "It also backs out of the pages that would switch esc off: its accessibility page, App info, uninstall, Private DNS, VPN, date and time, and developer options.",
            "see pages inside apps that have no search box or address bar, or work while Android has it switched off. It can't stop a reset started with the phone's hardware keys.",
            guard.first, guard.second
        ),
        Layer(
            "Family DNS filter", "Blocks the sites for every app and browser at once. Private DNS is a phone-wide setting.",
            "work through a VPN that routes around it, or on the rare Wi-Fi network that blocks Private DNS. That's why esc watches for both.",
            fromCheck(HealthItem.DNS, needsActive = false).first, fromCheck(HealthItem.DNS, needsActive = false).second
        ),
        Layer(
            "Other browsers", "Chrome is the only browser. Other browsers, hidden spaces and app clones close on sight.",
            "close browsers built into other apps. The guard checks their pages instead.",
            fromCheck(HealthItem.OTHER_BROWSERS).first, fromCheck(HealthItem.OTHER_BROWSERS).second
        ),
        Layer(
            "Extra locks", "Optional. Close every browser, app stores or social media. The hard stop turns all three on for a while. " +
                "Switching one off needs your friend or a 24-hour wait.",
            "remove anything from the phone. They close an app when it opens.",
            locks.first, locks.second
        ),
        Layer(
            "Uninstall protection", "esc lock, a small companion app, can't be removed while protection is on and locks the screen if esc is. It is a separate app so banking apps keep working.",
            "stop safe mode started with the hardware keys. Full lockdown closes that.",
            fromCheck(HealthItem.UNINSTALL_PROTECTION).first, fromCheck(HealthItem.UNINSTALL_PROTECTION).second
        ),
        Layer(
            "Full lockdown",
            "Set once from a computer. Turns off safe mode, factory reset, " +
                (if (LockdownController.blocksDebugging) "USB debugging " else "") + "and installing downloaded apps.",
            "be set up without signing out of accounts for a few minutes.",
            owner.first, owner.second
        ),
        Layer(
            "Friend code and 7-day wait", "Only your friend's code turns protection off, or a 7-day wait you can cancel. Loosening a setting needs the code, a one-time code or a 24-hour wait.",
            "be recovered by esc. If the code is lost, the 7-day wait still works.",
            exit.first, exit.second
        )
    )
}
