package app.esc.hell.ui.protection

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import app.esc.hell.core.notify.EscNotifications
import app.esc.hell.core.platform.isAccessibilityServiceEnabled
import app.esc.hell.data.EscRepository
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.BulletList
import app.esc.hell.ui.theme.EscBottomSheet
import app.esc.hell.ui.theme.EscConfirmDialog
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.SegmentedControl
import app.esc.hell.ui.theme.withFontScaleCap
import app.esc.hell.util.formatDurationForSpeech
import app.esc.hell.util.formatLongDuration
import app.esc.hell.util.formatTimelineStamp
import kotlinx.coroutines.launch

private const val HOUR_MS = 60L * 60 * 1000

/**
 * The "I need a hard stop" sheet: every extra lock on for 1, 3, 12 or 24 hours. It can't be ended
 * early, not even with the friend code; while it runs, it can only be extended. Opened from Home,
 * the urge flow and the Protection tab. The caller shows it while its own flag is set and clears
 * the flag in [onDismiss].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PanicSheet(
    repo: EscRepository,
    state: EscUiState,
    onDismiss: () -> Unit
) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = state.protection
    val now = rememberNow(repo, periodMs = 1_000L)
    val running = p.isPanicActive(now)
    val guardOn by produceState(initialValue = true, context) {
        value = onIo { context.isAccessibilityServiceEnabled() }
    }

    // Only durations that would actually move the end later are offered.
    val options = ProtectionState.PANIC_DURATIONS_MS.filter { now + it > p.panicUntilMs }
    var choice by rememberSaveable { mutableStateOf(3 * HOUR_MS) }
    val selected = choice.takeIf { it in options } ?: options.firstOrNull()
    var confirm by remember { mutableStateOf(false) }

    EscBottomSheet(
        onDismiss = onDismiss,
        title = "Hard stop",
        subtitle = "Browsers, app stores and social media close for a set time. It can't be ended early."
    ) {
        if (!p.active) {
            Banner(
                "A hard stop works while protection is on. Set up protection first, then come back here.",
                tone = BannerTone.INFO
            )
            Spacer(Modifier.height(EscSpacing.xl))
            PrimaryButton("Close", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            return@EscBottomSheet
        }

        AnimatedContent(targetState = running, label = "panicState", transitionSpec = {
            fadeIn(EscMotion.standard()) togetherWith fadeOut(EscMotion.standard())
        }) { isRunning ->
            if (isRunning) PanicCountdown(p, now) else PanicExplainer()
        }

        if (!guardOn) {
            Spacer(Modifier.height(EscSpacing.l))
            Banner("The guard is off, so nothing closes right now. Turn it back on in Accessibility.", tone = BannerTone.ALERT)
        }

        if (selected != null) {
            Spacer(Modifier.height(EscSpacing.xl))
            SectionLabel(if (running) "New length, from now" else "How long")
            Spacer(Modifier.height(EscSpacing.s))
            SegmentedControl(
                options = options,
                selected = selected,
                onSelect = { choice = it },
                label = { durationLabel(it) }
            )
            Spacer(Modifier.height(EscSpacing.s))
            Text(
                "Ends ${inlineStamp(maxOf(p.panicUntilMs, now + selected), now)}.",
                style = EscType.bodySmall,
                color = c.inkMuted
            )
            Spacer(Modifier.height(EscSpacing.xl))
            PrimaryButton(
                text = if (running) "Extend to ${durationLabel(selected)} from now" else "Start the hard stop",
                onClick = { confirm = true },
                icon = EscIcons.Stop,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(EscSpacing.m))
        } else {
            Spacer(Modifier.height(EscSpacing.xl))
        }
        SecondaryButton(if (running) "Close" else "Not now", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
    }

    if (confirm && selected != null) {
        val until = maxOf(p.panicUntilMs, now + selected)
        EscConfirmDialog(
            title = if (running) "Extend the hard stop?" else "Start a ${durationLabel(selected)} hard stop?",
            text = "Browsers, app stores and social media stay closed until ${inlineStamp(until, now)}. " +
                "It can't be ended early, not even with your friend's code.",
            confirmLabel = if (running) "Extend" else "Start",
            icon = EscIcons.Stop,
            onConfirm = {
                confirm = false
                scope.launch {
                    val ok = onIo { repo.startPanicLockdown(selected) }
                    if (ok) {
                        val end = repo.state.value.protection.panicUntilMs
                        onIo { EscNotifications.showPanicCountdown(context.applicationContext, end) }
                    }
                }
            },
            onDismiss = { confirm = false }
        )
    }
}

private fun durationLabel(ms: Long): String {
    val h = ms / HOUR_MS
    return if (h == 1L) "1 hour" else "$h hours"
}

@Composable
private fun PanicExplainer() {
    Column {
        BulletList(
            listOf(
                "Every browser closes on sight, Chrome too.",
                "App stores and app installs close.",
                "Social media apps and their sites close.",
                "Calls, messages and other apps keep working."
            )
        )
    }
}

@Composable
private fun PanicCountdown(p: ProtectionState, now: Long) {
    val c = EscTheme.colors
    val left = p.panicRemainingMs(now)
    Column(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "Hard stop on. ${formatDurationForSpeech(left)} left."
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        SectionLabel("Hard stop on", color = c.ink)
        Spacer(Modifier.height(EscSpacing.s))
        Text(
            formatLongDuration(left),
            style = EscType.numberLarge.withFontScaleCap(1.3f),
            color = c.ink,
            textAlign = TextAlign.Center
        )
        Text(
            "left · ends ${inlineStamp(p.panicUntilMs, now)}",
            style = EscType.bodySmall,
            color = c.inkMuted,
            textAlign = TextAlign.Center
        )
    }
}
