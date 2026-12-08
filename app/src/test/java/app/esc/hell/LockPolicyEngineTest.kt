package app.esc.hell

import app.esc.hell.domain.LockPolicyEngine
import app.esc.hell.model.AppLockRule
import app.esc.hell.model.BlockSchedule
import app.esc.hell.model.BlockSource
import app.esc.hell.model.FocusSession
import app.esc.hell.model.StrictnessMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class LockPolicyEngineTest {

    @Test
    fun strictestRuleWinsWhenFocusScheduleAndAppLockOverlap() {
        val nowMs = 1_700_000_000_000L
        val local = LocalDateTime.of(2026, 12, 8, 10, 30, 0) // Tuesday 10:30

        val session = FocusSession(
            id = "s1",
            label = "DEEP WORK",
            startEpochMs = nowMs - 60_000L,
            endEpochMs = nowMs + 1_200_000L,
            strictness = StrictnessMode.STRICT,
            targetPackages = setOf("com.instagram.android"),
            applyToAllLockedApps = true
        )
        val schedule = BlockSchedule(
            id = "sch1",
            name = "MORNING",
            startMinuteOfDay = 9 * 60,
            endMinuteOfDay = 12 * 60,
            daysOfWeek = setOf(2), // Tuesday
            strictness = StrictnessMode.FRICTION,
            targetPackages = setOf("com.instagram.android"),
            applyToAllLockedApps = false,
            enabled = true
        )
        val rules = mapOf(
            "com.instagram.android" to AppLockRule("com.instagram.android", StrictnessMode.PIN)
        )

        val decision = LockPolicyEngine.evaluatePackage(
            packageName = "com.instagram.android",
            nowEpochMs = nowMs,
            localDateTime = local,
            activeSession = session,
            schedules = listOf(schedule),
            appLockRules = rules,
            // Even if temporary unlocks exist in memory, STRICT must ignore them!
            frictionUnlockUntilMs = mapOf("com.instagram.android" to nowMs + 300_000L),
            currentlyPinUnlockedPackage = "com.instagram.android",
            lastPinUnlockMs = mapOf("com.instagram.android" to nowMs),
            pinGraceMinutes = 5
        )

        assertNotNull(decision)
        assertTrue(decision!!.isBlocked)
        assertEquals(StrictnessMode.STRICT, decision.strictness)
        assertEquals(BlockSource.FOCUS_SESSION, decision.source)
        assertEquals(1_200_000L, decision.remainingMs)
    }

    @Test
    fun overnightScheduleEvaluatesPreviousDayAfterMidnight() {
        val schedule = BlockSchedule(
            id = "night",
            name = "FRIDAY NIGHT DETOX",
            startMinuteOfDay = 23 * 60, // 23:00
            endMinuteOfDay = 7 * 60,    // 07:00
            daysOfWeek = setOf(5),      // Friday only
            strictness = StrictnessMode.STRICT,
            targetPackages = setOf("com.zhiliaoapp.musically"),
            applyToAllLockedApps = false,
            enabled = true
        )

        // Saturday 02:30 AM -> Friday night's overnight schedule is STILL active!
        val saturdayEarly = LocalDateTime.of(2026, 12, 12, 2, 30, 0)
        val remainingSat = LockPolicyEngine.activeScheduleRemainingMs(schedule, saturdayEarly)
        assertNotNull(remainingSat)
        // 4h 30m = 270 minutes = 16,200,000 ms
        assertEquals(270L * 60L * 1000L, remainingSat)

        // Saturday 07:00 AM -> schedule has ended
        val saturdayEnd = LocalDateTime.of(2026, 12, 12, 7, 0, 0)
        assertNull(LockPolicyEngine.activeScheduleRemainingMs(schedule, saturdayEnd))

        // Sunday 02:30 AM -> Saturday wasn't enabled, so inactive
        val sundayEarly = LocalDateTime.of(2026, 12, 13, 2, 30, 0)
        assertNull(LockPolicyEngine.activeScheduleRemainingMs(schedule, sundayEarly))
    }

    @Test
    fun frictionFiveMinuteUnlockExpiresExactlyAtBoundary() {
        val nowMs = 1_700_000_000_000L
        val local = LocalDateTime.of(2026, 12, 8, 15, 0, 0)
        val rules = mapOf(
            "com.twitter.android" to AppLockRule("com.twitter.android", StrictnessMode.FRICTION)
        )
        val unlockUntil = nowMs + LockPolicyEngine.FRICTION_UNLOCK_DURATION_MS

        // Inside 5-minute window -> allowed
        val during = LockPolicyEngine.evaluatePackage(
            packageName = "com.twitter.android",
            nowEpochMs = nowMs + 4L * 60_000L,
            localDateTime = local,
            activeSession = null,
            schedules = emptyList(),
            appLockRules = rules,
            frictionUnlockUntilMs = mapOf("com.twitter.android" to unlockUntil),
            currentlyPinUnlockedPackage = null,
            lastPinUnlockMs = emptyMap(),
            pinGraceMinutes = 0
        )
        assertNotNull(during)
        assertFalse(during!!.isBlocked)

        // 1ms past 5 minutes -> immediately blocked again!
        val after = LockPolicyEngine.evaluatePackage(
            packageName = "com.twitter.android",
            nowEpochMs = unlockUntil + 1L,
            localDateTime = local,
            activeSession = null,
            schedules = emptyList(),
            appLockRules = rules,
            frictionUnlockUntilMs = mapOf("com.twitter.android" to unlockUntil),
            currentlyPinUnlockedPackage = null,
            lastPinUnlockMs = emptyMap(),
            pinGraceMinutes = 0
        )
        assertNotNull(after)
        assertTrue(after!!.isBlocked)
        assertEquals(StrictnessMode.FRICTION, after.strictness)
    }
}
