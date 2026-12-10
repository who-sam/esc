package app.esc.hell.ui.progress

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.domain.DayStatus
import app.esc.hell.domain.MonthSummary
import app.esc.hell.ui.theme.CalendarHeatmap
import app.esc.hell.ui.theme.DayMark
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.withFontScaleCap
import app.esc.hell.util.formatMonthYear
import java.time.LocalDate
import java.time.YearMonth

/**
 * The month calendar: clean days filled, slip days marked softly, and the month's
 * "clean days" count on top. Arrows move between months that have any tracking.
 */
@Composable
internal fun MonthCard(
    summary: MonthSummary,
    today: LocalDate,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = EscTheme.colors
    val month = summary.month
    val isCurrent = month == YearMonth.from(today)
    val title = remember(month) { formatMonthYear(month.atDay(1)) }

    EscCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonthArrow(EscIcons.Back, "Previous month", canGoBack, onPrevious)
            Text(
                title,
                style = EscType.titleSmall,
                color = c.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    }
            )
            MonthArrow(EscIcons.ChevronRight, "Next month", canGoForward, onNext)
        }
        Spacer(Modifier.height(EscSpacing.m))
        MonthCount(summary, isCurrent)
        Spacer(Modifier.height(EscSpacing.l))
        val days = summary.days
        CalendarHeatmap(
            month = month,
            markFor = { date -> days[date]?.toMark() ?: DayMark.NONE },
            today = today,
            showTitle = false,
            showLegend = summary.trackedDays > 0
        )
    }
}

/** "27 / 30 clean days", read as one sentence. */
@Composable
private fun MonthCount(summary: MonthSummary, isCurrent: Boolean) {
    val c = EscTheme.colors
    val slips = summary.days.values.count { it == DayStatus.SLIP }
    if (summary.trackedDays == 0) {
        Text(
            if (isCurrent) "Nothing tracked yet this month." else "Nothing tracked this month.",
            style = EscType.bodySmall,
            color = c.inkMuted
        )
        return
    }
    val spoken = buildString {
        append("${summary.cleanDays} of ${summary.trackedDays} tracked days clean")
        if (isCurrent) append(" so far")
        if (slips > 0) append(", ${if (slips == 1) "1 day with a slip" else "$slips days with a slip"}")
    }
    // At large font sizes the label goes under the number instead of squeezing beside it.
    val stacked = LocalDensity.current.fontScale > 1.3f
    val labels: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (isCurrent) "Clean days this month" else "Clean days", style = EscType.bodySmall, color = c.ink)
            if (slips > 0) {
                Text(if (slips == 1) "1 day with a slip" else "$slips days with a slip", style = EscType.bodySmall, color = c.inkMuted)
            }
        }
    }
    Column(Modifier.clearAndSetSemantics { contentDescription = spoken }) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(summary.cleanDays.toString(), style = EscType.numberLarge.withFontScaleCap(1.2f), color = c.growth)
            Text(
                " / ${summary.trackedDays}",
                style = EscType.number.withFontScaleCap(1.2f),
                color = c.inkMuted,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            if (!stacked) {
                Spacer(Modifier.width(EscSpacing.m))
                labels(Modifier.weight(1f).padding(bottom = 4.dp))
            }
        }
        if (stacked) labels(Modifier.padding(top = EscSpacing.xs))
    }
}

@Composable
private fun MonthArrow(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(EscSpacing.touchTarget)
            .clip(EscShapes.pill)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = description, onClick = onClick)
            .alpha(if (enabled) 1f else 0.3f)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = EscTheme.colors.ink, modifier = Modifier.size(20.dp))
    }
}
