package app.esc.hell.domain

import app.esc.hell.model.AppLockRule
import app.esc.hell.model.BlockDecision
import app.esc.hell.model.BlockSchedule
import app.esc.hell.model.BlockSource
import app.esc.hell.model.FocusSession
import app.esc.hell.model.StrictnessMode
import java.time.LocalDateTime

/**
 * Pure, deterministic policy engine that evaluates whether a package is currently blocked,
 * which strictness mode wins (STRICT > FRICTION > PIN), and whether temporary unlocks apply.
 */
object LockPolicyEngine {

    const val FRICTION_UNLOCK_DURATION_MS: Long = 5L * 60L * 1000L

    private data class Candidate(
        val strictness: StrictnessMode,
        val source: BlockSource,
        val label: String,
        val remainingMs: Long?,
        val totalMs: Long? = null
    )

    fun evaluatePackage(
        packageName: String,
        nowEpochMs: Long,
        localDateTime: LocalDateTime,
        activeSession: FocusSession?,
        schedules: List<BlockSchedule>,
        appLockRules: Map<String, AppLockRule>,
        frictionUnlockUntilMs: Map<String, Long>,
        currentlyPinUnlockedPackage: String?,
        lastPinUnlockMs: Map<String, Long>,
        pinGraceMinutes: Int,
        isProtectionEnabled: Boolean = true
    ): BlockDecision? {
        if (!isProtectionEnabled) return null

        val allLockedPackages = appLockRules.keys
        val candidates = mutableListOf<Candidate>()

        // 1. Active Focus Session
        if (activeSession != null && activeSession.isActive(nowEpochMs)) {
            val targeted = if (activeSession.applyToAllLockedApps) {
                packageName in allLockedPackages || packageName in activeSession.targetPackages
            } else {
                packageName in activeSession.targetPackages
            }
            if (targeted) {
                candidates += Candidate(
                    strictness = activeSession.strictness,
                    source = BlockSource.FOCUS_SESSION,
                    label = activeSession.label,
                    remainingMs = (activeSession.endEpochMs - nowEpochMs).coerceAtLeast(0L),
                    totalMs = activeSession.totalDurationMs
                )
            }
        }

        // 2. Active Recurring Schedules
        for (schedule in schedules) {
            if (!schedule.enabled) continue
            val remainingMs = activeScheduleRemainingMs(schedule, localDateTime) ?: continue
            val targeted = if (schedule.applyToAllLockedApps) {
                packageName in allLockedPackages || packageName in schedule.targetPackages
            } else {
                packageName in schedule.targetPackages
            }
            if (targeted) {
                candidates += Candidate(
                    strictness = schedule.strictness,
                    source = BlockSource.SCHEDULE,
                    label = schedule.name,
                    remainingMs = remainingMs,
                    totalMs = scheduleDurationMs(schedule)
                )
            }
        }

        // 3. Always-On Per-App Lock Rules
        val appRule = appLockRules[packageName]
        if (appRule != null) {
            candidates += Candidate(
                strictness = appRule.strictness,
                source = BlockSource.APP_LOCK,
                label = "App lock",
                remainingMs = null
            )
        }

        if (candidates.isEmpty()) return null

        // Highest strictness rank wins; break ties by Focus > Schedule > AppLock
        val winner = candidates.maxWith(
            compareBy<Candidate> { it.strictness.rank }
                .thenByDescending {
                    when (it.source) {
                        BlockSource.FOCUS_SESSION -> 3
                        BlockSource.SCHEDULE -> 2
                        BlockSource.APP_LOCK -> 1
                    }
                }
        )

        val isExempt = when (winner.strictness) {
            StrictnessMode.STRICT -> false // Unbreakable: never exempt!
            StrictnessMode.FRICTION -> {
                val expiresAt = frictionUnlockUntilMs[packageName] ?: 0L
                nowEpochMs < expiresAt
            }
            StrictnessMode.PIN -> {
                val sameActiveSession = currentlyPinUnlockedPackage == packageName
                val withinGrace = if (pinGraceMinutes > 0) {
                    val unlockedAt = lastPinUnlockMs[packageName] ?: 0L
                    unlockedAt > 0L && (nowEpochMs - unlockedAt) < pinGraceMinutes * 60_000L
                } else {
                    false
                }
                sameActiveSession || withinGrace
            }
        }

        return BlockDecision(
            packageName = packageName,
            isBlocked = !isExempt,
            strictness = winner.strictness,
            source = winner.source,
            sourceLabel = winner.label,
            remainingMs = winner.remainingMs,
            totalMs = winner.totalMs
        )
    }

