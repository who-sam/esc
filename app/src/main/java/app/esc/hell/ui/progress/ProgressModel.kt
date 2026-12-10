package app.esc.hell.ui.progress

import app.esc.hell.domain.DayStatus
import app.esc.hell.domain.Milestones
import app.esc.hell.domain.MonthSummary
import app.esc.hell.domain.Patterns
import app.esc.hell.model.DailyStat
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ProtectionGap
import app.esc.hell.model.TamperKind
import app.esc.hell.ui.theme.DayMark
import app.esc.hell.util.formatDate
import app.esc.hell.util.formatDays
import app.esc.hell.util.formatLongDuration
import app.esc.hell.util.formatWeekday
import app.esc.hell.util.formatWeekdayShort
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/*
 * Plain calculations behind the Progress tab. No Compose here, so it stays cheap to reason about
 * and every number on screen comes from one place.
 */

internal const val DAY_MS = 24L * 60 * 60 * 1000

/** What the 7-day chart shows. [tab] is the short segmented-control label. */
internal enum class WeekMetric(val tab: String, val spokenName: String, val emptyText: String) {
    CLOSED("Pages closed", "Pages closed", "Nothing closed this week"),
    URGES("Urges", "Urges ridden out", "No urges logged this week. The urge button is always on Home."),
    STOPPED("Stopped", "Bypass attempts stopped", "No bypass attempts this week");

    fun of(stat: DailyStat): Int = when (this) {
        CLOSED -> stat.contentBlockedCount
        URGES -> stat.urgesResisted
        STOPPED -> stat.tamperBlockedCount
    }
}

/** The last 7 days, oldest first, ending today. */
internal class WeekData(val days: List<LocalDate>, private val stats: List<DailyStat>) {
    val labels: List<String> = days.map { formatWeekdayShort(it) }
    val spokenLabels: List<String> = days.map { formatWeekday(it.dayOfWeek) }

    fun values(metric: WeekMetric): List<Int> = stats.map(metric::of)
    fun total(metric: WeekMetric): Int = stats.sumOf(metric::of)
}

internal fun weekOf(state: EscUiState, today: LocalDate): WeekData {
    val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
    return WeekData(days, days.map { d -> state.dailyStats[d.toString()] ?: DailyStat(d.toString()) })
}

internal fun localDate(ms: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

/** When tracking began: the lifetime start, else the current streak start. 0 when never. */
internal fun trackedSinceMs(state: EscUiState): Long =
    state.lifetime.trackedSinceMs.takeIf { it > 0L } ?: state.protection.cleanSinceMs.coerceAtLeast(0L)

/** The earliest month worth showing in the calendar: where tracking (or the first slip) began. */
internal fun firstMonth(state: EscUiState, now: Long, zone: ZoneId = ZoneId.systemDefault()): YearMonth {
    val starts = listOfNotNull(
        trackedSinceMs(state).takeIf { it > 0L },
        state.slips.minOfOrNull { it.atMs }
    )
    val earliest = (starts.minOrNull() ?: now).coerceAtMost(now)
    return YearMonth.from(localDate(earliest, zone))
}

internal fun monthSummary(state: EscUiState, month: YearMonth, now: Long): MonthSummary =
    Patterns.month(month, state.slips, trackedSinceMs(state), now)

internal fun DayStatus.toMark(): DayMark = when (this) {
    DayStatus.CLEAN -> DayMark.CLEAN
    DayStatus.SLIP -> DayMark.SLIP
    DayStatus.UNTRACKED -> DayMark.NONE
    DayStatus.FUTURE -> DayMark.FUTURE
}

/** A milestone squeezed into a few characters for the track: "1d", "1w", "6m", "1y". */
internal fun shortMilestone(days: Int): String = when {
    days == 7 -> "1w"
    days == 14 -> "2w"
    days == 180 -> "6m"
    days >= 365 && days % 365 == 0 -> "${days / 365}y"
    else -> "${days}d"
}

/** All clean time, finished streaks plus the current one, in whole days. */
internal fun lifetimeCleanDays(state: EscUiState, now: Long): Long =
    state.lifetime.cleanMs(state.protection, now) / DAY_MS

/** Protection events that esc stepped in on, as opposed to ones where protection was weakened. */
internal val TamperKind.isStop: Boolean
    get() = this == TamperKind.SETTINGS_PAGE || this == TamperKind.APP_INFO ||
        this == TamperKind.SAFE_MODE || this == TamperKind.OTHER_BROWSER

/** Guard gaps that ended in the last [days] days. */
internal fun recentGaps(gaps: List<ProtectionGap>, now: Long, days: Int = 30): List<ProtectionGap> =
    gaps.filter { it.endMs > now - days * DAY_MS }

/**
 * A short weekly summary for the share sheet. Neutral wording only: it is meant to be safe to
 * send to a friend or paste anywhere.
 */
internal fun weeklyShareText(state: EscUiState, now: Long, today: LocalDate = localDate(now)): String {
    val p = state.protection
    val week = weekOf(state, today)
    val from = formatDate(week.days.first().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
    val to = formatDate(now)
    val month = monthSummary(state, YearMonth.from(today), now)
    return buildList {
        add("My week with esc ($from to $to)")
        add("")
        if (p.cleanSinceMs > 0L) {
            val days = p.currentStreakDays(now)
            add(if (days > 0) "Clean streak: ${formatDays(days)}." else "Clean streak: ${formatLongDuration(p.currentStreakMs(now))}.")
            add("Next milestone: ${Milestones.label(Milestones.nextMilestone(days))}, ${formatDays(Milestones.daysToNext(days))} to go.")
        }
        if (month.trackedDays > 0) add("Clean days this month: ${month.cleanDays} of ${month.trackedDays}.")
        add("Urges ridden out: ${week.total(WeekMetric.URGES)}.")
        add("Pages closed: ${week.total(WeekMetric.CLOSED)}.")
        add("Bypass attempts stopped: ${week.total(WeekMetric.STOPPED)}.")
    }.joinToString("\n")
}
