package app.esc.hell.data

import android.content.Context
import android.os.SystemClock
import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.model.DnsFilter
import app.esc.hell.domain.LockPolicyEngine
import app.esc.hell.model.AppLockRule
import app.esc.hell.model.BlockDecision
import app.esc.hell.model.BlockSchedule
import app.esc.hell.model.DailyStat
import app.esc.hell.model.EscUiState
import app.esc.hell.model.FocusSession
import app.esc.hell.model.PinLockout
import app.esc.hell.model.StrictnessMode
import app.esc.hell.model.ThemePreference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

sealed interface PinCheck {
    data object Ok : PinCheck
    data class Wrong(val attemptsBeforeLockout: Int) : PinCheck
    data class LockedOut(val remainingMs: Long) : PinCheck
}

class EscRepository private constructor(context: Context) {
    private val appContext: Context = context.applicationContext
    private val storage = EscStorage(context)

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<EscUiState> = _state.asStateFlow()

    private val _pinLockout = MutableStateFlow(
        PinLockout(storage.getPinFailedAttempts(), storage.getPinLockedUntil())
    )
    val pinLockout: StateFlow<PinLockout> = _pinLockout.asStateFlow()

    private val _codeLockout = MutableStateFlow(
        PinLockout(storage.getCodeFailedAttempts(), storage.getCodeLockedUntil())
    )
    val codeLockout: StateFlow<PinLockout> = _codeLockout.asStateFlow()

    // Ephemeral unlock state used by the accessibility service (memory only, cleared on screen off).
    private val frictionUnlocksUntilMs = ConcurrentHashMap<String, Long>()
    private val lastPinUnlockMs = ConcurrentHashMap<String, Long>()

    @Volatile
    var currentlyPinUnlockedPackage: String? = null
        private set

    /** esc itself opened a system screen (accessibility / admin / battery); don't re-ask for the PIN on return. */
    @Volatile
    var skipNextPinGateUntilMs: Long = 0L

    /** esc itself opened a system screen; the tamper guard stays quiet briefly (never during STRICT). */
    @Volatile
    private var tamperGraceUntilMs: Long = 0L

    /** wall-clock minus elapsed-realtime; used to detect manual clock changes during a session. */
    @Volatile
    private var clockOffsetMs: Long = System.currentTimeMillis() - SystemClock.elapsedRealtime()

    private fun loadInitialState(): EscUiState {
        val now = System.currentTimeMillis()
        val storedSession = storage.loadActiveSession()
        val validSession = if (storedSession != null && storedSession.isActive(now)) {
            storedSession
        } else {
            if (storedSession != null) storage.saveActiveSession(null)
            null
        }
        return EscUiState(
            isPinConfigured = !storage.getPinHash().isNullOrBlank(),
            activeSession = validSession,
            schedules = storage.loadSchedules(),
            appLockRules = storage.loadAppLockRules(),
            dailyStats = storage.loadDailyStats(),
            antiTamperEnabled = storage.isAntiTamperEnabled(),
            pinGraceMinutes = storage.getPinGraceMinutes(),
            themePreference = storage.getThemePreference(),
            showSystemApps = storage.shouldShowSystemApps(),
            isProtectionEnabled = storage.isProtectionEnabled(),
            totalSessionsCompleted = storage.getTotalSessionsCompleted(),
            onboardingDone = storage.isOnboardingDone(),
            protection = storage.loadProtection()
        )
    }

    // --- PIN ---

    fun setMasterPin(pin: String): Boolean {
        val clean = SecurityUtils.sanitizePin(pin)
        if (clean.length < SecurityUtils.MIN_PIN_LENGTH) return false
        storage.setPinHash(SecurityUtils.hashPin(clean))
        resetLockout()
        _state.update { it.copy(isPinConfigured = true) }
        return true
    }

