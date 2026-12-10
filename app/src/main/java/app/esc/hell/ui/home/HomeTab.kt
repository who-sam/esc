package app.esc.hell.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import app.esc.hell.data.EscRepository
import app.esc.hell.model.EscUiState
import app.esc.hell.ui.protection.PanicSheet
import app.esc.hell.ui.state.DeviceHealthState
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.TertiaryButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** How often Home refreshes the streak, the hard-stop countdown and the 7-day wait. */
private const val TICK_MS = 30_000L

/**
 * The Home tab (S2-2): a calm overview. With protection on it shows the streak hero, the urge
 * button, one line of health, today's optional pledge and check-in, the user's reasons, the hard
 * stop entry and a quiet "I slipped". With protection off it shows a welcome that leads to setup.
 * Checklists, settings and setup live elsewhere.
 *
 * @param health the shell's single [DeviceHealthState]; `health.health` is null until the first probe.
 * @param onOpenUrge opens the urge flow (URGE route).
 * @param onOpenProtection switches to the Protection tab (health card "See details").
 * @param onOpenSetup opens the setup wizard (SETUP route) from the no-protection welcome card.
 * @param onOpenCheckIn opens the check-in sheet (CHECK_IN route).
 * @param onSlip opens the slip reflection (SLIP_REFLECT route), which records the slip itself.
 */
@Composable
fun HomeTab(
    repo: EscRepository,
    state: EscUiState,
    health: DeviceHealthState,
    onOpenUrge: () -> Unit,
    onOpenProtection: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenCheckIn: () -> Unit,
    onSlip: () -> Unit
) {
    val p = state.protection
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    var now by remember { mutableLongStateOf(repo.nowMs()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = repo.nowMs()
            delay(TICK_MS)
        }
    }
    // A fresh probe means the app came back to the front: update the clock with it.
    LaunchedEffect(health.device?.checkedAtMs) { now = repo.nowMs() }

    var showWhy by rememberSaveable { mutableStateOf(false) }
    var showPanic by rememberSaveable { mutableStateOf(false) }

    val todayIso = remember(now / 60_000) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toString() }
    val today = state.checkInFor(todayIso)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = EscSpacing.screen)
            .padding(top = EscSpacing.s, bottom = EscSpacing.xxl),
        verticalArrangement = Arrangement.spacedBy(EscSpacing.m),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (p.active) {
            StreakHero(protection = p, lifetime = state.lifetime, now = now, modifier = Modifier.padding(top = EscSpacing.s))
            Spacer(Modifier.height(EscSpacing.xs))
            UrgeButton(onOpenUrge)
            val panicLeft = p.panicRemainingMs(now)
            // A running hard stop is live state: it sits with the other banners, not at the bottom.
            if (panicLeft > 0L) HardStopCard(panicRemainingMs = panicLeft, onClick = { showPanic = true })
            GapBanner(state.gaps, now, onOpenProtection)
            ExitWaitBanner(p, now, onOpenProtection)
            HealthSummaryCard(health.health, onOpenProtection)
            TodayCard(
                today = today,
                onPledge = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    scope.launch(Dispatchers.IO) { repo.pledgeToday() }
                },
                onOpenCheckIn = onOpenCheckIn
            )
            if (state.islamicReminders) VerseOfTheDay(todayIso)
            ReasonsCard(p, onEdit = { showWhy = true })
            if (panicLeft <= 0L) HardStopCard(panicRemainingMs = 0L, onClick = { showPanic = true })
            if (p.cleanSinceMs > 0L) {
                TertiaryButton("I slipped", onClick = onSlip, modifier = Modifier.padding(top = EscSpacing.s))
            }
        } else {
            WelcomeCard(
                lifetime = state.lifetime,
                protection = p,
                now = now,
                onOpenSetup = onOpenSetup,
                modifier = Modifier.padding(top = EscSpacing.s)
            )
            // "Set up protection" above is the one primary action here.
            UrgeButton(onOpenUrge, primary = false)
            if (state.islamicReminders) VerseOfTheDay(todayIso)
            ReasonsCard(p, onEdit = { showWhy = true })
        }
    }

    if (showWhy) {
        WhySheet(
            protection = p,
            onSave = { why, reasons ->
                showWhy = false
                scope.launch(Dispatchers.IO) {
                    repo.setWhyNote(why)
                    repo.setReasons(reasons)
                }
            },
            onDismiss = { showWhy = false }
        )
    }
    if (showPanic) {
        PanicSheet(repo = repo, state = state, onDismiss = { showPanic = false })
    }
}

@Composable
private fun UrgeButton(onOpenUrge: () -> Unit, primary: Boolean = true) {
    val modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 2.dp)
    if (primary) {
        PrimaryButton(text = "I'm having an urge", onClick = onOpenUrge, modifier = modifier, icon = EscIcons.Breath)
    } else {
        SecondaryButton(text = "I'm having an urge", onClick = onOpenUrge, modifier = modifier, icon = EscIcons.Breath)
    }
}

/** One verse a day from `Faith`, the same all day. */
@androidx.compose.runtime.Composable
private fun VerseOfTheDay(todayIso: String) {
    val verse = androidx.compose.runtime.remember(todayIso) {
        app.esc.hell.domain.Faith.verseOfTheDay(java.time.LocalDate.parse(todayIso).toEpochDay())
    }
    app.esc.hell.ui.theme.VerseCard(verse, label = "Verse of the day")
}
