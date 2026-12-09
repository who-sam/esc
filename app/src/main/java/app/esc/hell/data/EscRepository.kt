package app.esc.hell.data

import android.content.Context
import android.os.SystemClock
import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.model.DailyStat
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.EscUiState
import app.esc.hell.model.PinLockout
import app.esc.hell.model.ProtectionState
import app.esc.hell.model.ThemePreference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate

/** Result of checking the friend code. */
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

    private val _codeLockout = MutableStateFlow(
        PinLockout(storage.getCodeFailedAttempts(), storage.getCodeLockedUntil())
    )
    val codeLockout: StateFlow<PinLockout> = _codeLockout.asStateFlow()

    /** esc itself opened a system screen (share sheet / settings); don't re-ask for the phone unlock on return. */
    @Volatile
    var skipNextUnlockUntilMs: Long = 0L

    /** wall-clock minus elapsed-realtime; used to detect manual clock changes. */
    @Volatile
    private var clockOffsetMs: Long = System.currentTimeMillis() - SystemClock.elapsedRealtime()

    private fun loadInitialState(): EscUiState = EscUiState(
        dailyStats = storage.loadDailyStats(),
        themePreference = storage.getThemePreference(),
        onboardingDone = storage.isOnboardingDone(),
        requireDeviceUnlock = storage.requireDeviceUnlock(),
        protection = storage.loadProtection()
    )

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

    private fun updateProtection(transform: (ProtectionState) -> ProtectionState) {
        val next = transform(_state.value.protection)
        storage.saveProtection(next)
        _state.update { it.copy(protection = next) }
    }

    /** Turns protection on. [friendCode] has already been handed to the friend; only its hash is kept. */
    fun activateProtection(friendCode: String, now: Long = System.currentTimeMillis()): Boolean {
        val code = SecurityUtils.normalizeFriendCode(friendCode)
        if (code.length != SecurityUtils.FRIEND_CODE_LENGTH) return false
        storage.setFriendCodeHash(SecurityUtils.hashSecret(code))
        storage.setPendingFriendCode(null)
        // A lockout left over from an earlier protection period must not block the new code.
        storage.setCodeLockout(0, 0L)
        _codeLockout.value = PinLockout()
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

    /** The code for protection setup: the same one until protection is on or setup is cancelled. */
    fun pendingFriendCode(): String =
        storage.getPendingFriendCode()?.takeIf { SecurityUtils.normalizeFriendCode(it).length == SecurityUtils.FRIEND_CODE_LENGTH }
            ?: SecurityUtils.generateFriendCode().also { storage.setPendingFriendCode(it) }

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

    /** Drops a finished 7-day wait whose off window went unused (see [ProtectionState.EXIT_WINDOW_MS]). */
    fun expireStaleExit(now: Long = System.currentTimeMillis()) {
        if (_state.value.protection.isExitExpired(now)) cancelFallbackExit()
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
        if (p.active) LockdownController.apply(appContext, p.dnsFilter, p.blockAllBrowsers) else LockdownController.release(appContext)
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

    /** Closing Chrome too can be switched on any time; switching it off needs protection to be off. */
    fun setBlockAllBrowsers(on: Boolean): Boolean {
        val p = _state.value.protection
        if (p.blockAllBrowsers == on) return true
        if (p.active && !on) return false
        updateProtection { it.copy(blockAllBrowsers = on) }
        if (p.active) syncLockdown()
        return true
    }

    /** Closing the app stores can be switched on any time; switching it off needs protection to be off. */
    fun setBlockAppStores(on: Boolean): Boolean {
        val p = _state.value.protection
        if (p.blockAppStores == on) return true
        if (p.active && !on) return false
        updateProtection { it.copy(blockAppStores = on) }
        return true
    }

    /** Closing social media can be switched on any time; switching it off needs protection to be off. */
    fun setBlockSocialMedia(on: Boolean): Boolean {
        val p = _state.value.protection
        if (p.blockSocialMedia == on) return true
        if (p.active && !on) return false
        updateProtection { it.copy(blockSocialMedia = on) }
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

    /** A Settings page, safe-mode prompt or other browser was stopped while protection was on. */
    fun recordTamperBlocked() {
        updateTodayStat { it.copy(tamperBlockedCount = it.tamperBlockedCount + 1) }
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

    fun setRequireDeviceUnlock(required: Boolean) {
        storage.setRequireDeviceUnlock(required)
        _state.update { it.copy(requireDeviceUnlock = required) }
    }

    /** Called right before esc launches a system settings screen on purpose. */
    fun beginSystemSettingsVisit(durationMs: Long = 90_000L) {
        skipNextUnlockUntilMs = System.currentTimeMillis() + durationMs
    }

    /**
     * Wall clock was changed by hand. Shift the exit timer and streak by the same amount so moving
     * the clock can't shorten the 7-day wait or inflate the streak.
     */
    fun onWallClockChanged() {
        val newOffset = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val delta = newOffset - clockOffsetMs
        clockOffsetMs = newOffset
        if (kotlin.math.abs(delta) < 2_000L) return
        // A code timeout can't be skipped by moving the clock forward either.
        val lock = _codeLockout.value
        if (lock.lockedUntilEpochMs > 0L) {
            val shifted = lock.copy(lockedUntilEpochMs = lock.lockedUntilEpochMs + delta)
            storage.setCodeLockout(shifted.failedAttempts, shifted.lockedUntilEpochMs)
            _codeLockout.value = shifted
        }
        val p = _state.value.protection
        if (p.exitPending || p.cleanSinceMs > 0L) {
            updateProtection {
                it.copy(
                    exitRequestedAtMs = if (it.exitPending) it.exitRequestedAtMs + delta else 0L,
                    cleanSinceMs = if (it.cleanSinceMs > 0L) it.cleanSinceMs + delta else 0L
                )
            }
        }
    }

    // --- Stats ---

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