    fun checkMasterPin(pin: String, now: Long = System.currentTimeMillis()): PinCheck {
        val lock = _pinLockout.value
        if (lock.remainingMs(now) > 0) return PinCheck.LockedOut(lock.remainingMs(now))
        val stored = storage.getPinHash()
        val ok = SecurityUtils.verifyPin(pin, stored)
        if (ok && SecurityUtils.needsRehash(stored)) storage.setPinHash(SecurityUtils.hashPin(pin))
        return throttle(ok, now, _pinLockout) { a, u -> storage.setPinLockout(a, u) }
    }

    private fun resetLockout() {
        if (_pinLockout.value != PinLockout()) {
            storage.setPinLockout(0, 0L)
            _pinLockout.value = PinLockout()
        }
    }

    /** Shared brute-force throttle: [FREE_ATTEMPTS] tries, then 30s doubling up to 15 minutes. */
    private fun throttle(
        ok: Boolean,
        now: Long,
        flow: MutableStateFlow<PinLockout>,
        persist: (Int, Long) -> Unit
    ): PinCheck {
        if (ok) {
            if (flow.value != PinLockout()) {
                persist(0, 0L)
                flow.value = PinLockout()
            }
            return PinCheck.Ok
        }
        val fails = flow.value.failedAttempts + 1
        return if (fails >= FREE_ATTEMPTS) {
            val step = (fails - FREE_ATTEMPTS).coerceAtMost(5)
            val lockMs = (30_000L shl step).coerceAtMost(15 * 60_000L)
            val next = PinLockout(fails, now + lockMs)
            persist(next.failedAttempts, next.lockedUntilEpochMs)
            flow.value = next
            PinCheck.LockedOut(lockMs)
        } else {
            val next = PinLockout(fails, 0L)
            persist(next.failedAttempts, 0L)
            flow.value = next
            PinCheck.Wrong(FREE_ATTEMPTS - fails)
        }
    }

    // --- Protection (quitting) ---

    fun isProtectionActive(): Boolean = _state.value.protection.active

    private fun updateProtection(transform: (app.esc.hell.model.ProtectionState) -> app.esc.hell.model.ProtectionState) {
        val next = transform(_state.value.protection)
        storage.saveProtection(next)
        _state.update { it.copy(protection = next) }
    }

    /** Turns protection on. [friendCode] has already been handed to the friend; only its hash is kept. */
    fun activateProtection(friendCode: String, now: Long = System.currentTimeMillis()): Boolean {
        val code = SecurityUtils.normalizeFriendCode(friendCode)
        if (code.length != SecurityUtils.FRIEND_CODE_LENGTH) return false
        storage.setFriendCodeHash(SecurityUtils.hashSecret(code))
        tamperGraceUntilMs = 0L
        updateProtection {
            it.copy(
                active = true,
                activatedAtMs = now,
                hasFriendCode = true,
                exitRequestedAtMs = 0L,
                cleanSinceMs = if (it.cleanSinceMs > 0L) it.cleanSinceMs else now
            )
        }
        syncLockdown()
        return true
    }

    fun checkFriendCode(input: String, now: Long = System.currentTimeMillis()): PinCheck {
        val lock = _codeLockout.value
        if (lock.remainingMs(now) > 0) return PinCheck.LockedOut(lock.remainingMs(now))
        val ok = SecurityUtils.verifySecret(SecurityUtils.normalizeFriendCode(input), storage.getFriendCodeHash())
        return throttle(ok, now, _codeLockout) { a, u -> storage.setCodeLockout(a, u) }
    }

    /** Replaces the friend code. Caller must have verified the current one (or waited out the fallback). */
    fun replaceFriendCode(newCode: String): Boolean {
        val code = SecurityUtils.normalizeFriendCode(newCode)
        if (code.length != SecurityUtils.FRIEND_CODE_LENGTH) return false
        storage.setFriendCodeHash(SecurityUtils.hashSecret(code))
        updateProtection { it.copy(hasFriendCode = true, exitRequestedAtMs = 0L) }
        return true
    }

