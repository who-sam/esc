package app.esc.hell.ui.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import app.esc.hell.model.ProtectionGap
import app.esc.hell.model.TamperEvent
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.TertiaryButton
import app.esc.hell.util.formatLongDuration
import app.esc.hell.util.formatTimelineStamp

/** How many log lines show at first, and how many more each "Show more" adds. */
internal const val LOG_PAGE = 8

/**
 * The protection log: what esc stopped and when protection was weakened, newest first, in
 * neutral words ("Today 23:14 · App info for esc closed"). Guard gaps from the last 30 days are
 * summed up on top.
 *
 * @param events newest first.
 */
@Composable
internal fun ProtectionLogCard(
    events: List<TamperEvent>,
    recentGaps: List<ProtectionGap>,
    visible: Int,
    everProtected: Boolean,
    now: Long,
    onShowMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = EscTheme.colors
    EscCard(modifier) {
        SectionLabel("Protection log")
        Spacer(Modifier.height(EscSpacing.xs))
        Text("What esc stepped in on, and when protection was weaker.", style = EscType.bodySmall, color = c.inkMuted)
        if (recentGaps.isNotEmpty()) {
            Spacer(Modifier.height(EscSpacing.m))
            val total = formatLongDuration(recentGaps.sumOf { it.durationMs })
            val times = if (recentGaps.size == 1) "once" else "${recentGaps.size} times"
            Banner(
                text = "The guard was not running $times in the last 30 days, $total in total.",
                tone = BannerTone.ATTENTION
            )
        }
        Spacer(Modifier.height(EscSpacing.s))
        if (events.isEmpty()) {
            Text(
                if (everProtected) "Nothing to report. esc has not had to step in." else "Starts when protection is on.",
                style = EscType.body,
                color = c.inkMuted,
                modifier = Modifier.padding(vertical = EscSpacing.s)
            )
            return@EscCard
        }
        events.take(visible).forEachIndexed { i, e ->
            if (i > 0) Hairline()
            LogRow(e, now)
        }
        val left = events.size - visible
        if (left > 0) {
            Spacer(Modifier.height(EscSpacing.xs))
            TertiaryButton(
                text = "Show ${minOf(left, LOG_PAGE * 2)} more",
                onClick = onShowMore,
                icon = EscIcons.ChevronDown,
                color = c.ink,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun LogRow(e: TamperEvent, now: Long) {
    val c = EscTheme.colors
    val stopped = e.kind.isStop
    val stamp = formatTimelineStamp(e.atMs, now)
    val word = if (stopped) "Stopped" else "Protection was weaker"
    val spoken = listOf(stamp, e.kind.label, e.detail.takeIf { it.isNotBlank() }, word)
        .filterNotNull().joinToString(". ")
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = EscSpacing.m)
            .clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.Top
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(EscShapes.pill)
                .background(if (stopped) c.surfaceSunken else c.attentionContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (stopped) EscIcons.ShieldCheck else EscIcons.Attention,
                contentDescription = null,
                tint = if (stopped) c.ink else c.attention,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(EscSpacing.m))
        Column(Modifier.weight(1f)) {
            Text(stamp.uppercase(), style = EscType.label, color = c.inkMuted)
            Spacer(Modifier.height(2.dp))
            Text(e.kind.label, style = EscType.body, color = c.ink)
            if (e.detail.isNotBlank()) {
                Text(e.detail, style = EscType.bodySmall, color = c.inkMuted)
            }
        }
    }
}
