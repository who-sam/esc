package app.esc.hell.domain

import app.esc.hell.model.ProtectionState
import app.esc.hell.model.SlipEntry
import app.esc.hell.model.SlipTrigger
import app.esc.hell.model.UrgeEntry
import app.esc.hell.model.UrgeTool
import app.esc.hell.util.formatWeekday
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

/** A part of the day (local time), for "most urges come ..." insights. */
enum class DayPart(val phrase: String) {
    NIGHT("late at night"),
    EARLY("in the small hours"),
    MORNING("in the morning"),
    AFTERNOON("in the afternoon"),
    EVENING("in the evening");

    companion object {
        /** NIGHT is 23:00–01:59, EARLY 02:00–04:59. */
        fun of(hour: Int): DayPart = when (hour) {
            23, 0, 1 -> NIGHT
            in 2..4 -> EARLY
            in 5..11 -> MORNING
            in 12..17 -> AFTERNOON
            else -> EVENING
        }
    }
}

/** One on-device insight. [text] is a full, neutral sentence ready to show. */
data class PatternInsight(val kind: Kind, val text: String) {
    enum class Kind { TIME_OF_DAY, WEEKDAY, TOP_TRIGGER, TOP_TOOL }
}

/** How a calendar day looks on the heatmap. */
enum class DayStatus { CLEAN, SLIP, UNTRACKED, FUTURE }

/** Clean days in one month, counted only from when tracking started up to today. */
data class MonthSummary(
    val month: YearMonth,
    val cleanDays: Int,
    /** Days in the month that were tracked so far (the denominator of "27/30"). */
    val trackedDays: Int,
    val days: Map<LocalDate, DayStatus>
)

/**
 * On-device patterns from the logs. Nothing leaves the phone. Every insight needs at least
 * [MIN_ENTRIES] entries and a clear lead, so a handful of random times never reads as a pattern.
 */
object Patterns {
    const val MIN_ENTRIES = 3

    /** Share of entries the top bucket needs before it's called a pattern. */
    private const val MIN_SHARE = 0.4

    /**
     * Insights from urges and slips together ("moments"), plus the top slip trigger and the urge
     * tool that helped most. Empty until there's enough data.
     */
    fun insights(
        urges: List<UrgeEntry>,
        slips: List<SlipEntry>,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault()
    ): List<PatternInsight> = listOfNotNull(
        timeOfDay(urges.map { it.atMs } + slips.map { it.atMs }, zone),
        weekday(urges.map { it.atMs } + slips.map { it.atMs }, zone, locale),
        topTrigger(slips),
        topTool(urges)
    )

    /** "Most urges come late at night." */
    fun timeOfDay(times: List<Long>, zone: ZoneId = ZoneId.systemDefault()): PatternInsight? {
        val (part, _) = leader(times.map { DayPart.of(Instant.ofEpochMilli(it).atZone(zone).hour) }) ?: return null
        return PatternInsight(PatternInsight.Kind.TIME_OF_DAY, "Most urges come ${part.phrase}.")
    }

    /** "Hardest day: Sunday." */
    fun weekday(
        times: List<Long>,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault()
    ): PatternInsight? {
        // Seven buckets need more data than five before a lead means anything.
        if (times.size < MIN_ENTRIES * 2) return null
        val (day, _) = leader(times.map { Instant.ofEpochMilli(it).atZone(zone).dayOfWeek }) ?: return null
        return PatternInsight(PatternInsight.Kind.WEEKDAY, "Hardest day: ${formatWeekday(day, locale)}.")
    }

    /** "Top trigger: Tired (3 of 5 slips)." */
    fun topTrigger(slips: List<SlipEntry>): PatternInsight? {
        val tagged = slips.filter { it.triggers.isNotEmpty() }
        if (tagged.size < MIN_ENTRIES) return null
        val counts = tagged.flatMap { it.triggers }.groupingBy { it }.eachCount()
        val top = counts.entries.sortedWith(compareByDescending<Map.Entry<SlipTrigger, Int>> { it.value }.thenBy { it.key.ordinal }).first()
        if (counts.values.count { it == top.value } > 1) return null
        return PatternInsight(
            PatternInsight.Kind.TOP_TRIGGER,
            "Top trigger: ${top.key.label} (${top.value} of ${tagged.size} slips)."
        )
    }

    /** "What helps most: Breathing (4 times)." */
    fun topTool(urges: List<UrgeEntry>): PatternInsight? {
        val counts = toolCounts(urges)
        if (counts.values.sum() < MIN_ENTRIES) return null
        val top = counts.entries.first()
        if (counts.values.count { it == top.value } > 1) return null
        return PatternInsight(PatternInsight.Kind.TOP_TOOL, "What helps most: ${top.key.label} (${top.value} times).")
    }

    /** How often each tool helped, most first (ties in declaration order). For "What works for you". */
    fun toolCounts(urges: List<UrgeEntry>): Map<UrgeTool, Int> =
        urges.mapNotNull { it.helped }.groupingBy { it }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<UrgeTool, Int>> { it.value }.thenBy { it.key.ordinal })
            .associate { it.key to it.value }

    /**
     * The heatmap and "clean days this month" for [month]. A day is CLEAN when it was tracked and
     * had no slip, SLIP when a slip was logged on it, UNTRACKED before [trackedSinceMs] (or when
     * nothing was ever tracked), FUTURE after today.
     */
    fun month(
        month: YearMonth,
        slips: List<SlipEntry>,
        trackedSinceMs: Long,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): MonthSummary {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        // Until one full day has been tracked, no day counts as clean yet, the same as the
        // all-time clean days and the first milestone ("21 hours to your first day").
        val trackedFrom = if (trackedSinceMs > 0L && now - trackedSinceMs >= ProtectionState.DAY_MS) {
            Instant.ofEpochMilli(trackedSinceMs).atZone(zone).toLocalDate()
        } else {
            null
        }
        val slipDays = slips.map { Instant.ofEpochMilli(it.atMs).atZone(zone).toLocalDate() }.toSet()
        val days = (1..month.lengthOfMonth()).associate { d ->
            val date = month.atDay(d)
            date to when {
                date.isAfter(today) -> DayStatus.FUTURE
                date in slipDays -> DayStatus.SLIP
                trackedFrom == null || date.isBefore(trackedFrom) -> DayStatus.UNTRACKED
                else -> DayStatus.CLEAN
            }
        }
        return MonthSummary(
            month = month,
            cleanDays = days.values.count { it == DayStatus.CLEAN },
            trackedDays = days.values.count { it == DayStatus.CLEAN || it == DayStatus.SLIP },
            days = days
        )
    }

    /** [month] for the current month. */
    fun thisMonth(
        slips: List<SlipEntry>,
        trackedSinceMs: Long,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): MonthSummary = month(YearMonth.from(Instant.ofEpochMilli(now).atZone(zone)), slips, trackedSinceMs, now, zone)

    /** The bucket with a clear lead (≥ [MIN_SHARE] and strictly ahead of the rest), or null. */
    private fun <T> leader(items: List<T>): Pair<T, Int>? {
        if (items.size < MIN_ENTRIES) return null
        val counts = items.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
        val top = counts.first()
        val runnerUp = counts.getOrNull(1)?.value ?: 0
        if (top.value <= runnerUp || top.value < items.size * MIN_SHARE) return null
        return top.key to top.value
    }
}
