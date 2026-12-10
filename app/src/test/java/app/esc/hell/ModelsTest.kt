package app.esc.hell

import app.esc.hell.domain.DayStatus
import app.esc.hell.domain.Milestones
import app.esc.hell.domain.PatternInsight
import app.esc.hell.domain.Patterns
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.ExtraLock
import app.esc.hell.model.LooseningChange
import app.esc.hell.model.LooseningRequest
import app.esc.hell.model.ProtectionState
import app.esc.hell.model.SlipEntry
import app.esc.hell.model.SlipTrigger
import app.esc.hell.model.UrgeEntry
import app.esc.hell.model.UrgeTool
import app.esc.hell.util.formatCodeForDisplay
import app.esc.hell.util.formatCodeForSpeech
import app.esc.hell.util.formatLongDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

class ModelsTest {
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour

    // --- Effective locks and panic ---

    @Test
    fun panicTurnsEveryLockOnUntilItEnds() {
        val p = ProtectionState(active = true, blockAppStores = true, panicUntilMs = 10 * hour)
        assertTrue(p.effectiveBlockAllBrowsers(9 * hour))
        assertTrue(p.effectiveBlockSocialMedia(9 * hour))
        assertTrue(p.effectiveBlockAppStores(9 * hour))
        assertFalse(p.effectiveBlockAllBrowsers(10 * hour))
        assertFalse(p.effectiveBlockSocialMedia(11 * hour))
        assertTrue(p.effectiveBlockAppStores(11 * hour)) // its own lock stays
        assertEquals(hour, p.panicRemainingMs(9 * hour))
    }

    @Test
    fun withLockAndIsLockOnAgree() {
        ExtraLock.entries.forEach { lock ->
            val on = ProtectionState().withLock(lock, true)
            assertTrue(on.isLockOn(lock))
            assertFalse(on.withLock(lock, false).isLockOn(lock))
            ExtraLock.entries.filter { it != lock }.forEach { assertFalse(on.isLockOn(it)) }
        }
    }

    // --- Loose window and update gate ---

    @Test
    fun looseWindowIsShortAndCantBeStretchedByTheClock() {
        val now = 100 * day
        val open = ProtectionState(active = true, looseWindowUntilMs = now + ProtectionState.LOOSE_WINDOW_MS)
        assertTrue(open.hasLooseWindow(now))
        assertTrue(open.isUpdateAllowed(now))
        assertFalse(open.hasLooseWindow(now + ProtectionState.LOOSE_WINDOW_MS))
        // The clock was moved back a day: the window looks a day long and doesn't count.
        assertFalse(open.hasLooseWindow(now - day))
        assertFalse(ProtectionState(active = true).isUpdateAllowed(now))
        assertTrue(ProtectionState(active = false).isUpdateAllowed(now))
    }

    // --- 7-day wait: wall clock and phone-on time ---

    @Test
    fun exitNeedsPhoneOnTimeToo() {
        val t0 = 1_000 * day
        // Wait requested at t0 with the counter at 50 days; last tick 7 days later, but the phone was
        // only on for 2 of them.
        val p = ProtectionState(
            active = true,
            exitRequestedAtMs = t0,
            exitRequestedMonoMs = 50 * day,
            monotonicMs = 52 * day,
            monotonicCheckedAtMs = t0 + 7 * day
        )
        assertFalse(p.isExitReady(t0 + 7 * day))
        assertEquals(t0 + 12 * day, p.exitReadyAtMs())
        assertTrue(p.isExitReady(t0 + 12 * day))
        assertTrue(p.isExitExpired(t0 + 12 * day + ProtectionState.EXIT_WINDOW_MS))
        // With the flag off only the wall clock counts.
        assertTrue(p.copy(requireMonotonicExit = false).isExitReady(t0 + 7 * day))
    }

    @Test
    fun exitWithoutMonotonicDataFallsBackToWallClock() {
        val p = ProtectionState(active = true, exitRequestedAtMs = 5 * day)
        assertEquals(12 * day, p.exitReadyAtMs())
        assertTrue(p.isExitReady(12 * day))
    }

    @Test
    fun monotonicProjectsFromTheLastTick() {
        val p = ProtectionState(monotonicMs = 10_000, monotonicCheckedAtMs = 1_000)
        assertEquals(15_000L, p.monotonicNowMs(6_000))
        assertEquals(10_000L, p.monotonicNowMs(500)) // never runs backwards
        assertNull(ProtectionState().monotonicNowMs(6_000))
    }

    @Test
    fun looseningRequestNeedsBothClocks() {
        val r = LooseningRequest(1, LooseningChange.ChangeDns(DnsFilter.CLOUDFLARE_FAMILY), requestedAtMs = 0, requestedMonoMs = 0)
        assertFalse(r.isDue(day - 1, day))
        assertFalse(r.isDue(day, day - 1))
        assertTrue(r.isDue(day, day))
        assertTrue(r.copy(requestedMonoMs = -1).isDue(day, null))
    }

    @Test
    fun dnsHostLookup() {
        assertEquals(DnsFilter.CLOUDFLARE_FAMILY, DnsFilter.fromHost(" Family.Cloudflare-DNS.com. "))
        assertNull(DnsFilter.fromHost("dns.google"))
        assertNull(DnsFilter.fromHost(null))
    }

    // --- Milestones ---

