package app.esc.hell.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.core.platform.isDeviceAdminActive
import app.esc.hell.core.platform.isIgnoringBatteryOptimizations
import app.esc.hell.core.platform.openBatteryOptimizationSettings
import app.esc.hell.core.platform.requestDeviceAdminIntent
import app.esc.hell.core.platform.OemBackgroundHelper
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.data.EscRepository
import app.esc.hell.data.PinCheck
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.lockoutMessage
import app.esc.hell.ui.theme.rememberLockoutRemaining
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscSwitch
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.ListRow
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.SegmentedControl
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun HomeScreen(
    repository: EscRepository,
    state: EscUiState,
    isAccessibilityEnabled: Boolean,
    resumeTick: Int,
    onOpenGuard: () -> Unit,
    startSetup: Boolean,
    onSetupStarted: () -> Unit,
    onOpenUrge: () -> Unit
) {
    var setupOpen by rememberSaveable { mutableStateOf(false) }
    val p = state.protection
    // Straight after onboarding, protection setup opens by itself.
    LaunchedEffect(startSetup) {
        if (startSetup) {
            if (!p.active) setupOpen = true
            onSetupStarted()
        }
    }

    if (setupOpen && !p.active) {
        BackHandler { setupOpen = false }
        ProtectionSetupFlow(
            repository = repository,
            state = state,
            isAccessibilityEnabled = isAccessibilityEnabled,
            resumeTick = resumeTick,
            onOpenGuard = onOpenGuard,
            onClose = { setupOpen = false }
        )
        return
    }

    HomeContent(
        repository = repository,
        state = state,
        isAccessibilityEnabled = isAccessibilityEnabled,
        resumeTick = resumeTick,
        onOpenGuard = onOpenGuard,
        onOpenUrge = onOpenUrge,
        onStartSetup = { setupOpen = true }
    )
}

