package app.esc.hell.ui.protection

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.data.EscRepository
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscConfirmDialog
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.ListRow
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.TertiaryButton
import app.esc.hell.ui.theme.TickDial
import app.esc.hell.ui.theme.withFontScaleCap
import app.esc.hell.util.formatDurationForSpeech
import app.esc.hell.util.formatLongDuration
import app.esc.hell.util.formatTimelineStamp
import kotlinx.coroutines.launch

/** A quiet row at the bottom of the tab. The way off is there, but it doesn't call out. */
@Composable
internal fun TurnOffRow(onClick: () -> Unit) {
    val c = EscTheme.colors
    ListRow(
        title = "Turn protection off…",
        subtitle = "With your friend's code, or after a 7-day wait.",
        onClick = onClick,
        trailing = { Icon(EscIcons.ChevronRight, contentDescription = null, tint = c.inkMuted) }
    )
}

/**
 * The running 7-day wait: a dial counting down, "Cancel the wait" first. Once the wait is over the
 * off switch is open for 48 hours; then the wait drops by itself.
 */
@Composable
internal fun WaitCard(
    repo: EscRepository,
    p: ProtectionState,
    now: Long,
    onUseCode: () -> Unit
) {
    val c = EscTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmOff by rememberSaveable { mutableStateOf(false) }
    // A finished wait only opens the off switch for a while; then it closes again.
    LaunchedEffect(now, p.exitRequestedAtMs) { onIo { repo.expireStaleExit(now) } }

    val ready = p.isExitReady(now)
    val total = (p.exitReadyAtMs() - p.exitRequestedAtMs).coerceAtLeast(1L)
    val left = p.exitRemainingMs(now)
    val progress = if (ready) 1f else ((now - p.exitRequestedAtMs).toFloat() / total).coerceIn(0f, 1f)

    EscCard {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            TickDial(
                progress = progress,
                size = 168.dp,
                stateDescription = if (ready) "The wait is over" else "${formatDurationForSpeech(left)} left",
                litColor = c.ink
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (ready) formatLongDuration(p.exitWindowRemainingMs(now)) else formatLongDuration(left),
                        style = EscType.number.withFontScaleCap(1.3f),
                        color = c.ink
                    )
                    Text(if (ready) "TO TURN OFF" else "LEFT", style = EscType.label, color = c.inkMuted)
                }
            }
            Spacer(Modifier.height(EscSpacing.l))
            Text(
                if (ready) "The 7-day wait is over" else "7-day wait running",
                style = EscType.title,
                color = c.ink,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                when {
                    ready -> "You can turn protection off until ${inlineStamp(p.exitReadyAtMs() + ProtectionState.EXIT_WINDOW_MS, now)}. " +
                        "After that the wait starts over. Or cancel and keep going."
                    p.requireMonotonicExit -> "Protection stays fully on until about ${inlineStamp(p.exitReadyAtMs(), now)}. " +
                        "Time with the phone off doesn't count. Most urges are gone long before."
                    else -> "Protection stays fully on until ${inlineStamp(p.exitReadyAtMs(), now)}. Most urges are gone long before."
                },
                style = EscType.body,
                color = c.inkMuted,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(EscSpacing.xl))
        PrimaryButton(
            "Cancel the wait",
            onClick = { scope.launch { onIo { repo.cancelFallbackExit() } } },
            icon = EscIcons.ShieldCheck,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(EscSpacing.m))
        if (ready) {
            SecondaryButton("Turn protection off", onClick = { confirmOff = true }, modifier = Modifier.fillMaxWidth())
        } else {
            SecondaryButton("Use my friend's code instead", onClick = onUseCode, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(EscSpacing.xs))
            TertiaryButton(
                "Tell my friend",
                icon = EscIcons.Share,
                onClick = { context.messageFriend(repo, p.friendPhone, waitMessage(p, now)) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (confirmOff) {
        EscConfirmDialog(
            title = "Turn protection off?",
            text = "If this is an urge talking, keep it on. It will pass. Turning protection back on later needs a new friend code.",
            confirmLabel = "Turn off",
            dismissLabel = "Keep it on",
            destructive = true,
            onConfirm = {
                confirmOff = false
                scope.launch { onIo { repo.deactivateProtection(codeVerified = false) } }
            },
            onDismiss = { confirmOff = false }
        )
    }
}

/** The neutral heads-up for the friend when the 7-day wait starts. */
internal fun waitMessage(p: ProtectionState, now: Long): String =
    "Heads up: I started the 7-day wait to turn off esc's protection. It ends around " +
        "${inlineStamp(p.exitReadyAtMs(), now)}. If you can, check in with me before then."