    /**
     * Returns remaining milliseconds if [schedule] is active at [now], or null if inactive.
     * Correctly handles overnight schedules (e.g., 23:00 -> 07:00 crossing midnight).
     */
    fun activeScheduleRemainingMs(schedule: BlockSchedule, now: LocalDateTime): Long? {
        if (!schedule.enabled || schedule.daysOfWeek.isEmpty()) return null
        val startMin = schedule.startMinuteOfDay.coerceIn(0, 1439)
        val endMin = schedule.endMinuteOfDay.coerceIn(0, 1439)
        val currentMin = now.hour * 60 + now.minute
        val currentSec = now.second
        val todayDow = now.dayOfWeek.value // 1=Mon..7=Sun

        if (startMin == endMin) {
            // 24-hour block on selected days
            if (todayDow !in schedule.daysOfWeek) return null
            val remainingSecs = ((1440 - currentMin) * 60L - currentSec).coerceAtLeast(1L)
            return remainingSecs * 1000L
        }

        return if (startMin < endMin) {
            // Same-day schedule
            if (todayDow in schedule.daysOfWeek && currentMin in startMin until endMin) {
                val remainingSecs = ((endMin - currentMin) * 60L - currentSec).coerceAtLeast(1L)
                remainingSecs * 1000L
            } else {
                null
            }
        } else {
            // Overnight schedule (e.g. 23:00 -> 07:00)
            when {
                currentMin >= startMin && todayDow in schedule.daysOfWeek -> {
                    val minsUntilEnd = (1440 - currentMin) + endMin
                    val remainingSecs = (minsUntilEnd * 60L - currentSec).coerceAtLeast(1L)
                    remainingSecs * 1000L
                }
                currentMin < endMin -> {
                    val yesterdayDow = if (todayDow == 1) 7 else todayDow - 1
                    if (yesterdayDow in schedule.daysOfWeek) {
                        val remainingSecs = ((endMin - currentMin) * 60L - currentSec).coerceAtLeast(1L)
                        remainingSecs * 1000L
                    } else {
                        null
                    }
                }
                else -> null
            }
        }
    }

    /** Length of one occurrence of [schedule] in ms (overnight aware; equal start/end = 24h). */
    fun scheduleDurationMs(schedule: BlockSchedule): Long {
        val start = schedule.startMinuteOfDay.coerceIn(0, 1439)
        val end = schedule.endMinuteOfDay.coerceIn(0, 1439)
        val mins = when {
            start == end -> 1440
            end > start -> end - start
            else -> 1440 - start + end
        }
        return mins * 60_000L
    }

    fun isScheduleActiveAt(schedule: BlockSchedule, now: LocalDateTime): Boolean =
        activeScheduleRemainingMs(schedule, now) != null

    /**
     * True whenever a STRICT Focus Session or an enabled STRICT Schedule is currently enforcing.
     * Used to lock down self-sabotage controls inside `esc` itself.
     */
    fun isStrictLockCurrentlyEnforced(
        nowEpochMs: Long,
        localDateTime: LocalDateTime,
        activeSession: FocusSession?,
        schedules: List<BlockSchedule>
    ): Boolean {
        if (activeSession != null &&
            activeSession.strictness == StrictnessMode.STRICT &&
            activeSession.isActive(nowEpochMs)
        ) {
            return true
        }
        return schedules.any {
            it.enabled &&
                it.strictness == StrictnessMode.STRICT &&
                isScheduleActiveAt(it, localDateTime)
        }
    }

    /**
     * True if removing [packageName] from locked apps should be disallowed right now due to an
     * active STRICT focus session or active STRICT schedule covering it.
     */
    fun isPackageStrictLockedNow(
        packageName: String,
        nowEpochMs: Long,
        localDateTime: LocalDateTime,
        activeSession: FocusSession?,
        schedules: List<BlockSchedule>,
        appLockRules: Map<String, AppLockRule>
    ): Boolean {
        val allLocked = appLockRules.keys
        if (activeSession != null &&
            activeSession.strictness == StrictnessMode.STRICT &&
            activeSession.isActive(nowEpochMs)
        ) {
            if ((activeSession.applyToAllLockedApps && packageName in allLocked) ||
                packageName in activeSession.targetPackages
            ) {
                return true
            }
        }
        return schedules.any { schedule ->
            schedule.enabled &&
                schedule.strictness == StrictnessMode.STRICT &&
                isScheduleActiveAt(schedule, localDateTime) &&
                ((schedule.applyToAllLockedApps && packageName in allLocked) ||
                    packageName in schedule.targetPackages)
        }
    }
}