// ---------------------------------------------------------------------------------------------
// Home
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeContent(
    repository: EscRepository,
    state: EscUiState,
    isAccessibilityEnabled: Boolean,
    resumeTick: Int,
    onOpenGuard: () -> Unit,
    onOpenUrge: () -> Unit,
    onStartSetup: () -> Unit
) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val p = state.protection
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(30_000)
        }
    }
    LaunchedEffect(resumeTick) { now = System.currentTimeMillis() }
    // A finished 7-day wait only opens the off switch for a while; then it closes again.
    LaunchedEffect(now, p.exitRequestedAtMs) { repository.expireStaleExit(now) }

    val isOwner = remember(resumeTick) { LockdownController.isDeviceOwner(context) }
    val extraProfiles = remember(resumeTick) {
        runCatching {
            (context.getSystemService(android.content.Context.USER_SERVICE) as android.os.UserManager).userProfiles.size - 1
        }.getOrDefault(0)
    }
    val dnsActive = remember(resumeTick) { LockdownController.isFamilyDnsActive(context) }
    // Name the filter actually in use, which may differ from the one picked in setup.
    val dnsInUse = remember(resumeTick) {
        val host = LockdownController.currentPrivateDnsHost(context)?.trim()?.trimEnd('.')
        DnsFilter.entries.firstOrNull { it.hostname.equals(host, ignoreCase = true) } ?: p.dnsFilter
    }
    val adminOn = remember(resumeTick) { context.isDeviceAdminActive() }

    var showWhy by remember { mutableStateOf(false) }
    var showExit by remember { mutableStateOf(false) }
    var showOwner by remember { mutableStateOf(false) }
    var showWords by remember { mutableStateOf(false) }
    var confirmSlip by remember { mutableStateOf(false) }
    var confirmBlockAll by remember { mutableStateOf(false) }
    var confirmStores by remember { mutableStateOf(false) }
    var confirmSocial by remember { mutableStateOf(false) }
    var confirmTurnOff by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        StreakHeader(p, now)
        Spacer(Modifier.height(20.dp))
        PrimaryButton("I'm having an urge", onClick = onOpenUrge, modifier = Modifier.fillMaxWidth(), icon = EscIcons.Shield)
        Spacer(Modifier.height(12.dp))

        EscCard(onClick = { showWhy = true }) {
            SectionLabel("Why I'm quitting")
            Spacer(Modifier.height(8.dp))
            Text(
                text = p.whyNote.ifBlank { "Write it down now, while your head is clear. You'll read it when it's hard." },
                style = EscType.body,
                color = if (p.whyNote.isBlank()) c.inkMuted else c.ink
            )
        }

        Spacer(Modifier.height(24.dp))
        if (!p.active) {
            EscCard {
                Text("Protection is off", style = EscType.title, color = c.ink)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Turn it on to block the sites and searches across the phone, lock the settings that get around it, and hand the off switch to a friend.",
                    style = EscType.body,
                    color = c.inkMuted
                )
                Spacer(Modifier.height(16.dp))
                PrimaryButton("Set up protection", onClick = onStartSetup, modifier = Modifier.fillMaxWidth())
            }
        } else {
            SectionLabel("Protection")
            Spacer(Modifier.height(8.dp))
            EscCard(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp)) {
                StatusRow(
                    title = if (p.blockAllBrowsers) "Every browser, Chrome too" else "Blocked sites & searches",
                    detail = when {
                        !isAccessibilityEnabled -> "Guard is off. Turn accessibility back on"
                        p.blockAllBrowsers -> "Closed on sight"
                        else -> "Blocked as you type"
                    },
                    ok = isAccessibilityEnabled,
                    onClick = if (isAccessibilityEnabled) null else onOpenGuard
                )
                Hairline()
                StatusRow(
                    title = "Family DNS filter",
                    detail = when {
                        dnsActive -> "${dnsInUse.title} · every app and browser"
                        isOwner -> "Being applied…"
                        else -> "Not active on this network"
                    },
                    ok = dnsActive
                )
                if (!p.blockAllBrowsers) {
                    Hairline()
                    StatusRow(
                        title = "Other browsers",
                        detail = if (isOwner) "Hidden. Chrome only, Incognito off" else "Closed on sight. Chrome only",
                        ok = true
                    )
                }
                if (extraProfiles > 0) {
                    Hairline()
                    StatusRow(
                        title = "Private space or second profile found",
                        detail = "Browsers in it are closed on sight too, but it's safest to delete it: Settings › Security & privacy › Private space",
                        ok = false
                    )
                }
                Hairline()
                StatusRow(
                    title = "esc can't be switched off",
                    detail = when {
                        isOwner -> "Device owner: uninstall, force stop, safe mode and factory reset are off"
                        adminOn -> "Uninstall, App info and accessibility pages are locked"
                        else -> "Uninstall protection is off"
                    },
                    ok = isOwner || adminOn
                )
                Hairline()
                StatusRow(
                    title = "Safe mode",
                    detail = if (isOwner) "Turned off by device owner" else "Power-menu safe mode blocked. Hardware keys still open",
                    ok = isOwner,
                    onClick = if (isOwner) null else ({ showOwner = true })
                )
            }

            if (!isOwner) {
                Spacer(Modifier.height(12.dp))
                EscCard(onClick = { showOwner = true }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Close the last hole", style = EscType.titleSmall, color = c.ink)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Make esc the device owner once over USB. Turns off safe mode, factory reset, USB debugging and app sideloading.",
                                style = EscType.bodySmall,
                                color = c.inkMuted
                            )
                        }
                        Icon(EscIcons.ChevronRight, null, tint = c.inkMuted)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            EscCard(onClick = { showWords = true }, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Your own blocked words", style = EscType.titleSmall, color = c.ink)
                        Text(
                            if (p.customWords.isEmpty()) "Add names, accounts or words that trigger you" else "${p.customWords.size} words",
                            style = EscType.bodySmall,
                            color = c.inkMuted
                        )
                    }
                    Icon(EscIcons.ChevronRight, null, tint = c.inkMuted)
                }
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel("Extra locks")
            Spacer(Modifier.height(8.dp))
            ExtraLocksCard(
                p = p,
                locked = true,
                onBrowsers = { if (it) confirmBlockAll = true },
                onStores = { if (it) confirmStores = true },
                onSocial = { if (it) confirmSocial = true }
            )

            Spacer(Modifier.height(24.dp))
            SectionLabel("Turning it off")
            Spacer(Modifier.height(8.dp))
            EscCard {
                if (p.exitPending) {
                    val ready = p.isExitReady(now)
                    Text(
                        if (ready) "The 7-day wait is over" else "Can be turned off in ${formatLongDuration(p.exitRemainingMs(now))}",
                        style = EscType.title,
                        color = c.ink
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (ready) "You can turn protection off for the next ${formatLongDuration(p.exitWindowRemainingMs(now))}. After that the wait starts over. Or cancel and keep going."
                        else "Protection stays fully on until then. Cancel any time. Most urges are gone long before.",
                        style = EscType.body,
                        color = c.inkMuted
                    )
                    Spacer(Modifier.height(14.dp))
                    if (ready) {
                        SecondaryButton("Turn protection off", onClick = { confirmTurnOff = true }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(10.dp))
                    }
                    PrimaryButton("Cancel and stay protected", onClick = { repository.cancelFallbackExit() }, modifier = Modifier.fillMaxWidth())
                    if (!ready) {
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton("Use my friend's code instead", onClick = { showExit = true }, modifier = Modifier.fillMaxWidth())
                    }
                } else {
                    Text(
                        "Your friend's code turns protection off. Lost it? A 7-day wait works too.",
                        style = EscType.body,
                        color = c.inkMuted
                    )
                    Spacer(Modifier.height(14.dp))
                    SecondaryButton("Turn protection off", onClick = { showExit = true }, modifier = Modifier.fillMaxWidth())
                }
            }
        }

        if (p.cleanSinceMs > 0L) Spacer(Modifier.height(20.dp))
        if (p.cleanSinceMs > 0L) Text(
            "I slipped",
            style = EscType.body,
            color = c.inkMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { confirmSlip = true }
                .padding(12.dp)
        )
    }

    if (showWhy) WhySheet(initial = p.whyNote, onSave = { repository.setWhyNote(it); showWhy = false }, onDismiss = { showWhy = false })
    if (showExit) ExitSheet(repository = repository, exitPending = p.exitPending, onDismiss = { showExit = false })
    if (showOwner) DeviceOwnerSheet(repository = repository, protectionActive = p.active, resumeTick = resumeTick, onDismiss = { showOwner = false })
    if (showWords) WordsSheet(repository = repository, protection = p, onDismiss = { showWords = false })
    if (confirmBlockAll) {
        AlertDialog(
            onDismissRequest = { confirmBlockAll = false },
            containerColor = c.surface,
            title = { Text("Close every browser?", style = EscType.title, color = c.ink) },
            text = {
                Text(
                    "Chrome and the Google app get closed on sight too, and so do links other apps open in Chrome (some sign-in pages, for example). " +
                        "Apps keep working. While protection is on this stays on: only your friend's code or the 7-day wait turns it off.",
                    style = EscType.body,
                    color = c.inkMuted
                )
            },
            confirmButton = {
                TextButton(onClick = { repository.setBlockAllBrowsers(true); confirmBlockAll = false }) { Text("Close them all", color = c.ink) }
            },
            dismissButton = {
                TextButton(onClick = { confirmBlockAll = false }) { Text("Cancel", color = c.inkMuted) }
            }
        )
    }
    if (confirmStores) {
        AlertDialog(
            onDismissRequest = { confirmStores = false },
            containerColor = c.surface,
            title = { Text("Close app stores?", style = EscType.title, color = c.ink) },
            text = {
                Text(
                    "Google Play and other stores get closed on sight, and so does installing a downloaded app. " +
                        "Your apps keep working and keep updating in the background, but purchases inside apps may not open. " +
                        "esc itself can still be updated from Settings. While protection is on this stays on.",
                    style = EscType.body,
                    color = c.inkMuted
                )
            },
            confirmButton = {
                TextButton(onClick = { repository.setBlockAppStores(true); confirmStores = false }) { Text("Close them", color = c.ink) }
            },
            dismissButton = {
                TextButton(onClick = { confirmStores = false }) { Text("Cancel", color = c.inkMuted) }
            }
        )
    }
    if (confirmSocial) {
        AlertDialog(
            onDismissRequest = { confirmSocial = false },
            containerColor = c.surface,
            title = { Text("Close social media?", style = EscType.title, color = c.ink) },
            text = {
                Text(
                    "X, Instagram, Threads, TikTok, Snapchat, Facebook, Reddit, Tumblr, Pinterest, Twitch, Telegram and similar apps get closed on sight, " +
                        "and their sites are blocked in Chrome. Telegram goes too, chats included. WhatsApp, Messenger and Discord stay open. " +
                        "While protection is on this stays on.",
                    style = EscType.body,
                    color = c.inkMuted
                )
            },
            confirmButton = {
                TextButton(onClick = { repository.setBlockSocialMedia(true); confirmSocial = false }) { Text("Close them", color = c.ink) }
            },
            dismissButton = {
                TextButton(onClick = { confirmSocial = false }) { Text("Cancel", color = c.inkMuted) }
            }
        )
    }
    if (confirmTurnOff) {
        AlertDialog(
            onDismissRequest = { confirmTurnOff = false },
            containerColor = c.surface,
            title = { Text("Turn protection off?", style = EscType.title, color = c.ink) },
            text = {
                Text(
                    "If this is an urge talking, cancel. It will pass. Turning protection back on later needs a new friend code.",
                    style = EscType.body,
                    color = c.inkMuted
                )
            },
            confirmButton = {
                TextButton(onClick = { repository.deactivateProtection(codeVerified = false); confirmTurnOff = false }) {
                    Text("Turn off", color = c.alert)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmTurnOff = false }) { Text("Keep it on", color = c.ink) }
            }
        )
    }
    if (confirmSlip) {
        AlertDialog(
            onDismissRequest = { confirmSlip = false },
            containerColor = c.surface,
            title = { Text("Reset your streak?", style = EscType.title, color = c.ink) },
            text = {
                Text(
                    "A slip isn't the end. Your best streak is kept. What counts is what you do in the next hour.",
                    style = EscType.body,
                    color = c.inkMuted
                )
            },
            confirmButton = {
                TextButton(onClick = { repository.recordSlip(); confirmSlip = false }) { Text("Reset", color = c.ink) }
            },
            dismissButton = {
                TextButton(onClick = { confirmSlip = false }) { Text("Cancel", color = c.inkMuted) }
            }
        )
    }
}

