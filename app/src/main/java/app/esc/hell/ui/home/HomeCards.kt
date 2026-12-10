package app.esc.hell.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.esc.hell.domain.HealthVerdict
import app.esc.hell.domain.ProtectionHealth
import app.esc.hell.model.CheckIn
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.StatusDot
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.StatusTone
import app.esc.hell.util.formatDurationForSpeech
import app.esc.hell.util.formatLongDuration
import app.esc.hell.util.formatTime

/** Maps the health verdict onto the design system's tones. Null means the first probe is still running. */
internal fun HealthVerdict?.tone(): StatusTone = when (this) {
    null -> StatusTone.NEUTRAL
    HealthVerdict.FullyProtected -> StatusTone.OK
    is HealthVerdict.Attention -> if (critical) StatusTone.ALERT else StatusTone.ATTENTION
    HealthVerdict.Off -> StatusTone.ALERT
}

/**
 * One calm line about protection: the verdict, what needs a look first, and a way to the
 * Protection tab. No checklist here. The whole card is the button, so it stays usable at large
 * font sizes.
 */
@Composable
internal fun HealthSummaryCard(health: ProtectionHealth?, onOpenProtection: () -> Unit, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    val verdict = health?.verdict
    val problems = health?.problems.orEmpty()
    val tone = verdict.tone()
    val state = when (verdict) {
        null -> "Checking"
        HealthVerdict.FullyProtected -> "Protected"
        is HealthVerdict.Attention -> if (verdict.count == 1) "1 thing needs attention" else "${verdict.count} things need attention"
        HealthVerdict.Off -> "Off"
    }
    val detail = when {
        verdict == null -> "Checking each layer…"
        verdict == HealthVerdict.FullyProtected -> "Every layer is working."
        problems.isNotEmpty() -> problems.first().title + if (problems.size > 1) " and ${problems.size - 1} more" else ""
        else -> verdict.headline
    }
    val stateColor = when (tone) {
        StatusTone.ATTENTION -> c.attention
        StatusTone.ALERT -> c.alert
        else -> c.inkMuted
    }
    EscCard(
        modifier = modifier.semantics { stateDescription = state },
        onClick = onOpenProtection,
        contentPadding = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.l)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(tone)
            Spacer(Modifier.width(EscSpacing.l))
            Column(Modifier.weight(1f)) {
                Text("Protection", style = EscType.titleSmall, color = c.ink)
                Text(state.uppercase(), style = EscType.label, color = stateColor)
                Spacer(Modifier.height(2.dp))
                Text(detail, style = EscType.bodySmall, color = c.inkMuted)
            }
            Spacer(Modifier.width(EscSpacing.s))
            Icon(EscIcons.ChevronRight, contentDescription = null, tint = c.inkMuted)
        }
    }
}

/**
 * Today's optional pledge and check-in. Both can be skipped, and the card says so. Done items
 * show a check and when they happened.
 */
@Composable
internal fun TodayCard(
    today: CheckIn?,
    onPledge: () -> Unit,
    onOpenCheckIn: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = EscTheme.colors
    EscCard(modifier) {
        SectionLabel("Today")
        Spacer(Modifier.height(EscSpacing.s))
        TodayRow(
            icon = EscIcons.Sprout,
            title = "Morning pledge",
            done = today?.pledged == true,
            doneText = today?.takeIf { it.pledged }?.let { "Pledged at ${formatTime(it.pledgedAtMs)}" },
            pendingText = "Just for today, I stay clean.",
            actionLabel = "Pledge",
            onAction = onPledge
        )
        Hairline()
        TodayRow(
            icon = EscIcons.Pen,
            title = "Evening check-in",
            done = today?.checkedIn == true,
            doneText = today?.takeIf { it.checkedIn }?.let { "Checked in at ${formatTime(it.checkedInAtMs)}" },
            pendingText = "How the day went. A few taps.",
            actionLabel = "Check in",
            onAction = onOpenCheckIn
        )
        Spacer(Modifier.height(EscSpacing.xs))
        Text("Both are optional. Skipping one changes nothing.", style = EscType.bodySmall, color = c.inkMuted)
    }
}

@Composable
private fun TodayRow(
    icon: ImageVector,
    title: String,
    done: Boolean,
    doneText: String?,
    pendingText: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    val c = EscTheme.colors
    // At large font sizes the button moves under the text so neither gets squeezed.
    val stacked = LocalDensity.current.fontScale > 1.3f
    val info = @Composable { mod: Modifier ->
        Row(
            mod.semantics(mergeDescendants = true) { stateDescription = if (done) "Done" else "Not done yet" },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (done) c.growthMuted else c.surfaceSunken),
                contentAlignment = Alignment.Center
            ) {
                Icon(if (done) EscIcons.Check else icon, contentDescription = null, tint = if (done) c.growth else c.inkMuted, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(EscSpacing.m))
            Column {
                Text(title, style = EscType.titleSmall, color = c.ink)
                Text(if (done) doneText.orEmpty() else pendingText, style = EscType.bodySmall, color = c.inkMuted)
            }
        }
    }
    if (stacked) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = EscSpacing.s)
        ) {
            info(Modifier.fillMaxWidth())
            if (!done) {
                Spacer(Modifier.height(EscSpacing.s))
                SecondaryButton(actionLabel, onClick = onAction, compact = true, modifier = Modifier.fillMaxWidth())
            }
        }
        return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(vertical = EscSpacing.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        info(Modifier.weight(1f))
        if (!done) {
            Spacer(Modifier.width(EscSpacing.s))
            SecondaryButton(actionLabel, onClick = onAction, compact = true)
        }
    }
}

/**
 * The "I need a hard stop" entry. While a hard stop runs it shows the time left instead, and
 * opening it again lets the user extend it.
 */
@Composable
internal fun HardStopCard(panicRemainingMs: Long, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    val running = panicRemainingMs > 0L
    EscCard(
        modifier = modifier.semantics {
            if (running) stateDescription = "On, ${formatDurationForSpeech(panicRemainingMs)} left"
        },
        onClick = onClick,
        containerColor = if (running) c.attentionContainer else null,
        borderColor = if (running) c.attention.copy(alpha = 0.4f) else null,
        contentPadding = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.l)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(EscIcons.Stop, contentDescription = null, tint = if (running) c.attention else c.ink, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(EscSpacing.l))
            Column(Modifier.weight(1f)) {
                Text(
                    if (running) "Hard stop on · ${formatLongDuration(panicRemainingMs)} left" else "I need a hard stop",
                    style = EscType.titleSmall,
                    color = c.ink
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (running) "Every lock stays on until it ends. Tap to make it longer."
                    else "Every lock on for 1 to 24 hours. It can't be ended early.",
                    style = EscType.bodySmall,
                    color = c.inkMuted
                )
            }
            Spacer(Modifier.width(EscSpacing.s))
            Icon(EscIcons.ChevronRight, contentDescription = null, tint = c.inkMuted)
        }
    }
}

