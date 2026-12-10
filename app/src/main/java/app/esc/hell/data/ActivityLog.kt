package app.esc.hell.data

import app.esc.hell.model.CheckIn
import app.esc.hell.model.DailyStat
import app.esc.hell.model.EscUiState
import app.esc.hell.model.LifetimeTotals
import app.esc.hell.model.ProtectionGap
import app.esc.hell.model.SlipEntry
import app.esc.hell.model.SlipTrigger
import app.esc.hell.model.TamperEvent
import app.esc.hell.model.TamperKind
import app.esc.hell.model.UrgeEntry
import app.esc.hell.model.UrgeTool
import app.esc.hell.util.formatLongDuration
import java.time.Instant
import java.time.ZoneId

/**
 * The streak and the logs: slips, urges, pledges and check-ins, protection events, guard
 * heartbeat and daily counters. Implemented by [EscRepository]; every call is thread-safe and
 * cheap (no hashing; logs are written with `apply()`), so the guard may call it from its worker.
 *
 * Every `now` parameter defaults to [nowMs], the repository's clock.
 */
interface EscActivityLog {
    /** The repository's wall clock. */
    fun nowMs(): Long

    /** Logs a slip: the streak restarts, lifetime totals keep the clean time. [note] is user text. */
    fun recordSlip(triggers: Set<SlipTrigger> = emptySet(), note: String = "", now: Long = nowMs())

    /** Starts the streak if none is running (first setup). */
    fun startStreakIfNeeded(now: Long = nowMs())

    /** An urge passed. [helped] is what the user said helped, if anything. */
    fun recordUrge(helped: UrgeTool? = null, now: Long = nowMs())

    /** Today's pledge. Making it again keeps the first time. */
    fun pledgeToday(now: Long = nowMs())

    /** Today's check-in. [mood] is 1..5, [urges] at least 0; null leaves a value out. */
    fun saveCheckIn(mood: Int?, urges: Int?, note: String, now: Long = nowMs())

    /** A blocked page was closed (daily and lifetime counters). */
    fun recordContentBlocked(now: Long = nowMs())

    /** A Settings page, safe-mode prompt or other browser was stopped (daily and lifetime counters). */
    fun recordTamperBlocked(now: Long = nowMs())

    /**
     * Adds an entry to the protection timeline (at most [EscUiState.MAX_TAMPER_EVENTS] are kept).
     * Log only: the counters are [recordTamperBlocked]. [detail] must be short and neutral and
     * never name blocked content.
     */
    fun recordTamperEvent(kind: TamperKind, detail: String = "", now: Long = nowMs())

    /**
     * The guard is alive. Call on every guard tick, and only from code that proves the guard runs;
     * it writes at most once a minute. When the last sign of life is more than
     * [EscRepository.GAP_THRESHOLD_MS] old while protection is on, and the guard didn't report the
     * screen going off in between, records a [ProtectionGap] and a [TamperKind.GUARD_GAP] event.
     *
     * @param screenOn pass false when the screen turns off: silence until the next call is expected.
     * @return the gap this call recorded, if any.
     */
    fun heartbeat(now: Long = nowMs(), screenOn: Boolean = true): ProtectionGap?
}

internal class ActivityLogImpl(private val store: StateStore, private val clock: EscClock) : EscActivityLog {
    private val storage get() = store.storage

    private var lastAliveMs: Long = storage.lastAliveMs()
    private var lastAlivePersistedMs: Long = lastAliveMs
    private var asleep: Boolean = storage.wasAsleep()
    private var lastAliveBoot: Int = storage.lastAliveBoot()

    override fun nowMs(): Long = clock.nowMs()

    override fun recordSlip(triggers: Set<SlipTrigger>, note: String, now: Long) = synchronized(store.lock) {
        val p = store.value.protection
        val streak = p.currentStreakMs(now)
        store.updateProtection {
            it.copy(longestStreakMs = it.bestStreakMs(now), slipCount = it.slipCount + 1, cleanSinceMs = now)
        }
        ensureTracking(if (p.cleanSinceMs > 0L) p.cleanSinceMs else now)
        store.mutate { s ->
            val slips = (s.slips + SlipEntry(now, triggers, note.trim().take(MAX_NOTE))).takeLast(EscUiState.MAX_SLIPS)
            val life = s.lifetime.copy(completedCleanMs = s.lifetime.completedCleanMs + streak)
            storage.saveSlips(slips)
            storage.saveLifetime(life)
            s.copy(slips = slips, lifetime = life)
        }
    }

    override fun startStreakIfNeeded(now: Long) {
        if (store.value.protection.cleanSinceMs <= 0L) store.updateProtection { it.copy(cleanSinceMs = now) }
        ensureTracking(now)
    }

    /** Sets the lifetime start once. */
    fun ensureTracking(since: Long) = store.mutate { s ->
        if (s.lifetime.trackedSinceMs > 0L) return@mutate s
        val life = s.lifetime.copy(trackedSinceMs = since)
        storage.saveLifetime(life)
        s.copy(lifetime = life)
    }

    override fun recordUrge(helped: UrgeTool?, now: Long) {
        store.mutate { s ->
            val log = (s.urgeLog + UrgeEntry(now, helped)).takeLast(EscUiState.MAX_URGES)
            storage.saveUrges(log)
            s.copy(urgeLog = log)
        }
        bumpLifetime { it.copy(urgesResisted = it.urgesResisted + 1) }
        updateDayStat(now) { it.copy(urgesResisted = it.urgesResisted + 1) }
    }