/**
 * A one-way extra: can be switched on any time, but once on during protection it's [locked] like
 * everything else (friend's code or the 7-day wait).
 */
@Composable
private fun LockableSwitchRow(
    title: String,
    offText: String,
    onText: String,
    on: Boolean,
    locked: Boolean,
    onTurnOn: () -> Unit,
    onTurnOff: () -> Unit
) {
    val c = EscTheme.colors
    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = EscType.titleSmall, color = c.ink)
            Text(
                when {
                    on && locked -> "$onText. Locked while protection is on"
                    on -> onText
                    else -> offText
                },
                style = EscType.bodySmall,
                color = c.inkMuted
            )
        }
        Spacer(Modifier.width(12.dp))
        EscSwitch(
            checked = on,
            enabled = !(on && locked),
            onCheckedChange = { if (it) onTurnOn() else onTurnOff() }
        )
    }
}

/** "Close every browser" and "Close app stores", shown on Home and at the end of setup. */
@Composable
private fun ExtraLocksCard(
    p: ProtectionState,
    locked: Boolean,
    onBrowsers: (Boolean) -> Unit,
    onStores: (Boolean) -> Unit,
    onSocial: (Boolean) -> Unit
) {
    EscCard(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)) {
        LockableSwitchRow(
            title = "Close every browser",
            offText = "Close Chrome and the Google app too, so no browser opens at all",
            onText = "On. Chrome and the Google app too",
            on = p.blockAllBrowsers,
            locked = locked,
            onTurnOn = { onBrowsers(true) },
            onTurnOff = { onBrowsers(false) }
        )
        Hairline()
        LockableSwitchRow(
            title = "Close app stores",
            offText = "Google Play and other stores, and installing downloaded apps",
            onText = "On. Google Play, other stores and app installs",
            on = p.blockAppStores,
            locked = locked,
            onTurnOn = { onStores(true) },
            onTurnOff = { onStores(false) }
        )
        Hairline()
        LockableSwitchRow(
            title = "Close social media",
            offText = "X, Instagram, TikTok, Snapchat, Facebook, Reddit, Telegram and more, apps and sites",
            onText = "On. Apps and their sites",
            on = p.blockSocialMedia,
            locked = locked,
            onTurnOn = { onSocial(true) },
            onTurnOff = { onSocial(false) }
        )
    }
}

