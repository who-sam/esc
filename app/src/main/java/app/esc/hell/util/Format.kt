package app.esc.hell.util

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/*
 * Locale-aware formatting shared by every screen. Everything uses Locale.getDefault() and the
 * system time zone at call time, so a language change shows up on the next recomposition.
 */

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val DAY_MS = 24 * HOUR_MS

private fun zoned(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone)

/**
 * A compact duration: "3d 4h", "2h 15m", "5m" (never "0m": anything under a minute reads "1m").
 * Negative input reads as zero.
 */
fun formatLongDuration(ms: Long): String {
    val v = ms.coerceAtLeast(0L)
    val d = v / DAY_MS
    val h = (v % DAY_MS) / HOUR_MS
    val m = (v % HOUR_MS) / MINUTE_MS
    return when {
        d > 0 -> "${d}d ${h}h"
        h > 0 -> "${h}h ${m}m"
        else -> "${m.coerceAtLeast(1)}m"
    }
}

/** A spoken form of [formatLongDuration] for TalkBack: "3 days 4 hours", "1 minute". */
fun formatDurationForSpeech(ms: Long): String {
    val v = ms.coerceAtLeast(0L)
    val d = v / DAY_MS
    val h = (v % DAY_MS) / HOUR_MS
    val m = ((v % HOUR_MS) / MINUTE_MS).coerceAtLeast(if (d == 0L && h == 0L) 1 else 0)
    fun unit(n: Long, one: String, many: String) = "$n ${if (n == 1L) one else many}"
    return listOfNotNull(
        unit(d, "day", "days").takeIf { d > 0 },
        unit(h, "hour", "hours").takeIf { h > 0 },
        unit(m, "minute", "minutes").takeIf { m > 0 && d == 0L }
    ).joinToString(" ")
}

/** "1 day", "12 days". */
fun formatDays(days: Int): String = if (days == 1) "1 day" else "$days days"

/** A short local date without the year, e.g. "Mar 4" / "4 mars". */
fun formatDate(ms: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
    DateTimeFormatter.ofPattern(bestPattern("MMMd", locale), locale).format(zoned(ms, zone))

/** A local date with the year, medium style, e.g. "Mar 4, 2026". */
fun formatDateWithYear(ms: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(zoned(ms, zone))

/** Local time of day, following the locale's 12/24-hour habit, e.g. "23:14" / "11:14 PM". */
fun formatTime(ms: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(zoned(ms, zone))

/**
 * A timeline stamp: "Today 23:14", "Yesterday 08:02", else "Mar 4 23:14". "Today" and
 * "Yesterday" stay English until the strings pass.
 */
fun formatTimelineStamp(
    ms: Long,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault()
): String {
    val day = zoned(ms, zone).toLocalDate()
    val today = zoned(now, zone).toLocalDate()
    val prefix = when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> formatDate(ms, zone, locale)
    }
    return "$prefix ${formatTime(ms, zone, locale)}"
}

/** Short weekday name for chart labels, e.g. "Mon" / "lun.". */
fun formatWeekdayShort(date: LocalDate, locale: Locale = Locale.getDefault()): String =
    date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)

/** Full weekday name, e.g. "Sunday". */
fun formatWeekday(day: DayOfWeek, locale: Locale = Locale.getDefault()): String =
    day.getDisplayName(TextStyle.FULL, locale)

/** Month and year for a calendar header, e.g. "March 2026". */
fun formatMonthYear(date: LocalDate, locale: Locale = Locale.getDefault()): String =
    DateTimeFormatter.ofPattern(bestPattern("MMMMy", locale), locale).format(date)

/**
 * A friend code laid out for reading aloud: groups of 5 joined by "-", two groups per line.
 * "ABCDE-FGHJK-LMNPQ-RSTUV" becomes "ABCDE-FGHJK\nLMNPQ-RSTUV".
 */
fun formatCodeForDisplay(code: String): String =
    code.split('-').filter { it.isNotEmpty() }.chunked(2).joinToString("\n") { it.joinToString("-") }

/**
 * Spells a code out for TalkBack, one character at a time, groups separated by pauses:
 * "A B C D E, F G H J K".
 */
fun formatCodeForSpeech(code: String): String =
    code.split('-').filter { it.isNotEmpty() }.joinToString(", ") { it.toCharArray().joinToString(" ") }

/** The locale's best pattern for [skeleton] where the platform offers it, else a sane default. */
private fun bestPattern(skeleton: String, locale: Locale): String =
    runCatching { android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton) }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }
        ?: when (skeleton) {
            "MMMd" -> "MMM d"
            "MMMMy" -> "MMMM yyyy"
            else -> skeleton
        }
