package app.esc.hell.ui.setup

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import app.esc.hell.ui.protection.SocialAppsSheet
import app.esc.hell.ui.protection.SocialChoiceRow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.esc.hell.core.platform.openPrivateDnsSettings
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.ExtraLock
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.BulletList
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscSwitchRow
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.SegmentedControl
import kotlinx.coroutines.delay

/**
 * The DNS step can continue: the filter is set on the phone, full lockdown will set it, or the
 * phone is older than Android 9 and has no Private DNS to set.
 */
internal fun dnsReady(env: SetupEnv): Boolean =
    env.health.device?.let { it.familyDnsOn || it.deviceOwner || !it.privateDnsSupported } == true

// -------------------------------------------------------------------------------------------------
// 5. DNS filter
// -------------------------------------------------------------------------------------------------

@Composable
internal fun DnsStep(env: SetupEnv) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val d = env.health.device
    val selected = env.state.protection.dnsFilter
    val inUse = d?.dnsFilterInUse

    // The phone already uses the other provider: follow it instead of asking for a second change.
    LaunchedEffect(inUse) {
        if (inUse != null && inUse != selected) env.write { changeDnsFilter(inUse) }
    }

    SegmentedControl(
        options = DnsFilter.entries.toList(),
        selected = selected,
        onSelect = { f -> env.write { changeDnsFilter(f) } },
        label = { it.title }
    )
    Spacer(Modifier.height(EscSpacing.s))
    Text(selected.description, style = EscType.bodySmall, color = c.inkMuted)
    Spacer(Modifier.height(EscSpacing.xl))

    if (d != null && !d.privateDnsSupported) {
        Banner(
            "The family DNS filter needs Android 9 or later, and this phone has an older version. The guard and Chrome's own filters still work. Continue to the next step.",
            tone = BannerTone.INFO
        )
        return
    }
    if (d?.deviceOwner == true) {
        Banner("esc lock is the device owner, so it sets Private DNS for you when protection turns on.", tone = BannerTone.GROWTH, icon = EscIcons.Check)
        return
    }

    EscCard {
        SectionLabel("Hostname")
        Spacer(Modifier.height(EscSpacing.s))
        CodeBox(selected.hostname)
        Spacer(Modifier.height(EscSpacing.l))
        NumberedSteps(
            listOf(
                "Tap the button below. The hostname is copied.",
                "Open Private DNS. It's in Network & internet, or search Settings for \"Private DNS\".",
                "Choose \"Private DNS provider hostname\", paste, then Save.",
                "Come back here. This step ticks itself off."
            )
        )
        Spacer(Modifier.height(EscSpacing.l))
        var copied by remember { mutableStateOf(false) }
        LaunchedEffect(copied) {
            if (copied) {
                delay(2_500)
                copied = false
            }
        }
        SecondaryButton(
            if (copied) "Copied. Opening settings…" else "Copy and open settings",
            onClick = {
                context.copyText("DNS hostname", selected.hostname)
                copied = true
                env.repo.beginSystemSettingsVisit(180_000L)
                context.openPrivateDnsSettings()
            },
            icon = EscIcons.Copy,
            modifier = Modifier.fillMaxWidth()
        )
    }
    Spacer(Modifier.height(EscSpacing.m))
    val (text, tone) = when {
        d == null -> "Checking Private DNS…" to BannerTone.INFO
        inUse != null -> "Filter is on: ${inUse.title}. It covers every app on this phone." to BannerTone.GROWTH
        else -> "Not detected yet. Once it's saved, this turns on by itself." to BannerTone.ATTENTION
    }
    Banner(text, tone = tone, modifier = Modifier.animateContentSize(), icon = if (inUse != null) EscIcons.Check else null)
    Spacer(Modifier.height(EscSpacing.m))
    Text(
        "If a Wi-Fi network then shows \"No internet\", that network blocks private DNS. Mobile data and most networks work fine.",
        style = EscType.bodySmall,
        color = c.inkMuted
    )
}

// -------------------------------------------------------------------------------------------------
// 6. Extra locks
// -------------------------------------------------------------------------------------------------

private fun ExtraLock.subtitle(): String = when (this) {
    ExtraLock.ALL_BROWSERS -> "Close Chrome and Google search too, so no browser opens at all. Gemini stays open."
    ExtraLock.APP_STORES -> "Google Play and other stores, and installing downloaded apps."
    ExtraLock.SOCIAL_MEDIA -> "X, Instagram, TikTok, Snapchat, Facebook, Reddit, Telegram and more, apps and sites."
}

