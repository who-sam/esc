package app.esc.hell.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** What a calendar day shows. Each mark has its own shape and word, not only a colour. */
enum class DayMark(val word: String) {
    /** No data (before tracking began, or protection was off). */
    NONE("no record"),
    CLEAN("clean day"),
    SLIP("slip"),
    FUTURE("upcoming")
}

/**
 * A month grid. Clean days are soft growth-coloured discs with a growth ring; slip days get a soft sunken disc with
 * a small mark under the number; today has an ink ring. Week starts and day names follow [locale].
 * Each day is its own screen-reader node ("3 December 2026, clean day").
 */
@Composable
fun CalendarHeatmap(
    month: YearMonth,
    markFor: (LocalDate) -> DayMark,
    modifier: Modifier = Modifier,
    today: LocalDate = LocalDate.now(),
    locale: Locale = Locale.getDefault(),
    showTitle: Boolean = true,
    showLegend: Boolean = true,
    onDayClick: ((LocalDate) -> Unit)? = null
) {
    val c = EscTheme.colors
    val firstDow = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    val dayOrder = remember(firstDow) { (0 until 7).map { firstDow.plus(it.toLong()) } }
    val spokenFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale) }
    val titleFormat = remember(locale) { DateTimeFormatter.ofPattern("LLLL yyyy", locale) }
    val lead = (month.atDay(1).dayOfWeek.value - firstDow.value + 7) % 7
    val days = month.lengthOfMonth()
    val weeks = (lead + days + 6) / 7

    Column(modifier.fillMaxWidth()) {
        if (showTitle) {
            Text(
                month.format(titleFormat).replaceFirstChar { it.titlecase(locale) },
                style = EscType.titleSmall,
                color = c.ink,
                modifier = Modifier.semantics { heading() }
            )
            Spacer(Modifier.height(EscSpacing.m))
        }
        // Weekday initials: decorative, every day already says its full date.
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
            dayOrder.forEach { dow ->
                Text(
                    dow.getDisplayName(TextStyle.NARROW, locale),
                    style = EscType.label,
                    color = c.inkMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(EscSpacing.s))
        for (w in 0 until weeks) {
            Row(Modifier.fillMaxWidth()) {
                for (d in 0 until 7) {
                    val dayNum = w * 7 + d - lead + 1
                    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        if (dayNum in 1..days) {
                            val date = month.atDay(dayNum)
                            val mark = if (date.isAfter(today)) DayMark.FUTURE else markFor(date)
                            DayCell(
                                day = dayNum,
                                mark = mark,
                                isToday = date == today,
                                spoken = buildString {
                                    append(date.format(spokenFormat)); append(", "); append(mark.word)
                                    if (date == today) append(", today")
                                },
                                onClick = onDayClick?.let { cb -> { cb(date) } }
                            )
                        }
                    }
                }
            }
        }
        if (showLegend) {
            Spacer(Modifier.height(EscSpacing.m))
            Row(horizontalArrangement = Arrangement.spacedBy(EscSpacing.l), verticalAlignment = Alignment.CenterVertically) {
                LegendItem("Clean day") {
                    Box(Modifier.size(12.dp).clip(EscShapes.pill).background(c.growthMuted).border(1.5.dp, c.growth, EscShapes.pill))
                }
                LegendItem("Slip") {
                    Box(Modifier.size(12.dp).clip(EscShapes.pill).background(c.surfaceSunken), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.padding(bottom = 2.dp).size(3.dp).clip(EscShapes.pill).background(c.inkMuted))
                    }
                }
                LegendItem("Today") { Box(Modifier.size(12.dp).border(1.5.dp, c.ink, EscShapes.pill)) }
            }
        }
    }
}

@Composable
private fun DayCell(day: Int, mark: DayMark, isToday: Boolean, spoken: String, onClick: (() -> Unit)?) {
    val c = EscTheme.colors
    val (bg, fg) = when (mark) {
        DayMark.CLEAN -> c.growthMuted to c.ink
        DayMark.SLIP -> c.surfaceSunken to c.ink
        DayMark.NONE -> Color.Transparent to c.inkMuted
        DayMark.FUTURE -> Color.Transparent to c.inkMuted
    }
    Box(
        Modifier
            .padding(3.dp)
            .widthIn(max = 40.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(EscShapes.pill)
            .background(bg)
            .then(
                when {
                    isToday -> Modifier.border(2.dp, c.ink, EscShapes.pill)
                    mark == DayMark.CLEAN -> Modifier.border(1.5.dp, c.growth, EscShapes.pill)
                    else -> Modifier
                }
            )
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .clearAndSetSemantics { contentDescription = spoken },
        contentAlignment = Alignment.Center
    ) {
        Text(
            day.toString(),
            style = EscType.bodySmall.copy(fontWeight = if (isToday || mark == DayMark.CLEAN) FontWeight.Medium else FontWeight.Normal),
            color = if (mark == DayMark.FUTURE) fg.copy(alpha = 0.7f) else fg,
            maxLines = 1
        )
        if (mark == DayMark.SLIP) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .size(4.dp)
                    .clip(EscShapes.pill)
                    .background(c.inkMuted)
            )
        }
    }
}

@Composable
private fun LegendItem(text: String, swatch: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        swatch()
        Spacer(Modifier.width(6.dp))
        Text(text, style = EscType.bodySmall, color = EscTheme.colors.inkMuted)
    }
}