@Composable
private fun StreakHeader(p: ProtectionState, now: Long) {
    val c = EscTheme.colors
    val streak = p.currentStreakMs(now)
    val days = streak / DAY_MS
    val hours = (streak % DAY_MS) / HOUR_MS
    val mins = (streak % HOUR_MS) / 60_000L
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            days.toString(),
            style = EscType.numberLarge.copy(fontSize = 96.sp, lineHeight = 100.sp),
            color = c.ink
        )
        Text(if (days == 1L) "DAY CLEAN" else "DAYS CLEAN", style = EscType.label, color = c.inkMuted)
        Spacer(Modifier.height(10.dp))
        Text(
            text = if (p.cleanSinceMs > 0) "${hours}h ${mins}m · since ${formatDate(p.cleanSinceMs)}" else "Starts when you turn protection on",
            style = EscType.bodySmall,
            color = c.inkMuted
        )
        val best = p.bestStreakMs(now)
        if (best > streak + HOUR_MS) {
            Text("Best: ${formatLongDuration(best)}", style = EscType.bodySmall, color = c.inkFaint)
        }
    }
}

@Composable
private fun StatusRow(title: String, detail: String, ok: Boolean, onClick: (() -> Unit)? = null, optional: Boolean = false) {
    val c = EscTheme.colors
    if (optional && !ok) {
        ListRow(
            title = title,
            subtitle = detail,
            onClick = onClick,
            leading = {
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .border(1.6.dp, c.inkMuted, CircleShape)
                )
            }
        )
        return
    }
    ListRow(
        title = title,
        subtitle = detail,
        subtitleColor = if (ok) null else c.alert,
        onClick = onClick,
        leading = {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (ok) c.invertedBg else c.alertContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (ok) EscIcons.Check else EscIcons.Warning,
                    contentDescription = null,
                    tint = if (ok) c.invertedText else c.alert,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    )
}

// ---------------------------------------------------------------------------------------------
// Setup flow
// ---------------------------------------------------------------------------------------------

private enum class SetupStep { INTRO, GUARD, DNS, CODE, CONFIRM }