    fun requestFallbackExit(now: Long = System.currentTimeMillis()) {
        if (!isProtectionActive() || _state.value.protection.exitPending) return
        updateProtection { it.copy(exitRequestedAtMs = now) }
    }

    fun cancelFallbackExit() {
        updateProtection { it.copy(exitRequestedAtMs = 0L) }
    }

    /** Turns protection off: only after the friend code was verified or the 7-day wait is over. */
    fun deactivateProtection(codeVerified: Boolean): Boolean {
        val p = _state.value.protection
        if (!p.active) return true
        if (!codeVerified && !p.isExitReady()) return false
        storage.setFriendCodeHash(null)
        updateProtection { it.copy(active = false, exitRequestedAtMs = 0L, hasFriendCode = false) }
        LockdownController.release(appContext)
        return true
    }

    /** Re-applies device-owner policies to match the current state (boot, service start, changes). */
    fun syncLockdown() {
        val p = _state.value.protection
        if (!LockdownController.isDeviceOwner(appContext)) return
        if (p.active) LockdownController.apply(appContext, p.dnsFilter) else LockdownController.release(appContext)
    }

    fun recordSlip(now: Long = System.currentTimeMillis()) {
        updateProtection {
            it.copy(
                longestStreakMs = it.bestStreakMs(now),
                slipCount = it.slipCount + 1,
                cleanSinceMs = now
            )
        }
    }

    fun startStreakIfNeeded(now: Long = System.currentTimeMillis()) {
        if (_state.value.protection.cleanSinceMs <= 0L) updateProtection { it.copy(cleanSinceMs = now) }
    }

    fun setWhyNote(note: String) {
        updateProtection { it.copy(whyNote = note.take(600)) }
    }

    /** Changing the filter while protected is only possible when esc controls DNS itself. */
    fun setDnsFilter(filter: DnsFilter): Boolean {
        val p = _state.value.protection
        if (p.active && !LockdownController.isDeviceOwner(appContext)) return false
        updateProtection { it.copy(dnsFilter = filter) }
        if (p.active) syncLockdown()
        return true
    }

    /** Words can be added any time; removing them needs protection to be off. */
    fun setCustomWords(words: Set<String>): Boolean {
        val p = _state.value.protection
        val clean = words.map { it.trim().lowercase() }.filter { it.length >= 3 }.toSet()
        if (p.active && !clean.containsAll(p.customWords)) return false
        updateProtection { it.copy(customWords = clean) }
        return true
    }

    fun recordUrgeResisted() {
        updateTodayStat { it.copy(urgesResisted = it.urgesResisted + 1) }
    }

    fun recordContentBlocked() {
        updateTodayStat { it.copy(contentBlockedCount = it.contentBlockedCount + 1) }
    }

    // --- Preferences ---

    fun setOnboardingDone() {
        storage.setOnboardingDone(true)
        _state.update { it.copy(onboardingDone = true) }
    }

    fun setThemePreference(pref: ThemePreference) {
        storage.setThemePreference(pref)
        _state.update { it.copy(themePreference = pref) }
    }

    fun setPinGraceMinutes(minutes: Int) {
        storage.setPinGraceMinutes(minutes)
        _state.update { it.copy(pinGraceMinutes = minutes) }
    }

    fun setShowSystemApps(show: Boolean) {
        storage.setShowSystemApps(show)
        _state.update { it.copy(showSystemApps = show) }
    }

    fun setAntiTamperEnabled(enabled: Boolean): Boolean {
        if (!enabled && (isStrictLockCurrentlyEnforced() || isProtectionActive())) return false
        storage.setAntiTamperEnabled(enabled)
        _state.update { it.copy(antiTamperEnabled = enabled) }
        return true
    }

