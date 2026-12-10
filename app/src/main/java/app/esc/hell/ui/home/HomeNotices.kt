package app.esc.hell.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.esc.hell.model.ProtectionGap
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.util.formatDate
import app.esc.hell.util.formatLongDuration
import java.time.Instant
import java.time.ZoneId

/** How long after a gap ends Home still mentions it. */
internal const val GAP_NOTICE_MS = 24L * 60 * 60 * 1000

/**
 * A short, neutral sentence about recent times the guard was not running, or null when there
 * were none in the last [GAP_NOTICE_MS]. One gap names its day ("Protection was off for 2h 15m
 * yesterday."); several are summed.
 */
internal fun recentGapText(gaps: List<ProtectionGap>, now: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
    val recent = gaps.filter { it.endMs in (now - GAP_NOTICE_MS)..now && it.durationMs > 0L }
    if (recent.isEmpty()) return null
    val total = recent.sumOf { it.durationMs }
    if (recent.size > 1) {
        return "Protection was off ${recent.size} times since yesterday, ${formatLongDuration(total)} in all."
    }
    val gap = recent.single()
    val day = Instant.ofEpochMilli(gap.startMs).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val whenText = when (day) {
        today -> "today"
        today.minusDays(1) -> "yesterday"
        else -> "on ${formatDate(gap.startMs, zone)}"
    }
    return "Protection was off for ${formatLongDuration(total)} $whenText."
}

/** The amber note about recent protection gaps. Shows nothing when there were none. */
@Composable
internal fun GapBanner(gaps: List<ProtectionGap>, now: Long, onOpenProtection: () -> Unit, modifier: Modifier = Modifier) {
    val text = recentGapText(gaps, now) ?: return
    Banner(
        text = text,
        tone = BannerTone.ATTENTION,
        modifier = modifier,
        actionLabel = "Check",
        onAction = onOpenProtection
    )
}

/** The 7-day wait state in one sentence, or null when no wait is running. */
internal fun exitWaitText(p: ProtectionState, now: Long): String? = when {
    !p.active || !p.exitPending -> null
    p.isExitReady(now) -> "The 7-day wait is over. Protection can be turned off for ${formatLongDuration(p.exitWindowRemainingMs(now))} more."
    p.isExitExpired(now) -> null
    else -> "The 7-day wait is running. ${formatLongDuration(p.exitRemainingMs(now))} left. You can cancel it any time."
}

/** A quiet note while the 7-day wait runs; the controls live on the Protection tab. */
@Composable
internal fun ExitWaitBanner(p: ProtectionState, now: Long, onOpenProtection: () -> Unit, modifier: Modifier = Modifier) {
    val text = exitWaitText(p, now) ?: return
    Banner(
        text = text,
        tone = BannerTone.INFO,
        modifier = modifier,
        actionLabel = "Open",
        onAction = onOpenProtection,
        icon = EscIcons.Timer
    )
}
