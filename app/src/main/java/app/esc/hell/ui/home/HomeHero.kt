package app.esc.hell.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.domain.Milestones
import app.esc.hell.model.LifetimeTotals
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.GrowthArt
import app.esc.hell.ui.theme.GrowthStages
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.ProgressRing
import app.esc.hell.ui.theme.withFontScaleCap
import app.esc.hell.util.formatDays

private const val HOUR_MS = 60L * 60 * 1000
private const val MINUTE_MS = 60L * 1000

/** What the big number counts: whole days once there is one, hours or minutes before that. */
internal data class StreakFigure(val value: Long, val unitLabel: String, val spoken: String)

internal fun streakFigure(streakMs: Long): StreakFigure {
    val days = streakMs / ProtectionState.DAY_MS
    val hours = streakMs / HOUR_MS
    val minutes = streakMs / MINUTE_MS
    return when {
        days >= 1 -> StreakFigure(days, if (days == 1L) "DAY CLEAN" else "DAYS CLEAN", if (days == 1L) "1 day clean" else "$days days clean")
        hours >= 1 -> StreakFigure(hours, if (hours == 1L) "HOUR CLEAN" else "HOURS CLEAN", if (hours == 1L) "1 hour clean" else "$hours hours clean")
        else -> StreakFigure(minutes, if (minutes == 1L) "MINUTE CLEAN" else "MINUTES CLEAN", if (minutes == 1L) "1 minute clean" else "$minutes minutes clean")
    }
}

/**
 * How far the next milestone is: "7 days to 30 days", "1 day to 1 week". Before the first full
 * day it counts hours instead: "21 hours to your first day".
 */
internal fun nextMarkText(streakMs: Long): String {
    val days = (streakMs / ProtectionState.DAY_MS).toInt()
    if (days < 1) return "${Milestones.timeToNextText(streakMs)} to your first day"
    val next = Milestones.nextMilestone(days)
    return "${formatDays(Milestones.daysToNext(days))} to ${Milestones.label(next)}"
}

/**
 * The streak hero: the growth plant inside a ring that fills toward the next milestone, the day
 * count (capped so it never overflows at large font sizes), the next mark, the best streak and
 * lifetime clean days. TalkBack reads all of it as one node.
 */
@Composable
internal fun StreakHero(
    protection: ProtectionState,
    lifetime: LifetimeTotals,
    now: Long,
    modifier: Modifier = Modifier
) {
    val c = EscTheme.colors
    val streakMs = protection.currentStreakMs(now)
    val days = protection.currentStreakDays(now)
    val figure = streakFigure(streakMs)
    val bestDays = (protection.bestStreakMs(now) / ProtectionState.DAY_MS).toInt()
    val totalDays = (lifetime.cleanMs(protection, now) / ProtectionState.DAY_MS).toInt()
    val showBest = bestDays > days
    val showTotal = totalDays > days
    val stage = GrowthStages.stageFor(days)
    val nextMark = nextMarkText(streakMs)

    val spoken = buildString {
        append(figure.spoken).append(". ")
        append(nextMark).append(". ")
        if (showBest) append("Best streak ${formatDays(bestDays)}. ")
        if (showTotal) append("${formatDays(totalDays)} clean in total. ")
        append("Your plant: ${GrowthStages.describe(stage)}.")
    }

    Column(
        modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = spoken
                heading()
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ProgressRing(
            progress = Milestones.progressToNext(streakMs),
            size = 208.dp,
            strokeWidth = 9.dp
        ) {
            GrowthArt(days = days, size = 186.dp, contentDescription = "")
        }
        Spacer(Modifier.height(EscSpacing.s))
        Text(
            text = figure.value.toString(),
            style = EscType.hero.withFontScaleCap(1.3f),
            color = c.ink,
            maxLines = 1
        )
        Text(figure.unitLabel, style = EscType.label.withFontScaleCap(1.6f), color = c.inkMuted)
        Spacer(Modifier.height(EscSpacing.m))
        Text(
            text = nextMark,
            style = EscType.body,
            color = c.growth,
            textAlign = TextAlign.Center
        )
        if (showBest || showTotal) {
            Spacer(Modifier.height(EscSpacing.m))
            Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                if (showBest) HeroStat("BEST", formatDays(bestDays))
                if (showBest && showTotal) Spacer(Modifier.width(EscSpacing.xl))
                if (showTotal) HeroStat("IN TOTAL", formatDays(totalDays))
            }
        }
    }
}

@Composable
private fun HeroStat(label: String, value: String) {
    val c = EscTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = EscType.titleSmall, color = c.ink, textAlign = TextAlign.Center)
        Text(label, style = EscType.label, color = c.inkMuted, textAlign = TextAlign.Center)
    }
}

/**
 * Shown instead of the streak when protection is off: a welcome that leads to setup, never a
 * "0 days" hero. Earlier totals are mentioned so a returning user knows nothing was lost.
 */
@Composable
internal fun WelcomeCard(
    lifetime: LifetimeTotals,
    protection: ProtectionState,
    now: Long,
    onOpenSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = EscTheme.colors
    val totalDays = (lifetime.cleanMs(protection, now) / ProtectionState.DAY_MS).toInt()
    EscCard(modifier) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            GrowthArt(days = 0, size = 132.dp, contentDescription = "")
        }
        Spacer(Modifier.height(EscSpacing.m))
        Text(
            text = if (lifetime.trackedSinceMs > 0L) "Welcome back" else "A fresh start",
            style = EscType.headline,
            color = c.ink,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(Modifier.height(EscSpacing.s))
        Text(
            text = "Turn on protection and esc keeps blocked sites and searches away across the phone. " +
                "You hand the off switch to a friend, and a plant grows here with every clean day.",
            style = EscType.body,
            color = c.inkMuted
        )
        if (totalDays > 0) {
            Spacer(Modifier.height(EscSpacing.s))
            Text(
                text = "Your ${formatDays(totalDays)} clean so far are kept.",
                style = EscType.body,
                color = c.growth
            )
        }
        Spacer(Modifier.height(EscSpacing.s))
        Text("Setup takes about 5 minutes. Everything stays on your phone.", style = EscType.bodySmall, color = c.inkMuted)
        Spacer(Modifier.height(EscSpacing.l))
        PrimaryButton("Set up protection", onClick = onOpenSetup, modifier = Modifier.fillMaxWidth(), icon = EscIcons.ShieldCheck)
    }
}
