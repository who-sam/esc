@file:OptIn(ExperimentalMaterial3Api::class)

package app.esc.hell.ui.protection

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.esc.hell.data.EscRepository
import app.esc.hell.domain.HealthFix
import app.esc.hell.domain.HealthItem
import app.esc.hell.domain.HealthVerdict
import app.esc.hell.model.EscUiState
import app.esc.hell.model.LooseningChange
import app.esc.hell.ui.state.DeviceHealthState
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.HealthHero
import app.esc.hell.ui.theme.ListRow
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.TertiaryButton
import app.esc.hell.util.formatLongDuration
import kotlinx.coroutines.delay

/**
 * The Protection tab: the health hero and live checklist, the hard stop, the DNS filter and
 * blocked words, extra locks, the friend code, and (quietly, last) turning protection off.
 * Contract fixed by the shell (S2-1).
 *
 * @param health the shell's single [DeviceHealthState]; refreshed here after in-app changes.
 * @param onOpenSetup opens the setup wizard (SETUP route) when protection is off.
 */
@Composable
fun ProtectionTab(
    repo: EscRepository,
    state: EscUiState,
    health: DeviceHealthState,
    onOpenSetup: () -> Unit
) {
    val p = state.protection
    val now = rememberNow(repo)
    var sheet by rememberSaveable(stateSaver = ProtectionSheet.Saver) { mutableStateOf<ProtectionSheet?>(null) }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(6_000)
            notice = null
        }
    }
    val askApproval: (LooseningChange) -> Unit = { sheet = ProtectionSheet.Loosen(it) }
    val verdict = health.health?.verdict

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = EscSpacing.screen)
            .padding(bottom = EscSpacing.xxl)
    ) {
        HealthHero(
            tone = verdict.tone(),
            title = verdict?.headline ?: "Checking…",
            subtitle = when (verdict) {
                null -> null
                HealthVerdict.FullyProtected -> "Every layer is on and every check passes."
                is HealthVerdict.Attention -> "Protection is on. Fix the items below to close the gaps."
                HealthVerdict.Off -> "Set it up to block the sites across the phone, lock the settings that get around it, and hand the off switch to a friend."
            }
        )
        if (!p.active) {
            PrimaryButton("Set up protection", onClick = onOpenSetup, icon = EscIcons.Shield, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(EscSpacing.s))
        }
        TertiaryButton(
            "How esc works",
            icon = EscIcons.Info,
            color = EscTheme.colors.ink,
            onClick = { sheet = ProtectionSheet.HowItWorks },
            modifier = Modifier.fillMaxWidth()
        )

        AnimatedVisibility(visible = notice != null) {
            Banner(
                notice.orEmpty(),
                tone = BannerTone.GROWTH,
                icon = EscIcons.Check,
                modifier = Modifier
                    .padding(top = EscSpacing.m)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        LooseWindowBanner(repo, state, now, Modifier.padding(top = EscSpacing.m))

        if (p.active && p.exitPending) {
            Section("7-day wait") { WaitCard(repo, p, now, onUseCode = { sheet = ProtectionSheet.Exit }) }
        }

        Spacer(Modifier.height(EscSpacing.xl))
        HealthChecklist(
            health = health.health,
            onInAppFix = { fix ->
                sheet = when (fix) {
                    HealthFix.DNS_STEPS -> ProtectionSheet.DnsSteps
                    HealthFix.FULL_LOCKDOWN_SHEET -> ProtectionSheet.DeviceOwner
                    HealthFix.BANKING_STEPS -> ProtectionSheet.BankingApps
                    else -> null
                }
            }
        )

        if (p.active) {
            Section("Hard stop") {
                val running = p.isPanicActive(now)
                RowCard(
                    title = if (running) "Hard stop on · ${formatLongDuration(p.panicRemainingMs(now))} left" else "I need a hard stop",
                    subtitle = if (running) "Every lock stays on until it ends. Tap to make it longer." else "Every lock on for 1 to 24 hours. It can't be ended early.",
                    onClick = { sheet = ProtectionSheet.Panic }
                )
            }
        }

        Section("Filter") {
            DnsCard(
                repo = repo,
                p = p,
                device = health.device,
                onShowSteps = { sheet = ProtectionSheet.DnsSteps },
                onNeedsApproval = askApproval,
                onChanged = { health.refresh() },
                statusShownAbove = health.health?.problems?.any { it.item == HealthItem.DNS } == true
            )
            Spacer(Modifier.height(EscSpacing.m))
            RowCard(
                title = "Your own blocked words",
                subtitle = when (val n = p.customWords.size) {
                    0 -> "Add names, accounts or words that pull you in."
                    1 -> "1 word"
                    else -> "$n words"
                },
                onClick = { sheet = ProtectionSheet.Words }
            )
        }

        Section("Extra locks") { ExtraLocksCard(repo, p, now, onNeedsApproval = askApproval, onChooseSocial = { sheet = ProtectionSheet.SocialApps }) }

        if (p.pendingLoosening.isNotEmpty()) {
            Section("Waiting 24 hours") { PendingChangesCard(repo, p.pendingLoosening, now) }
        }

        Section("Your friend") { FriendContactCard(p, onOpen = { sheet = ProtectionSheet.FriendContact }) }

        if (p.active) {
            Section("Friend code") {
                FriendCodeCard(
                    p = p,
                    onReplace = { sheet = ProtectionSheet.ReplaceCode },
                    onOneTimeCodes = { sheet = ProtectionSheet.OneTimeCodes },
                    onUseCode = { sheet = ProtectionSheet.Loosen(null) }
                )
            }
            if (!p.exitPending) {
                Section("Turning it off") {
                    EscCard(contentPadding = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.xs)) {
                        TurnOffRow(onClick = { sheet = ProtectionSheet.Exit })
                    }
                }
            }
        }
    }

    val dismiss = { sheet = null }
    when (val s = sheet) {
        null -> Unit
        ProtectionSheet.Words -> WordsSheet(repo, p, now, onNeedsApproval = askApproval, onDismiss = dismiss)
        ProtectionSheet.SocialApps -> SocialAppsSheet(repo, p, now, onNeedsApproval = askApproval, onDismiss = dismiss)
        ProtectionSheet.DnsSteps -> DnsStepsSheet(repo, p, health.device, onDismiss = dismiss)
        ProtectionSheet.DeviceOwner -> DeviceOwnerSheet(p, health, onDismiss = dismiss)
        ProtectionSheet.BankingApps -> BankingAppsSheet(p, health, onDismiss = dismiss)
        ProtectionSheet.Exit -> ExitSheet(repo, p, onDismiss = dismiss)
        ProtectionSheet.ReplaceCode -> ReplaceCodeSheet(repo, p, onDismiss = dismiss)
        ProtectionSheet.OneTimeCodes -> OneTimeCodesSheet(repo, p, onDismiss = dismiss)
        ProtectionSheet.FriendContact -> FriendContactSheet(repo, p, onDismiss = dismiss)
        ProtectionSheet.Panic -> PanicSheet(repo, state, onDismiss = dismiss)
        ProtectionSheet.HowItWorks -> HowEscProtectsSheet(p, health.health, now, onDismiss = dismiss)
        is ProtectionSheet.Loosen -> LooseningSheet(
            repo = repo,
            state = state,
            change = s.change,
            onDismiss = dismiss,
            onDone = { msg ->
                sheet = null
                notice = msg
                health.refresh()
            }
        )
    }
}

@Composable
private fun ColumnScope.Section(label: String, content: @Composable ColumnScope.() -> Unit) {
    Spacer(Modifier.height(EscSpacing.xl))
    SectionLabel(label)
    Spacer(Modifier.height(EscSpacing.s))
    content()
}

/** A card that is one tappable row with a chevron. */
@Composable
private fun RowCard(title: String, subtitle: String, onClick: () -> Unit) {
    EscCard(contentPadding = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.xs)) {
        ListRow(
            title = title,
            subtitle = subtitle,
            onClick = onClick,
            trailing = { Icon(EscIcons.ChevronRight, contentDescription = null, tint = EscTheme.colors.inkMuted) }
        )
    }
}