    @Test
    fun milestoneLadder() {
        assertEquals(1, Milestones.nextMilestone(0))
        assertEquals(0, Milestones.stageFor(0))
        assertEquals(3, Milestones.nextMilestone(1))
        assertEquals(1, Milestones.stageFor(2))
        assertEquals(30, Milestones.nextMilestone(23))
        assertEquals(14, Milestones.stageFor(23))
        assertEquals(7, Milestones.daysToNext(23))
        assertEquals(365, Milestones.stageFor(400))
        assertEquals(730, Milestones.nextMilestone(400))
        assertEquals(730, Milestones.nextMilestone(729))
        assertEquals(1095, Milestones.nextMilestone(730))
        assertEquals(0, Milestones.stageIndex(0))
        assertEquals(4, Milestones.stageIndex(20))
        assertEquals(Milestones.DAYS.size, Milestones.stageIndex(500))
    }

    @Test
    fun milestoneProgressAndCelebration() {
        assertEquals(0f, Milestones.progressToNext(14f), 0.0001f)
        assertEquals(0.5f, Milestones.progressToNext(22f), 0.0001f)
        assertEquals(0.5f, Milestones.progressToNext(12 * hour), 0.0001f)
        assertEquals(14, Milestones.uncelebrated(20, lastCelebrated = 7))
        assertNull(Milestones.uncelebrated(20, lastCelebrated = 14))
        assertNull(Milestones.uncelebrated(0, lastCelebrated = 0))
        assertEquals("2 weeks", Milestones.label(14))
        assertEquals("1 year", Milestones.label(365))
        assertEquals("2 years", Milestones.label(730))
    }

    // --- Patterns ---

    private val utc: ZoneId = ZoneOffset.UTC
    private fun at(date: String, hour: Int) = LocalDate.parse(date).atTime(hour, 30).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun noPatternsBeforeThreeEntries() {
        val urges = listOf(UrgeEntry(at("2026-03-02", 23)), UrgeEntry(at("2026-03-03", 23)))
        assertTrue(Patterns.insights(urges, emptyList(), utc, Locale.US).isEmpty())
    }

    @Test
    fun lateNightPatternAndTopTool() {
        val urges = listOf(
            UrgeEntry(at("2026-03-02", 23), UrgeTool.BREATHING),
            UrgeEntry(at("2026-03-03", 0), UrgeTool.BREATHING),
            UrgeEntry(at("2026-03-04", 1), UrgeTool.SWAP),
            UrgeEntry(at("2026-03-05", 14), UrgeTool.BREATHING)
        )
        val insights = Patterns.insights(urges, emptyList(), utc, Locale.US)
        val time = insights.first { it.kind == PatternInsight.Kind.TIME_OF_DAY }
        assertTrue(time.text, time.text.contains("late at night"))
        val tool = insights.first { it.kind == PatternInsight.Kind.TOP_TOOL }
        assertTrue(tool.text.contains("Breathing") && tool.text.contains("3"))
        assertEquals(listOf(UrgeTool.BREATHING, UrgeTool.SWAP), Patterns.toolCounts(urges).keys.toList())
    }

    @Test
    fun topTriggerNeedsAClearLeader() {
        val slips = listOf(
            SlipEntry(at("2026-03-02", 10), setOf(SlipTrigger.TIRED, SlipTrigger.ALONE)),
            SlipEntry(at("2026-03-03", 10), setOf(SlipTrigger.TIRED)),
            SlipEntry(at("2026-03-04", 10), setOf(SlipTrigger.BORED))
        )
        val top = Patterns.topTrigger(slips)
        assertNotNull(top)
        assertEquals("Top trigger: Tired (2 of 3 slips).", top!!.text)
        assertNull(Patterns.topTrigger(slips.take(2)))
        assertNull(Patterns.topTrigger(slips + SlipEntry(at("2026-03-05", 10), setOf(SlipTrigger.BORED))))
    }

    @Test
    fun spreadOutTimesAreNotAPattern() {
        val times = listOf(at("2026-03-02", 8), at("2026-03-03", 14), at("2026-03-04", 20))
        assertNull(Patterns.timeOfDay(times, utc))
    }

    @Test
    fun cleanDaysThisMonth() {
        val now = at("2026-03-10", 12)
        val slips = listOf(SlipEntry(at("2026-03-04", 22)), SlipEntry(at("2026-02-20", 22)))
        val m = Patterns.month(YearMonth.of(2026, 3), slips, trackedSinceMs = at("2026-03-03", 9), now = now, zone = utc)
        assertEquals(DayStatus.UNTRACKED, m.days[LocalDate.parse("2026-03-02")])
        assertEquals(DayStatus.CLEAN, m.days[LocalDate.parse("2026-03-03")])
        assertEquals(DayStatus.SLIP, m.days[LocalDate.parse("2026-03-04")])
        assertEquals(DayStatus.FUTURE, m.days[LocalDate.parse("2026-03-11")])
        assertEquals(7, m.cleanDays) // 3rd and 5th..10th
        assertEquals(8, m.trackedDays)
        val none = Patterns.month(YearMonth.of(2026, 3), emptyList(), trackedSinceMs = 0L, now = now, zone = utc)
        assertEquals(0, none.cleanDays)
    }

    // --- Format ---

    @Test
    fun formatting() {
        assertEquals("1m", formatLongDuration(0))
        assertEquals("2h 5m", formatLongDuration(2 * hour + 5 * 60_000))
        assertEquals("3d 4h", formatLongDuration(3 * day + 4 * hour))
        assertEquals("ABCDE-FGHJK\nLMNPQ-RSTUV", formatCodeForDisplay("ABCDE-FGHJK-LMNPQ-RSTUV"))
        assertEquals("A B, C D", formatCodeForSpeech("AB-CD"))
    }
}