@Composable
private fun ProtectionSetupFlow(
    repository: EscRepository,
    state: EscUiState,
    isAccessibilityEnabled: Boolean,
    resumeTick: Int,
    onOpenGuard: () -> Unit,
    onClose: () -> Unit
) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var step by rememberSaveable { mutableStateOf(SetupStep.INTRO) }
    // Kept by the repository, not this screen: leaving setup (tabs, unlock gate, sending the code)
    // must never swap the code the friend already has for a new one.
    val code = remember { repository.pendingFriendCode() }
    var codeHandedOver by rememberSaveable { mutableStateOf(false) }

    val isOwner = remember(resumeTick) { LockdownController.isDeviceOwner(context) }
    val adminOn = remember(resumeTick) { context.isDeviceAdminActive() }
    val batteryOk = remember(resumeTick) { context.isIgnoringBatteryOptimizations() }
    var dnsActive by remember(resumeTick) { mutableStateOf(LockdownController.isFamilyDnsActive(context)) }
    LaunchedEffect(step, resumeTick) {
        while (step == SetupStep.DNS) {
            dnsActive = LockdownController.isFamilyDnsActive(context)
            delay(2_000)
        }
    }

    fun visitSystem(block: () -> Unit) {
        repository.beginSystemSettingsVisit(180_000L)
        block()
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SetupStep.entries.forEach { s ->
                Box(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 2.dp)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(if (s.ordinal <= step.ordinal) c.ink else c.hairline)
                )
            }
        }
        Spacer(Modifier.height(24.dp))

        when (step) {
            SetupStep.INTRO -> {
                Text("Protection", style = EscType.display, color = c.ink)
                Spacer(Modifier.height(12.dp))
                Text(
                    "Built for the moment willpower runs out. Once it's on, getting around it takes a friend or a week.",
                    style = EscType.body,
                    color = c.inkMuted
                )
                Spacer(Modifier.height(20.dp))
                listOf(
                    "Blocked sites and searches are closed as you type, in Chrome and in other apps' search boxes",
                    "A family DNS filter blocks them in every other app too",
                    "Other browsers are closed. Chrome is the only one",
                    "Uninstall, App info, Developer options, VPN, Private DNS, factory reset and safe-mode prompts are locked",
                    "Only a code you give a friend turns it off, or a 7-day wait"
                ).forEach { Bullet(it) }
                Spacer(Modifier.height(24.dp))
                PrimaryButton("Start", onClick = { step = SetupStep.GUARD }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                SecondaryButton("Not now", onClick = onClose, modifier = Modifier.fillMaxWidth())
            }

            SetupStep.GUARD -> {
                Text("Keep esc running", style = EscType.headline, color = c.ink)
                Spacer(Modifier.height(8.dp))
                Text("Two switches Android needs from you, plus two recommended ones.", style = EscType.body, color = c.inkMuted)
                Spacer(Modifier.height(20.dp))
                EscCard(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp)) {
                    StatusRow(
                        title = "Accessibility guard",
                        detail = if (isAccessibilityEnabled) "On" else "Tap to turn on esc in Accessibility",
                        ok = isAccessibilityEnabled,
                        onClick = if (isAccessibilityEnabled) null else onOpenGuard
                    )
                    Hairline()
                    StatusRow(
                        title = "Uninstall protection",
                        detail = when {
                            isOwner -> "Device owner, already covered"
                            adminOn -> "On"
                            else -> "Tap to activate device admin"
                        },
                        ok = isOwner || adminOn,
                        onClick = if (isOwner || adminOn) null else ({
                            visitSystem { runCatching { context.startActivity(context.requestDeviceAdminIntent()) } }
                        })
                    )
                    if (!isOwner) {
                        Hairline()
                        // Android hides the real USB-debugging state from apps, so this is advice, not a status.
                        StatusRow(
                            title = "Turn off USB debugging",
                            detail = "If it's on, a computer could switch esc off. Once protection is on, Developer options is locked. Tap to open it",
                            ok = false,
                            optional = true,
                            onClick = {
                                visitSystem {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }
                            }
                        )
                    }
                    Hairline()
                    StatusRow(
                        title = "Battery",
                        detail = if (batteryOk) "Unrestricted" else "Optional: tap to allow running in background",
                        ok = batteryOk,
                        optional = true,
                        onClick = if (batteryOk) null else ({ visitSystem { context.openBatteryOptimizationSettings() } })
                    )
                    val oem = remember { OemBackgroundHelper.stepFor(context) }
                    if (oem != null) {
                        Hairline()
                        StatusRow(
                            title = "${oem.brand}: keep esc running",
                            detail = oem.instruction + ". Tap to open",
                            ok = false,
                            optional = true,
                            onClick = { visitSystem { OemBackgroundHelper.open(context, oem) } }
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
                PrimaryButton(
                    "Continue",
                    onClick = { step = SetupStep.DNS },
                    enabled = isAccessibilityEnabled && (adminOn || isOwner),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                SecondaryButton("Back", onClick = { step = SetupStep.INTRO }, modifier = Modifier.fillMaxWidth())
            }

            SetupStep.DNS -> {
                Text("Family DNS filter", style = EscType.headline, color = c.ink)
                Spacer(Modifier.height(8.dp))
                Text(
                    "This blocks the sites in every app, including links inside Instagram, Telegram and X, not only in Chrome.",
                    style = EscType.body,
                    color = c.inkMuted
                )
                Spacer(Modifier.height(20.dp))
                SegmentedControl(
                    options = DnsFilter.entries.toList(),
                    selected = state.protection.dnsFilter,
                    onSelect = { repository.setDnsFilter(it) },
                    label = { it.title.substringBefore(' ') }
                )
                Spacer(Modifier.height(8.dp))
                Text(state.protection.dnsFilter.description, style = EscType.bodySmall, color = c.inkMuted)
                Spacer(Modifier.height(16.dp))
                if (isOwner) {
                    Banner("esc is device owner, so it sets this for you when protection turns on.", isAlert = false)
                } else {
                    EscCard {
                        SectionLabel("Hostname")
                        Spacer(Modifier.height(6.dp))
                        Text(state.protection.dnsFilter.hostname, style = EscType.number, color = c.ink)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "1. Tap the button. The hostname is copied.\n2. Open Private DNS (in Network & internet, or search Settings for \"Private DNS\").\n3. Choose \"Private DNS provider hostname\", paste, Save.\n4. Come back here.",
                            style = EscType.body,
                            color = c.inkMuted
                        )
                        Spacer(Modifier.height(14.dp))
                        PrimaryButton(
                            "Copy & open settings",
                            onClick = {
                                clipboard.setText(AnnotatedString(state.protection.dnsFilter.hostname))
                                visitSystem {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }.onFailure {
                                        runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Banner(
                        text = if (dnsActive) "Filter is on." else "Not detected yet. Once it's saved this turns on by itself.",
                        isAlert = !dnsActive
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "If a Wi-Fi network then shows \"No internet\", it blocks private DNS. Mobile data and most networks work fine.",
                        style = EscType.bodySmall,
                        color = c.inkFaint
                    )
                }
                Spacer(Modifier.height(24.dp))
                PrimaryButton(
                    "Continue",
                    onClick = { step = SetupStep.CODE },
                    enabled = isOwner || dnsActive,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                SecondaryButton("Back", onClick = { step = SetupStep.GUARD }, modifier = Modifier.fillMaxWidth())
            }

            SetupStep.CODE -> {
                Text("Your friend's code", style = EscType.headline, color = c.ink)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Send this to someone you trust. They keep it. You don't. After this screen esc never shows it again; it only keeps a scrambled copy that can't be turned back into the code.",
                    style = EscType.body,
                    color = c.inkMuted
                )
                Spacer(Modifier.height(20.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(c.surfaceSunken)
                        .padding(vertical = 24.dp, horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        formatCodeForDisplay(code),
                        style = EscType.numberLarge.copy(fontSize = 26.sp, lineHeight = 38.sp),
                        color = c.ink,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(14.dp))
                PrimaryButton(
                    "Send to my friend",
                    onClick = {
                        val text = "This is my esc unlock code. Please keep it safe and only give it to me if I " +
                            "really need protection off. Not because of an urge, even if I ask nicely.\n\n$code"
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        repository.beginSystemSettingsVisit(180_000L)
                        context.startActivity(Intent.createChooser(send, "Send the code").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { codeHandedOver = !codeHandedOver }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(24.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (codeHandedOver) c.invertedBg else c.background)
                            .border(1.6.dp, if (codeHandedOver) c.invertedBg else c.inkMuted, RoundedCornerShape(7.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (codeHandedOver) Icon(EscIcons.Check, null, tint = c.invertedText, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "My friend has it, and I deleted the message on my side.",
                        style = EscType.body,
                        color = c.ink
                    )
                }
                Spacer(Modifier.height(24.dp))
                PrimaryButton("Continue", onClick = { step = SetupStep.CONFIRM }, enabled = codeHandedOver, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                SecondaryButton("Back", onClick = { step = SetupStep.DNS }, modifier = Modifier.fillMaxWidth())
            }

            SetupStep.CONFIRM -> {
                Text("Ready", style = EscType.headline, color = c.ink)
                Spacer(Modifier.height(8.dp))
                Text(
                    "From now on, protection only turns off with your friend's code, or 7 days after you ask for it. Restarting the phone or letting it die doesn't stop it: esc starts again with the phone.",
                    style = EscType.body,
                    color = c.inkMuted
                )
                Spacer(Modifier.height(20.dp))
                if (!isOwner) {
                    Banner(
                        "One gap stays open until you make esc the device owner: booting into safe mode with the volume keys. You can close it later from this tab.",
                        isAlert = false
                    )
                    Spacer(Modifier.height(20.dp))
                }
                SectionLabel("Extra locks (optional)")
                Spacer(Modifier.height(8.dp))
                ExtraLocksCard(
                    p = state.protection,
                    locked = false,
                    onBrowsers = { repository.setBlockAllBrowsers(it) },
                    onStores = { repository.setBlockAppStores(it) },
                    onSocial = { repository.setBlockSocialMedia(it) }
                )
                Spacer(Modifier.height(20.dp))
                if (!isAccessibilityEnabled) {
                    Banner("The accessibility guard is off. Turn it back on first.", isAlert = true)
                    Spacer(Modifier.height(12.dp))
                }
                PrimaryButton(
                    "Turn on protection",
                    onClick = {
                        if (repository.activateProtection(code)) onClose()
                    },
                    enabled = isAccessibilityEnabled,
                    modifier = Modifier.fillMaxWidth(),
                    icon = EscIcons.Shield
                )
                Spacer(Modifier.height(10.dp))
                SecondaryButton("Back", onClick = { step = SetupStep.CODE }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

private fun formatCodeForDisplay(code: String): String {
    val groups = code.split('-')
    return groups.chunked(2).joinToString("\n") { it.joinToString("-") }
}

@Composable
private fun Bullet(text: String) {
    val c = EscTheme.colors
    Row(Modifier.padding(vertical = 6.dp)) {
        Box(
            Modifier
                .padding(top = 8.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(c.ink)
        )
        Spacer(Modifier.width(14.dp))
        Text(text, style = EscType.body, color = c.ink)
    }
}

// ---------------------------------------------------------------------------------------------
// Sheets
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhySheet(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val c = EscTheme.colors
    var text by rememberSaveable { mutableStateOf(initial) }
    ModalBottomSheet(
        // Swiping the sheet away keeps what was written, like Save.
        onDismissRequest = { if (text.trim() != initial.trim()) onSave(text.trim()) else onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.background
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp)
        ) {
            Text("Why I'm quitting", style = EscType.title, color = c.ink)
            Spacer(Modifier.height(6.dp))
            Text("Shown every time you hit \"I'm having an urge\".", style = EscType.bodySmall, color = c.inkMuted)
            Spacer(Modifier.height(16.dp))
            InputBox(
                value = text,
                onValueChange = { text = it.take(600) },
                placeholder = "e.g. I want to be present with people. I want my energy back.",
                singleLine = false,
                modifier = Modifier.heightIn(min = 140.dp)
            )
            Spacer(Modifier.height(20.dp))
            PrimaryButton("Save", onClick = { onSave(text.trim()) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExitSheet(repository: EscRepository, exitPending: Boolean, onDismiss: () -> Unit) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val lockout by repository.codeLockout.collectAsState()
    val remaining = rememberLockoutRemaining(lockout)
    var input by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var verified by remember { mutableStateOf(false) }
    var newCode by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmWait by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.background
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp)
        ) {
            when {
                newCode != null -> {
                    Text("New friend code", style = EscType.title, color = c.ink)
                    Spacer(Modifier.height(6.dp))
                    Text("The old code no longer works. Send this one, then delete it on your side.", style = EscType.body, color = c.inkMuted)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        formatCodeForDisplay(newCode!!),
                        style = EscType.numberLarge.copy(fontSize = 24.sp, lineHeight = 34.sp),
                        color = c.ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(c.surfaceSunken)
                            .padding(20.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton(
                        "Send to my friend",
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "My new esc unlock code. Same deal as before, please keep it safe:\n\n$newCode")
                            }
                            // Saved the moment it goes out, so the friend never holds a code esc doesn't know.
                            repository.replaceFriendCode(newCode!!)
                            repository.beginSystemSettingsVisit(180_000L)
                            context.startActivity(Intent.createChooser(send, "Send the code").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton("Done", onClick = {
                        repository.replaceFriendCode(newCode!!)
                        onDismiss()
                    }, modifier = Modifier.fillMaxWidth())
                }

                verified -> {
                    Text("Code accepted", style = EscType.title, color = c.ink)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "If this is an urge talking, close this sheet. It will pass. If not, go ahead.",
                        style = EscType.body,
                        color = c.inkMuted
                    )
                    Spacer(Modifier.height(20.dp))
                    PrimaryButton("Keep protection on", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton("Make a new code instead", onClick = { newCode = SecurityUtils.generateFriendCode() }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton("Turn protection off", onClick = {
                        repository.deactivateProtection(codeVerified = true)
                        onDismiss()
                    }, modifier = Modifier.fillMaxWidth())
                }

                else -> {
                    Text("Turn protection off", style = EscType.title, color = c.ink)
                    Spacer(Modifier.height(6.dp))
                    Text("Ask your friend for the code.", style = EscType.body, color = c.inkMuted)
                    Spacer(Modifier.height(16.dp))
                    InputBox(
                        value = input,
                        onValueChange = { v ->
                            input = v.uppercase().filter { it.isLetterOrDigit() || it == '-' || it == ' ' }.take(32)
                            message = null
                        },
                        placeholder = "XXXXX-XXXXX-XXXXX-XXXXX",
                        mono = true,
                        keyboardType = KeyboardType.Password
                    )
                    Spacer(Modifier.height(8.dp))
                    val msg = if (remaining > 0) lockoutMessage(remaining) else message
                    Text(msg ?: " ", style = EscType.bodySmall, color = c.alert)
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(
                        "Check code",
                        enabled = remaining <= 0 && SecurityUtils.normalizeFriendCode(input).length == SecurityUtils.FRIEND_CODE_LENGTH,
                        onClick = {
                            when (val r = repository.checkFriendCode(input)) {
                                PinCheck.Ok -> verified = true
                                is PinCheck.Wrong -> message = "That's not it. ${r.attemptsBeforeLockout} tries before a timeout."
                                is PinCheck.LockedOut -> message = null // the live countdown above shows it
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!exitPending) {
                    Spacer(Modifier.height(24.dp))
                    Hairline()
                    Spacer(Modifier.height(20.dp))
                    Text("Lost the code?", style = EscType.titleSmall, color = c.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Start a 7-day wait. Protection stays fully on until it ends, and you can cancel any time.",
                        style = EscType.bodySmall,
                        color = c.inkMuted
                    )
                    Spacer(Modifier.height(12.dp))
                    SecondaryButton("Start the 7-day wait", onClick = { confirmWait = true }, modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }

    if (confirmWait) {
        AlertDialog(
            onDismissRequest = { confirmWait = false },
            containerColor = c.surface,
            title = { Text("Start the 7-day wait?", style = EscType.title, color = c.ink) },
            text = {
                Text(
                    "In 7 days you'll be able to turn protection off without the code. Nothing changes until then.",
                    style = EscType.body,
                    color = c.inkMuted
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    repository.requestFallbackExit()
                    confirmWait = false
                    onDismiss()
                }) { Text("Start", color = c.ink) }
            },
            dismissButton = { TextButton(onClick = { confirmWait = false }) { Text("Cancel", color = c.inkMuted) } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeviceOwnerSheet(repository: EscRepository, protectionActive: Boolean, resumeTick: Int, onDismiss: () -> Unit) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var isOwner by remember(resumeTick) { mutableStateOf(LockdownController.isDeviceOwner(context)) }
    var copied by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.background
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp)
        ) {
            Text("Full lockdown", style = EscType.title, color = c.ink)
            Spacer(Modifier.height(6.dp))
            if (isOwner) {
                Banner("esc is the device owner. Safe mode, factory reset, USB debugging, VPN and Private DNS changes are off while protection is on.", isAlert = false)
                if (!protectionActive) {
                    Spacer(Modifier.height(16.dp))
                    Text("Protection is off. To uninstall esc, give up device owner first.", style = EscType.bodySmall, color = c.inkMuted)
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton("Give up device owner", onClick = {
                        LockdownController.removeDeviceOwner(context)
                        isOwner = LockdownController.isDeviceOwner(context)
                    }, modifier = Modifier.fillMaxWidth())
                }
            } else {
                Text(
                    "Android only allows this on a phone with no accounts signed in. You sign out for two minutes, run one command from a computer, then sign back in. Nothing is erased.",
                    style = EscType.body,
                    color = c.inkMuted
                )
                Spacer(Modifier.height(16.dp))
                listOf(
                    "On the computer: install Android platform-tools (adb) and connect the phone with USB debugging on.",
                    "On the phone: Settings › Passwords & accounts. Remove every account: Google, WhatsApp, Telegram, bank apps… Your data stays in the cloud. Remove a private space too, if you have one.",
                    "Run the command below. It should say \"Success\".",
                    "Sign back in to your accounts.",
                    "Open esc. Protection now uses full lockdown automatically."
                ).forEachIndexed { i, s ->
                    Row(Modifier.padding(vertical = 6.dp)) {
                        Text("${i + 1}", style = EscType.number, color = c.ink, modifier = Modifier.width(22.dp))
                        Text(s, style = EscType.body, color = c.ink)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    LockdownController.SET_OWNER_COMMAND,
                    style = EscType.label.copy(fontSize = 12.sp, lineHeight = 18.sp),
                    color = c.ink,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.surfaceSunken)
                        .padding(14.dp)
                )
                Spacer(Modifier.height(10.dp))
                SecondaryButton(if (copied) "Copied" else "Copy command", onClick = {
                    clipboard.setText(AnnotatedString(LockdownController.SET_OWNER_COMMAND))
                    copied = true
                }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                Text(
                    "\"Not allowed… already some accounts on the device\" means an account is still signed in. adb shell dumpsys account lists them.",
                    style = EscType.bodySmall,
                    color = c.inkFaint
                )
            }
            Spacer(Modifier.height(20.dp))
            PrimaryButton("Close", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WordsSheet(repository: EscRepository, protection: ProtectionState, onDismiss: () -> Unit) {
    val c = EscTheme.colors
    var input by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.background
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp)
        ) {
            Text("Your own blocked words", style = EscType.title, color = c.ink)
            Spacer(Modifier.height(6.dp))
            Text(
                "Anything in Chrome's address bar containing these gets closed. Names, accounts, sites. While protection is on, words can be added but not removed.",
                style = EscType.bodySmall,
                color = c.inkMuted
            )
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                InputBox(
                    value = input,
                    onValueChange = { input = it.take(40); note = null },
                    placeholder = "Add a word (3+ letters)",
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(10.dp))
                SecondaryButton("Add", compact = true, enabled = input.trim().length >= 3, onClick = {
                    repository.setCustomWords(protection.customWords + input.trim().lowercase())
                    input = ""
                })
            }
            Spacer(Modifier.height(12.dp))
            protection.customWords.sorted().forEach { w ->
                ListRow(
                    title = w,
                    trailing = {
                        if (!protection.active) {
                            Icon(
                                EscIcons.Close,
                                contentDescription = "Remove",
                                tint = c.inkMuted,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        if (!repository.setCustomWords(protection.customWords - w)) note = "Locked while protection is on."
                                    }
                                    .padding(8.dp)
                            )
                        }
                    }
                )
            }
            note?.let { Text(it, style = EscType.bodySmall, color = c.alert) }
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Done", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun InputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    mono: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    val c = EscTheme.colors
    val style = (if (mono) EscType.number else EscType.body).copy(color = c.ink)
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.surfaceSunken)
            .padding(horizontal = 16.dp, vertical = 15.dp)
    ) {
        if (value.isEmpty()) Text(placeholder, style = style.copy(color = c.inkFaint))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            textStyle = style,
            cursorBrush = SolidColor(c.ink),
            keyboardOptions = KeyboardOptions(
                capitalization = if (mono) KeyboardCapitalization.Characters else KeyboardCapitalization.Sentences,
                autoCorrectEnabled = !mono,
                keyboardType = keyboardType
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// ---------------------------------------------------------------------------------------------

private const val HOUR_MS = 60L * 60 * 1000
private const val DAY_MS = 24 * HOUR_MS

fun formatLongDuration(ms: Long): String {
    val d = ms / DAY_MS
    val h = (ms % DAY_MS) / HOUR_MS
    val m = (ms % HOUR_MS) / 60_000L
    return when {
        d > 0 -> "${d}d ${h}h"
        h > 0 -> "${h}h ${m}m"
        else -> "${m.coerceAtLeast(1)}m"
    }
}

internal fun formatDate(ms: Long): String =
    DateTimeFormatter.ofPattern("MMM d", java.util.Locale.US).format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))