    override fun pledgeToday(now: Long) = updateCheckIn(now) { if (it.pledged) it else it.copy(pledgedAtMs = now) }

    override fun saveCheckIn(mood: Int?, urges: Int?, note: String, now: Long) = updateCheckIn(now) {
        it.copy(
            mood = mood?.coerceIn(1, 5),
            urges = urges?.coerceAtLeast(0),
            note = note.trim().take(MAX_NOTE),
            checkedInAtMs = now
        )
    }

    private fun updateCheckIn(now: Long, transform: (CheckIn) -> CheckIn) = store.mutate { s ->
        val date = dateIso(now)
        val current = s.checkIns.lastOrNull { it.dateIso == date } ?: CheckIn(date)
        val list = (s.checkIns.filterNot { it.dateIso == date } + transform(current))
            .sortedBy { it.dateIso }.takeLast(EscUiState.MAX_CHECK_INS)
        storage.saveCheckIns(list)
        s.copy(checkIns = list)
    }

    override fun recordContentBlocked(now: Long) {
        bumpLifetime { it.copy(pagesClosed = it.pagesClosed + 1) }
        updateDayStat(now) { it.copy(contentBlockedCount = it.contentBlockedCount + 1) }
    }

    override fun recordTamperBlocked(now: Long) {
        bumpLifetime { it.copy(tamperStopped = it.tamperStopped + 1) }
        updateDayStat(now) { it.copy(tamperBlockedCount = it.tamperBlockedCount + 1) }
    }

    override fun recordTamperEvent(kind: TamperKind, detail: String, now: Long) = store.mutate { s ->
        val events = (s.tamperEvents + TamperEvent(now, kind, detail.take(MAX_DETAIL))).takeLast(EscUiState.MAX_TAMPER_EVENTS)
        storage.saveTamperEvents(events)
        s.copy(tamperEvents = events)
    }

    override fun heartbeat(now: Long, screenOn: Boolean): ProtectionGap? = synchronized(store.lock) {
        val p = store.value.protection
        val last = lastAliveMs
        val boot = clock.bootCount()
        val gap = if (screenOn && !asleep && p.active && last > 0L) {
            var start = maxOf(last, p.activatedAtMs)
            // Exactly one boot since the last sign of life: the phone was switched off (or the battery
            // died), which needn't send "screen off" first. The time it was off isn't a gap; only the
            // time since this boot counts. Two or more boots (an extra one into safe mode, where esc
            // doesn't run) keep the whole stretch.
            if (boot >= 0 && lastAliveBoot >= 0 && boot == lastAliveBoot + 1) {
                start = maxOf(start, now - clock.elapsedRealtimeMs())
            }
            if (now - start > EscRepository.GAP_THRESHOLD_MS) ProtectionGap(start, now) else null
        } else null
        val wasAsleep = asleep
        val bootChanged = boot != lastAliveBoot
        lastAliveMs = now
        lastAliveBoot = boot
        asleep = !screenOn
        if (gap != null || bootChanged || wasAsleep != asleep || now < lastAlivePersistedMs || now - lastAlivePersistedMs >= HEARTBEAT_PERSIST_MS) {
            storage.setLastAlive(now, asleep, boot)
            lastAlivePersistedMs = now
        }
        if (gap != null) {
            store.mutate { s ->
                val gaps = (s.gaps + gap).takeLast(EscUiState.MAX_GAPS)
                storage.saveGaps(gaps)
                s.copy(gaps = gaps)
            }
            recordTamperEvent(TamperKind.GUARD_GAP, "Off for ${formatLongDuration(gap.durationMs)}", now)
        }
        gap
    }

    /** Protection just started: silence before [now] is not a gap. */
    fun resetHeartbeat(now: Long) = synchronized(store.lock) {
        lastAliveMs = now
        lastAlivePersistedMs = now
        asleep = false
        lastAliveBoot = clock.bootCount()
        storage.setLastAlive(now, asleep = false, bootCount = lastAliveBoot)
    }

    /** The wall clock jumped by [delta]: shift the wall-clock stamps this log keeps. */
    fun shiftWallClock(delta: Long) = synchronized(store.lock) {
        if (lastAliveMs > 0L) {
            lastAliveMs += delta
            lastAlivePersistedMs = lastAliveMs
            storage.setLastAlive(lastAliveMs, asleep)
        }
        val tracked = store.value.lifetime.trackedSinceMs
        if (tracked > 0L) bumpLifetime { it.copy(trackedSinceMs = tracked + delta) }
    }

    private fun bumpLifetime(transform: (LifetimeTotals) -> LifetimeTotals) = store.mutate { s ->
        val life = transform(s.lifetime)
        storage.saveLifetime(life)
        s.copy(lifetime = life)
    }

    private fun updateDayStat(now: Long, transform: (DailyStat) -> DailyStat) = store.mutate { s ->
        val date = dateIso(now)
        val map = s.dailyStats.toMutableMap()
        map[date] = transform(map[date] ?: DailyStat(dateIso = date))
        if (map.size > EscUiState.MAX_DAILY_STATS) {
            map.keys.sorted().take(map.size - EscUiState.MAX_DAILY_STATS).forEach(map::remove)
        }
        storage.saveDailyStats(map)
        s.copy(dailyStats = map)
    }

    private fun dateIso(now: Long): String = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    private companion object {
        const val MAX_NOTE = 600
        const val MAX_DETAIL = 120
        const val HEARTBEAT_PERSIST_MS = 60_000L
    }
}