    /** Called right before esc launches a system settings screen on purpose. */
    fun beginSystemSettingsVisit(durationMs: Long = 90_000L) {
        val until = System.currentTimeMillis() + durationMs
        skipNextPinGateUntilMs = until
        tamperGraceUntilMs = until
    }

    fun isAntiTamperActiveNow(now: Long = System.currentTimeMillis()): Boolean {
        if (isStrictLockCurrentlyEnforced() || isProtectionActive()) return true
        return _state.value.antiTamperEnabled && now > tamperGraceUntilMs
    }

    fun isStrictLockCurrentlyEnforced(
        nowEpochMs: Long = System.currentTimeMillis(),
        nowLocal: LocalDateTime = LocalDateTime.now()
    ): Boolean {
        val s = _state.value
        return LockPolicyEngine.isStrictLockCurrentlyEnforced(nowEpochMs, nowLocal, s.activeSession, s.schedules)
    }

    fun isPackageStrictLockedNow(packageName: String): Boolean {
        val s = _state.value
        return LockPolicyEngine.isPackageStrictLockedNow(
            packageName = packageName,
            nowEpochMs = System.currentTimeMillis(),
            localDateTime = LocalDateTime.now(),
            activeSession = s.activeSession,
            schedules = s.schedules,
            appLockRules = s.appLockRules
        )
    }

    /** True when there is anything that could block an app right now or soon. */
    fun hasAnyEnforcement(): Boolean {
        val s = _state.value
        if (s.protection.active) return true
        if (!s.isProtectionEnabled) return false
        return s.appLockRules.isNotEmpty() || s.activeSession != null || s.schedules.any { it.enabled }
    }

    // --- Focus sessions ---

    fun startFocusSession(
        durationMinutes: Int,
        strictness: StrictnessMode,
        targetPackages: Set<String>,
        applyToAllLockedApps: Boolean,
        label: String = "Focus session"
    ): FocusSession {
        val now = System.currentTimeMillis()
        val durationMs = durationMinutes.coerceIn(1, 720) * 60_000L
        val session = FocusSession(
            id = UUID.randomUUID().toString(),
            label = label,
            startEpochMs = now,
            endEpochMs = now + durationMs,
            strictness = strictness,
            targetPackages = targetPackages,
            applyToAllLockedApps = applyToAllLockedApps
        )
        clockOffsetMs = now - SystemClock.elapsedRealtime()
        storage.saveActiveSession(session)
        clearAllTemporaryUnlocks()
        _state.update { it.copy(activeSession = session) }
        return session
    }

    fun checkAndCompleteExpiredSession(nowEpochMs: Long = System.currentTimeMillis()) {
        val active = _state.value.activeSession ?: return
        if (nowEpochMs >= active.endEpochMs) {
            val completedMins = (active.totalDurationMs / 60_000L).toInt().coerceAtLeast(1)
            storage.saveActiveSession(null)
            val newTotal = _state.value.totalSessionsCompleted + 1
            storage.setTotalSessionsCompleted(newTotal)
            _state.update { it.copy(activeSession = null, totalSessionsCompleted = newTotal) }
            recordFocusMinutesCompleted(completedMins)
        }
    }

    fun cancelActiveSessionEarly(): Boolean {
        val active = _state.value.activeSession ?: return true
        val now = System.currentTimeMillis()
        if (active.strictness == StrictnessMode.STRICT && active.isActive(now)) return false
        val elapsedMins = ((now - active.startEpochMs) / 60_000L).toInt()
        if (elapsedMins >= 1) recordFocusMinutesCompleted(elapsedMins)
        storage.saveActiveSession(null)
        _state.update { it.copy(activeSession = null) }
        return true
    }