private fun ExtraLock.rowTitle(): String = when (this) {
    ExtraLock.ALL_BROWSERS -> "Close every browser"
    ExtraLock.APP_STORES -> "Close app stores"
    ExtraLock.SOCIAL_MEDIA -> "Close social media"
}

@Composable
internal fun LocksStep(env: SetupEnv) {
    val p = env.state.protection
    var choosingSocial by rememberSaveable { mutableStateOf(false) }
    EscCard(contentPadding = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.xs)) {
        ExtraLock.entries.forEachIndexed { i, lock ->
            if (i > 0) Hairline()
            EscSwitchRow(
                title = lock.rowTitle(),
                subtitle = lock.subtitle(),
                checked = p.isLockOn(lock),
                onCheckedChange = { on -> env.write { changeExtraLock(lock, on) } }
            )
            if (lock == ExtraLock.SOCIAL_MEDIA) {
                Hairline()
                SocialChoiceRow(p, onClick = { choosingSocial = true })
            }
        }
    }
    if (choosingSocial) {
        // Protection isn't on yet during setup, so every choice applies at once.
        SocialAppsSheet(env.repo, p, System.currentTimeMillis(), onNeedsApproval = {}, onDismiss = { choosingSocial = false })
    }
    Spacer(Modifier.height(EscSpacing.l))
    Banner(
        "Switching a lock on is always instant. Once protection is on, switching one off needs your friend's code, a one-time code or a 24-hour wait.",
        tone = BannerTone.INFO
    )
}

// -------------------------------------------------------------------------------------------------
// 8. Full lockdown (optional)
// -------------------------------------------------------------------------------------------------

@Composable
internal fun LockdownStep(env: SetupEnv) {
    val c = EscTheme.colors
    val context = LocalContext.current
    if (env.health.device?.deviceOwner == true) {
        Banner(
            "Full lockdown is on. Safe mode, factory reset, " + (if (LockdownController.blocksDebugging) "USB debugging, " else "") +
                "VPN and Private DNS changes stay closed while protection is on.",
            tone = BannerTone.GROWTH,
            icon = EscIcons.Check
        )
        return
    }
    BulletList(
        listOf(
            "Closes safe mode and factory reset, the gaps the guard can't reach.",
            if (LockdownController.blocksDebugging) "Keeps USB debugging, VPN and Private DNS settings closed." else "Keeps VPN and Private DNS settings closed.",
            "Hides other browsers instead of closing them.",
            "Locks the phone's language and network reset, and keeps the clock automatic."
        )
    )
    Spacer(Modifier.height(EscSpacing.xl))
    SectionLabel("How to set it up")
    Spacer(Modifier.height(EscSpacing.s))
    Text(
        "Android only allows this on a phone with no accounts signed in. You sign out for a few minutes, run one command from a computer, then sign back in. Nothing is erased.",
        style = EscType.body,
        color = c.inkMuted
    )
    Spacer(Modifier.height(EscSpacing.m))
    NumberedSteps(
        listOf(
            "On a computer, install Android platform-tools (adb) and connect the phone with USB debugging on.",
            "On the phone, open Settings › Passwords & accounts and remove every account. Your data stays in the cloud. Remove a private space too, if you have one.",
            "Run the command below. It should say \"Success\".",
            "Sign back in to your accounts, and turn USB debugging off again."
        )
    )
    Spacer(Modifier.height(EscSpacing.m))
    CodeBox(LockdownController.SET_OWNER_COMMAND_DISPLAY)
    Spacer(Modifier.height(EscSpacing.s))
    var copied by remember { mutableStateOf(false) }
    SecondaryButton(
        if (copied) "Copied" else "Copy command",
        onClick = {
            context.copyText("Command", LockdownController.SET_OWNER_COMMAND)
            copied = true
        },
        icon = if (copied) EscIcons.Check else EscIcons.Copy,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(EscSpacing.m))
    Text(
        "\"Not allowed… already some accounts on the device\" means an account is still signed in. You can also do this later from the Protection tab.",
        style = EscType.bodySmall,
        color = c.inkMuted
    )
    Spacer(Modifier.height(4.dp))
}
