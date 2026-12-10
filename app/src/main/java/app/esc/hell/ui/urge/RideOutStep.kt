package app.esc.hell.ui.urge

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.ui.moments.MomentBody
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.TickDial

internal const val RIDE_OUT_MS = 15 * 60_000L

/** "12:04" for a countdown. */
internal fun formatClock(ms: Long): String {
    val total = ((ms.coerceAtLeast(0L) + 999) / 1000)
    return "%d:%02d".format(total / 60, total % 60)
}

/** "12 minutes left" / "40 seconds left", for screen readers and captions. */
internal fun spokenLeft(ms: Long): String {
    val s = ((ms.coerceAtLeast(0L) + 999) / 1000).toInt()
    return when {
        s >= 120 -> "${(s + 59) / 60} minutes left"
        s >= 60 -> "1 minute left"
        s == 1 -> "1 second left"
        else -> "$s seconds left"
    }
}

/**
 * The 15-minute urge-surfing timer. The dial runs on the wall clock from [startedAtMs], so it keeps
 * going while the user is away. When it ends, "Did it pass?" is asked right here.
 */
@Composable
internal fun RideOutTimer(
    startedAtMs: Long,
    nowMs: Long,
    onPassed: () -> Unit,
    onNotYet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = EscTheme.colors
    val elapsed = (nowMs - startedAtMs).coerceIn(0L, RIDE_OUT_MS)
    val left = RIDE_OUT_MS - elapsed
    val ended = left <= 0L

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        TickDial(
            progress = elapsed / RIDE_OUT_MS.toFloat(),
            size = 240.dp,
            stateDescription = if (ended) "15 minutes done" else spokenLeft(left)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clearAndSetSemantics { }) {
                Text(if (ended) "15:00" else formatClock(left), style = EscType.numberLarge, color = c.ink)
                Spacer(Modifier.height(EscSpacing.xs))
                Text(if (ended) "DONE" else "LEFT", style = EscType.label, color = c.inkMuted)
            }
        }
        Spacer(Modifier.height(EscSpacing.xl))
        if (ended) {
            EscCard(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(
                    "15 minutes. Did it pass?",
                    style = EscType.title,
                    color = c.ink,
                    modifier = Modifier.semantics { heading() }
                )
                Spacer(Modifier.height(EscSpacing.s))
                Text(
                    "However it went, you stayed with it. That is the skill.",
                    style = EscType.bodySmall,
                    color = c.inkMuted
                )
                Spacer(Modifier.height(EscSpacing.l))
                PrimaryButton("Yes, it passed", onClick = onPassed, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(EscSpacing.s))
                SecondaryButton("Not yet. 15 more minutes", onClick = onNotYet, modifier = Modifier.fillMaxWidth())
            }
        } else {
            MomentBody(
                "Urges rise, peak and fade, usually within 10 to 20 minutes. Watch this one like a wave. You don't have to act on it.",
                center = true
            )
            Spacer(Modifier.height(EscSpacing.m))
            Text(
                "If you leave this screen, esc will ask when the time is up.",
                style = EscType.bodySmall,
                color = c.inkMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}