    /**
     * Wall clock was changed by hand. Shift the active session by the same amount so moving the
     * clock forward can't end a session early.
     */
    fun onWallClockChanged() {
        val newOffset = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val delta = newOffset - clockOffsetMs
        clockOffsetMs = newOffset
        if (kotlin.math.abs(delta) < 2_000L) return
        // Moving the clock must not shorten the 7-day exit wait or inflate the streak.
        val p = _state.value.protection
        if (p.exitPending || p.cleanSinceMs > 0L) {
            updateProtection {
                it.copy(
                    exitRequestedAtMs = if (it.exitPending) it.exitRequestedAtMs + delta else 0L,
                    cleanSinceMs = if (it.cleanSinceMs > 0L) it.cleanSinceMs + delta else 0L
                )
            }
        }
        val active = _state.value.activeSession ?: return
        val shifted = active.copy(
            startEpochMs = active.startEpochMs + delta,
            endEpochMs = active.endEpochMs + delta
        )
        storage.saveActiveSession(shifted)
        _state.update { it.copy(activeSession = shifted) }
    }

    // --- App lock rules ---

    fun toggleAppLock(packageName: String, defaultMode: StrictnessMode = StrictnessMode.PIN): Boolean {
        val updated = _state.value.appLockRules.toMutableMap()
        if (updated.containsKey(packageName)) {
            if (isPackageStrictLockedNow(packageName)) return false
            updated.remove(packageName)
        } else {
            val safeMode = if (defaultMode == StrictnessMode.STRICT) StrictnessMode.FRICTION else defaultMode
            updated[packageName] = AppLockRule(packageName, safeMode)
        }
        clearPackageUnlock(packageName)
        storage.saveAppLockRules(updated)
        _state.update { it.copy(appLockRules = updated) }
        return true
    }

    fun setAppLockStrictness(packageName: String, mode: StrictnessMode): Boolean {
        val safeMode = if (mode == StrictnessMode.STRICT) StrictnessMode.FRICTION else mode
        val current = _state.value.appLockRules
        if (!current.containsKey(packageName)) return false
        val updated = current.toMutableMap()
        updated[packageName] = AppLockRule(packageName, safeMode)
        clearPackageUnlock(packageName)
        storage.saveAppLockRules(updated)
        _state.update { it.copy(appLockRules = updated) }
        return true
    }

    // --- Schedules ---

    fun isScheduleLockedNow(schedule: BlockSchedule): Boolean =
        schedule.enabled &&
            schedule.strictness == StrictnessMode.STRICT &&
            LockPolicyEngine.isScheduleActiveAt(schedule, LocalDateTime.now())

    fun upsertSchedule(schedule: BlockSchedule): Boolean {
        val existing = _state.value.schedules.firstOrNull { it.id == schedule.id }
        if (existing != null && isScheduleLockedNow(existing)) return false
        val clean = if (schedule.applyToAllLockedApps) schedule.copy(targetPackages = emptySet()) else schedule
        val updated = _state.value.schedules.toMutableList()
        val idx = updated.indexOfFirst { it.id == clean.id }
        if (idx >= 0) updated[idx] = clean else updated.add(clean)
        storage.saveSchedules(updated)
        _state.update { it.copy(schedules = updated) }
        return true
    }

    fun toggleScheduleEnabled(scheduleId: String, enabled: Boolean): Boolean {
        val schedule = _state.value.schedules.firstOrNull { it.id == scheduleId } ?: return false
        if (!enabled && isScheduleLockedNow(schedule)) return false
        val updated = _state.value.schedules.map { if (it.id == scheduleId) it.copy(enabled = enabled) else it }
        storage.saveSchedules(updated)
        _state.update { it.copy(schedules = updated) }
        return true
    }

    fun deleteSchedule(scheduleId: String): Boolean {
        val schedule = _state.value.schedules.firstOrNull { it.id == scheduleId } ?: return false
        if (isScheduleLockedNow(schedule)) return false
        val updated = _state.value.schedules.filterNot { it.id == scheduleId }
        storage.saveSchedules(updated)
        _state.update { it.copy(schedules = updated) }
        return true
    }

    // --- Runtime evaluation ---

