package app.esc.hell

import app.esc.hell.domain.DayStatus
import app.esc.hell.domain.Milestones
import app.esc.hell.domain.Patterns
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset

/** Home and Progress agree on clean days and time to the first milestone. */
class ProgressConsistencyTest {
    private val utc = ZoneOffset.UTC
    private val hour = 60L * 60 * 1000
    private fun at(date: String, h: Int) = LocalDateTime.parse("${date}T%02d:00".format(h)).toInstant(utc).toEpochMilli()

    @Test fun noCleanDayBeforeAFullDayIsTracked() {
        val now = at("2026-12-10", 15)
        val m = Patterns.month(YearMonth.of(2026, 12), emptyList(), trackedSinceMs = now - 3 * hour, now = now, zone = utc)
        assertEquals(0, m.cleanDays)
        assertEquals(0, m.trackedDays)
        assertEquals(DayStatus.UNTRACKED, m.days[LocalDate.parse("2026-12-10")])
    }

    @Test fun afterAFullDayTodayCounts() {
        val now = at("2026-12-10", 15)
        val m = Patterns.month(YearMonth.of(2026, 12), emptyList(), trackedSinceMs = now - 25 * hour, now = now, zone = utc)
        assertEquals(2, m.cleanDays) // the 9th and the 10th
    }

    @Test fun firstMilestoneCountsHours() {
        assertEquals("21 hours", Milestones.timeToNextText(3 * hour))
        assertEquals("1 hour", Milestones.timeToNextText(23 * hour + 30 * 60_000))
        assertEquals("24 hours", Milestones.timeToNextText(0))
        assertEquals("2 days", Milestones.timeToNextText(24 * hour + 1)) // 1 day in, 3 days is next
        assertEquals("1 day", Milestones.timeToNextText(2 * 24 * hour))
    }
}
