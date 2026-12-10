package app.esc.hell.ui.progress

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.domain.Milestones
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.withFontScaleCap

private val DotSize = 22.dp

/**
 * The milestone ladder (1 day to 1 year) as a track: reached marks filled with a check, the next
 * one ringed, later ones faint. Above it, the next milestone and a bar toward it.
 * [streakMs] is the current streak; 0 means no streak yet.
 */
@Composable
internal fun MilestoneCard(streakMs: Long, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    val days = (streakMs / DAY_MS).toInt()
    val next = Milestones.nextMilestone(days)
    val progress = Milestones.progressToNext(streakMs)
    val ladder = Milestones.DAYS
    val reached = ladder.count { it <= days }
    val nextIndex = ladder.indexOf(next) // -1 past a year

    EscCard(modifier) {
        SectionLabel("Milestones")
        Spacer(Modifier.height(EscSpacing.m))
        val toGoText = Milestones.timeToNextText(streakMs)
        val spoken = "Next milestone ${Milestones.label(next)}, $toGoText to go. " +
            "$reached of ${ladder.size} milestones reached."
        Column(
            Modifier.clearAndSetSemantics {
                contentDescription = spoken
                progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
            }
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    "Next: ${Milestones.label(next)}",
                    style = EscType.title,
                    color = c.ink,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "$toGoText to go",
                    style = EscType.labelLarge.withFontScaleCap(1.3f),
                    color = c.inkMuted
                )
            }
            Spacer(Modifier.height(EscSpacing.s))
            ProgressBar(progress)
            Spacer(Modifier.height(EscSpacing.xl))
            Track(ladder, reached, nextIndex)
        }
    }
}

@Composable
private fun ProgressBar(progress: Float) {
    val c = EscTheme.colors
    val shown by animateFloatAsState(progress, EscMotion.emphasizedOrSnap(), label = "toNext")
    Box(
        Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(EscShapes.pill)
            .background(c.growthMuted)
    ) {
        if (shown > 0f) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(shown.coerceAtLeast(0.03f))
                    .clip(EscShapes.pill)
                    .background(c.growth)
            )
        }
    }
}

/** Dots on a line. Decorative for TalkBack: the card already reads the whole state. */
@Composable
private fun Track(ladder: List<Int>, reached: Int, nextIndex: Int) {
    val c = EscTheme.colors
    val n = ladder.size
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val y = DotSize.toPx() / 2f
                val step = size.width / n
                val start = step / 2f
                val end = size.width - step / 2f
                val stroke = 2.dp.toPx()
                drawLine(c.hairline, Offset(start, y), Offset(end, y), stroke, StrokeCap.Round)
                if (reached > 1) {
                    drawLine(c.growth, Offset(start, y), Offset(start + step * (reached - 1), y), stroke, StrokeCap.Round)
                }
            }
    ) {
        ladder.forEachIndexed { i, m ->
            val isReached = i < reached
            val isNext = i == nextIndex
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(DotSize)
                        .clip(EscShapes.pill)
                        .background(
                            when {
                                isReached -> c.growth
                                else -> c.surface
                            }
                        )
                        .border(
                            width = if (isNext) 2.dp else 1.5.dp,
                            color = when {
                                isReached -> c.growth
                                isNext -> c.growth
                                else -> c.hairline
                            },
                            shape = EscShapes.pill
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isReached -> Icon(EscIcons.Check, contentDescription = null, tint = c.onGrowth, modifier = Modifier.size(14.dp))
                        isNext -> Box(Modifier.size(6.dp).clip(EscShapes.pill).background(c.ink))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    shortMilestone(m),
                    style = EscType.label.withFontScaleCap(1.15f),
                    color = if (isReached || isNext) c.ink else c.inkMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 1.dp)
                )
            }
        }
    }
}