    fun evaluatePackage(
        packageName: String,
        nowEpochMs: Long = System.currentTimeMillis(),
        nowLocal: LocalDateTime = LocalDateTime.now()
    ): BlockDecision? {
        val s = _state.value
        return LockPolicyEngine.evaluatePackage(
            packageName = packageName,
            nowEpochMs = nowEpochMs,
            localDateTime = nowLocal,
            activeSession = s.activeSession,
            schedules = s.schedules,
            appLockRules = s.appLockRules,
            frictionUnlockUntilMs = frictionUnlocksUntilMs,
            currentlyPinUnlockedPackage = currentlyPinUnlockedPackage,
            lastPinUnlockMs = lastPinUnlockMs,
            pinGraceMinutes = s.pinGraceMinutes,
            isProtectionEnabled = s.isProtectionEnabled
        )
    }

    fun grantPinUnlock(packageName: String, nowEpochMs: Long = System.currentTimeMillis()) {
        currentlyPinUnlockedPackage = packageName
        lastPinUnlockMs[packageName] = nowEpochMs
    }

    fun grantFrictionUnlock(packageName: String, nowEpochMs: Long = System.currentTimeMillis()) {
        frictionUnlocksUntilMs[packageName] = nowEpochMs + LockPolicyEngine.FRICTION_UNLOCK_DURATION_MS
        recordFrictionUnlock()
    }

    fun frictionUnlockRemainingMs(packageName: String, now: Long = System.currentTimeMillis()): Long =
        ((frictionUnlocksUntilMs[packageName] ?: 0L) - now).coerceAtLeast(0L)

    /** The PIN-unlocked app left the screen: it locks again (grace period still applies). */
    fun clearCurrentPinUnlock() {
        currentlyPinUnlockedPackage = null
    }

    fun onDeviceScreenOff() {
        currentlyPinUnlockedPackage = null
        lastPinUnlockMs.clear()
    }

    private fun clearPackageUnlock(packageName: String) {
        if (currentlyPinUnlockedPackage == packageName) currentlyPinUnlockedPackage = null
        lastPinUnlockMs.remove(packageName)
        frictionUnlocksUntilMs.remove(packageName)
    }

    private fun clearAllTemporaryUnlocks() {
        currentlyPinUnlockedPackage = null
        lastPinUnlockMs.clear()
        frictionUnlocksUntilMs.clear()
    }

    // --- Stats ---

    fun recordBlockedAttempt(isSplitScreenAttempt: Boolean = false) {
        updateTodayStat { stat ->
            stat.copy(
                blockedCount = stat.blockedCount + 1,
                splitScreenBlockedCount = stat.splitScreenBlockedCount + if (isSplitScreenAttempt) 1 else 0
            )
        }
    }

    fun recordWalkAway() {
        updateTodayStat { it.copy(walkAwayCount = it.walkAwayCount + 1) }
    }

    private fun recordFrictionUnlock() {
        updateTodayStat { it.copy(frictionUnlockCount = it.frictionUnlockCount + 1) }
    }

    private fun recordFocusMinutesCompleted(minutes: Int) {
        updateTodayStat { it.copy(focusMinutesCompleted = it.focusMinutesCompleted + minutes) }
    }

    private fun updateTodayStat(transform: (DailyStat) -> DailyStat) {
        val today = LocalDate.now().toString()
        val currentMap = _state.value.dailyStats.toMutableMap()
        val existing = currentMap[today] ?: DailyStat(dateIso = today)
        currentMap[today] = transform(existing)
        storage.saveDailyStats(currentMap)
        _state.update { it.copy(dailyStats = currentMap) }
    }

    companion object {
        private const val FREE_ATTEMPTS = 5

        @Volatile
        private var instance: EscRepository? = null

        fun getInstance(context: Context): EscRepository {
            return instance ?: synchronized(this) {
                instance ?: EscRepository(context.applicationContext).also { instance = it }
            }
        }
    }
}
