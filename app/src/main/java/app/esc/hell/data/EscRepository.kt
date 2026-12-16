package app.esc.hell.data

import android.content.Context
import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.domain.SocialMedia
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ExtraLock
import app.esc.hell.model.FriendChannel
import app.esc.hell.model.LooseningChange
import app.esc.hell.model.LooseningRequest
import app.esc.hell.model.ProtectionState
import app.esc.hell.model.ReminderPrefs
import app.esc.hell.model.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * The single source of truth. Every mutation is serialized on one lock, persisted, then published
 * through [state]. Safe to call from any thread; functions marked `suspend` move PBKDF2 work off the
 * caller's thread, and the plain versions of them must not be called on the main thread.
 *
 * Policy rules live here, not in the UI:
 * - Tightening (adding words, extra locks on, panic) is always instant.
 * - Loosening while protection is on (D5) needs approval ([ChangeResult.NeedsApproval]): the friend
 *   code, a one-time code ([unlockLoosening]), or a 24-hour request ([requestLoosening]).
 * - The 7-day wait needs 7 days of wall-clock *and* phone-on time (D6, see [tickMonotonic]).
 * - Starting protection needs a secure screen lock (D2, see [activationBlocker]).
 */
class EscRepository private constructor(
    private val store: StateStore,
    private val clock: EscClock,
    private val platform: ProtectionPlatform,
    private val log: ActivityLogImpl,
    private val codes: FriendCodesImpl
) : EscActivityLog by log, EscFriendCodes by codes {

    /** For tests and previews: real storage, a chosen clock and platform. */
    internal constructor(storage: EscStorage, clock: EscClock, platform: ProtectionPlatform) :
        this(StateStore(storage), clock, platform)

    private constructor(store: StateStore, clock: EscClock, platform: ProtectionPlatform) :
        this(store, clock, platform, ActivityLogImpl(store, clock), FriendCodesImpl(store, clock))

    private val storage: EscStorage get() = store.storage
    private val lock: Any get() = store.lock
    private val _state get() = store.flow

    /** Everything the UI shows. */
    val state: StateFlow<EscUiState> = store.flow.asStateFlow()

    /** Screenshot tests only: shows [s] without saving it, for screens that read [state] themselves. */
    internal fun showStateForTest(s: EscUiState) = store.mutate { s }

    /** esc itself opened a system screen (share sheet / settings); don't re-ask for the phone unlock on return. */
    @Volatile
    var skipNextUnlockUntilMs: Long = 0L

    /**
     * esc itself opened its own notification settings: the guard lets that page stay open until
     * then. Separate from [skipNextUnlockUntilMs], which any share or settings button sets, so a
     * share sheet can't be used to reach the page that mutes esc's alerts.
     */
    @Volatile
    var ownNotificationPageUntilMs: Long = 0L
        private set

    /** Wall clock minus elapsed realtime; a jump means the clock was moved by hand. */
    @Volatile
    private var clockOffsetMs: Long = clock.nowMs() - clock.elapsedRealtimeMs()

    private var mono: EscStorage.MonotonicPoint = storage.loadMonotonic()

    init {
        // The clock may have been moved while esc's process was dead (no TIME_CHANGED reached it).
        // In the same boot, wall clock minus elapsed time stays put unless the clock moved, so
        // compare with the offset the last process saved and shift the timers by the difference.
        val saved = mono.clockOffsetMs
        val boot = clock.bootCount()
        if (saved != EscStorage.MonotonicPoint.NO_OFFSET && boot >= 0 && boot == mono.bootCount &&
            clock.elapsedRealtimeMs() >= mono.lastElapsedMs
        ) {
            clockOffsetMs = saved
            onWallClockChanged()
        }
        tickMonotonic()
    }

    /** The repository's wall clock (injected; the system clock in the app). */
    override fun nowMs(): Long = clock.nowMs()

    private fun now(): Long = nowMs()

    private inline fun mutate(block: (EscUiState) -> EscUiState) = store.mutate(block)

    private fun updateProtection(transform: (ProtectionState) -> ProtectionState) = store.updateProtection(transform)

    // =============================================================================================
    // Protection on / off
    // =============================================================================================

    fun isProtectionActive(): Boolean = _state.value.protection.active

    /** Why protection can't start right now, or null when it can. Checks [friendCode] when given. */
    fun activationBlocker(friendCode: String? = null): ActivationBlocker? = when {
        friendCode != null && !SecurityUtils.looksLikeFriendCode(friendCode) -> ActivationBlocker.INVALID_CODE
        REQUIRE_SECURE_LOCK && !platform.isDeviceSecure() -> ActivationBlocker.NO_SCREEN_LOCK
        else -> null
    }

    /**
     * Turns protection on. [friendCode] has already been handed to the friend; only its hash is
     * kept. Returns false when [activationBlocker] says no. Hashes on the caller's thread: prefer
     * [startProtection].
     */
    fun activateProtection(friendCode: String, now: Long = now()): Boolean {
        if (activationBlocker(friendCode) != null) return false
        val hash = SecurityUtils.hashSecret(SecurityUtils.normalizeFriendCode(friendCode))
        synchronized(lock) {
            storage.setFriendCodeHash(hash)
            storage.setPendingFriendCode(null)
            // A lockout left over from an earlier protection period must not block the new code.
            codes.resetLockout()
            // The guard was set up just now; silence before this moment isn't a gap.
            log.resetHeartbeat(now)
            updateProtection {
                it.copy(
                    active = true,
                    activatedAtMs = now,
                    hasFriendCode = true,
                    exitRequestedAtMs = 0L,
                    exitRequestedMonoMs = -1L,
                    looseWindowUntilMs = 0L,
                    pendingLoosening = emptyList(),
                    cleanSinceMs = if (it.cleanSinceMs > 0L) it.cleanSinceMs else now
                )
            }
            log.ensureTracking(now)
        }
        syncLockdown()
        return true
    }

    /** [activateProtection] off the main thread. Returns null on success, else why it didn't start. */
    suspend fun startProtection(friendCode: String): ActivationBlocker? = withContext(Dispatchers.Default) {
        activationBlocker(friendCode) ?: if (activateProtection(friendCode)) null else activationBlocker(friendCode)
    }

    /** The code for protection setup: the same one until protection is on or setup is cancelled. */
    fun pendingFriendCode(): String =
        storage.getPendingFriendCode()?.takeIf { SecurityUtils.looksLikeFriendCode(it) }
            ?: SecurityUtils.generateFriendCode().also { storage.setPendingFriendCode(it) }

    /** Forgets the setup code (setup was cancelled). The next [pendingFriendCode] is a new one. */
    fun discardPendingFriendCode() = storage.setPendingFriendCode(null)

    /** Turns protection off: only after the friend code was verified or the 7-day wait is over. */
    fun deactivateProtection(codeVerified: Boolean): Boolean {
        tickMonotonic()
        val p = _state.value.protection
        if (!p.active) return true
        if (!codeVerified && !p.isExitReady(now())) return false
        synchronized(lock) {
            storage.setFriendCodeHash(null)
            storage.setOneTimeCodeHashes(emptyList())
            updateProtection {
                it.copy(
                    active = false,
                    hasFriendCode = false,
                    exitRequestedAtMs = 0L,
                    exitRequestedMonoMs = -1L,
                    oneTimeCodesLeft = 0,
                    looseWindowUntilMs = 0L,
                    pendingLoosening = emptyList()
                )
            }
        }
        platform.releaseLockdown()
        return true
    }

    /**
     * Tells esc lock the current state (boot, service start, changes): it keeps whether protection
     * is on for its deactivation answer and, as device owner, applies or lifts full lockdown.
     */
    fun syncLockdown() {
        val p = _state.value.protection
        if (p.active) platform.applyLockdown(p) else platform.releaseLockdown()
    }

    // =============================================================================================
    // 7-day wait
    // =============================================================================================

    fun requestFallbackExit(now: Long = now()) {
        tickMonotonic(now)
        val p = _state.value.protection
        if (!p.active || p.exitPending) return
        updateProtection { it.copy(exitRequestedAtMs = now, exitRequestedMonoMs = it.monotonicNowMs(now) ?: -1L) }
    }

    /** Drops a finished 7-day wait whose off window went unused (see [ProtectionState.EXIT_WINDOW_MS]). */
    fun expireStaleExit(now: Long = now()) {
        if (_state.value.protection.isExitExpired(now)) cancelFallbackExit()
    }

    fun cancelFallbackExit() = updateProtection { it.copy(exitRequestedAtMs = 0L, exitRequestedMonoMs = -1L) }

    // =============================================================================================
    // Loosening (D5) and tightening
    // =============================================================================================

    /** Switches the family DNS provider. A loosening change while protection is on. */
    fun changeDnsFilter(filter: DnsFilter, authorized: Boolean = false): ChangeResult {
        val p = _state.value.protection
        if (p.dnsFilter == filter) return ChangeResult.Applied
        if (p.active && !platform.isDeviceOwner()) return ChangeResult.Unavailable(DNS_NEEDS_OWNER)
        if (p.active && !authorized && !p.isLooseningAllowed(now())) return ChangeResult.NeedsApproval
        updateProtection { it.copy(dnsFilter = filter) }
        if (p.active) syncLockdown()
        return ChangeResult.Applied
    }

    /** Sets the blocked words (trimmed, lowercased, at least 3 letters). Removing any is loosening. */
    fun changeCustomWords(words: Set<String>, authorized: Boolean = false): ChangeResult {
        val p = _state.value.protection
        val clean = cleanWords(words)
        if (p.active && !authorized && !clean.containsAll(p.customWords) && !p.isLooseningAllowed(now())) {
            return ChangeResult.NeedsApproval
        }
        updateProtection { it.copy(customWords = clean) }
        return ChangeResult.Applied
    }

    /** Turns an extra lock on (always instant) or off (loosening while protection is on). */
    fun changeExtraLock(lock: ExtraLock, on: Boolean, authorized: Boolean = false): ChangeResult {
        val p = _state.value.protection
        if (p.isLockOn(lock) == on) return ChangeResult.Applied
        if (!on && p.active && !authorized && !p.isLooseningAllowed(now())) return ChangeResult.NeedsApproval
        updateProtection { it.withLock(lock, on) }
        if (p.active && lock == ExtraLock.ALL_BROWSERS) syncLockdown()
        return ChangeResult.Applied
    }

    /**
     * Sets which social platforms stay open while the social media lock is on. Closing more is
     * always instant; keeping one more open is loosening while protection and the lock are on.
     * Unknown ids are dropped.
     */
    fun changeSocialKeptOpen(keptOpen: Set<String>, authorized: Boolean = false): ChangeResult {
        val p = _state.value.protection
        val clean = keptOpen.filter { it in SocialMedia.IDS }.toSet()
        if (clean == p.socialKeptOpen) return ChangeResult.Applied
        val loosens = !p.socialKeptOpen.containsAll(clean)
        if (loosens && p.active && p.blockSocialMedia && !authorized && !p.isLooseningAllowed(now())) return ChangeResult.NeedsApproval
        updateProtection { it.copy(socialKeptOpen = clean) }
        return ChangeResult.Applied
    }

    /**
     * Queues a loosening change that applies by itself after 24 hours of wall-clock and phone-on
     * time. With protection off (or an open loose window) it applies at once. A request for the
     * same thing replaces the earlier one without resetting its timer.
     */
    fun requestLoosening(change: LooseningChange, now: Long = now()): ChangeResult {
        val p = _state.value.protection
        if (p.isLooseningAllowed(now)) return applyLoosening(change, authorized = true)
        if (change is LooseningChange.ChangeDns && !platform.isDeviceOwner()) return ChangeResult.Unavailable(DNS_NEEDS_OWNER)
        tickMonotonic(now)
        var readyAt = now + LooseningRequest.LOOSENING_DELAY_MS
        updateProtection { s ->
            val existing = s.pendingLoosening.firstOrNull { it.change.sameTargetAs(change) }
            val request = LooseningRequest(
                id = existing?.id ?: now,
                change = change,
                requestedAtMs = existing?.requestedAtMs ?: now,
                requestedMonoMs = existing?.requestedMonoMs ?: (s.monotonicNowMs(now) ?: -1L)
            )
            readyAt = request.readyAtMs
            s.copy(pendingLoosening = s.pendingLoosening.filterNot { it.change.sameTargetAs(change) } + request)
        }
        return ChangeResult.Scheduled(readyAt)
    }

    fun cancelLooseningRequest(id: Long) =
        updateProtection { s -> s.copy(pendingLoosening = s.pendingLoosening.filterNot { it.id == id }) }

    /** Applies every request whose delay is over. Returns how many applied. Called by [tickMonotonic]. */
    fun applyDueLooseningRequests(now: Long = now()): Int {
        val p = _state.value.protection
        val due = p.pendingLoosening.filter { it.isDue(now, p.monotonicNowMs(now)) }
        if (due.isEmpty()) return 0
        updateProtection { s -> s.copy(pendingLoosening = s.pendingLoosening.filterNot { r -> due.any { it.id == r.id } }) }
        due.forEach { applyLoosening(it.change, authorized = true) }
        return due.size
    }

    private fun applyLoosening(change: LooseningChange, authorized: Boolean): ChangeResult = when (change) {
        is LooseningChange.ChangeDns -> changeDnsFilter(change.filter, authorized)
        is LooseningChange.ExtraLockOff -> changeExtraLock(change.lock, on = false, authorized = authorized)
        is LooseningChange.KeepSocialOpen -> changeSocialKeptOpen(_state.value.protection.socialKeptOpen + change.platforms, authorized)
        is LooseningChange.RemoveWords ->
            changeCustomWords(_state.value.protection.customWords - cleanWords(change.words), authorized)
    }

    private fun LooseningChange.sameTargetAs(other: LooseningChange): Boolean = when (this) {
        is LooseningChange.ChangeDns -> other is LooseningChange.ChangeDns
        is LooseningChange.ExtraLockOff -> other is LooseningChange.ExtraLockOff && other.lock == lock
        is LooseningChange.KeepSocialOpen -> other is LooseningChange.KeepSocialOpen && other.platforms == platforms
        is LooseningChange.RemoveWords -> other is LooseningChange.RemoveWords && other.words == words
    }

    private fun cleanWords(words: Set<String>): Set<String> =
        words.map { it.trim().lowercase() }.filter { it.length >= 3 }.toSet()

    /**
     * Panic switch: every extra lock counts as on for [durationMs] (one of
     * [ProtectionState.PANIC_DURATIONS_MS]). Only ever extends a running timer; it can't be ended
     * early. Returns false for any other duration.
     */
    fun startPanicLockdown(durationMs: Long, now: Long = now()): Boolean {
        if (durationMs !in ProtectionState.PANIC_DURATIONS_MS) return false
        updateProtection { it.copy(panicUntilMs = maxOf(it.panicUntilMs, now + durationMs)) }
        return true
    }

    // =============================================================================================
    // Clock
    // =============================================================================================

    /**
     * Advances the persisted phone-on counter by the elapsed-realtime delta since the last tick
     * (after a reboot, detected by boot count or a smaller elapsed time, it adds the time since
     * boot). Then applies due loosening requests and drops an expired 7-day wait. Call on watchdog
     * ticks, screen-on and app start; cheap.
     */
    fun tickMonotonic(now: Long = now()) {
        synchronized(lock) {
            val m = mono
            val elapsed = clock.elapsedRealtimeMs()
            val boot = clock.bootCount()
            val sameBoot = (boot < 0 || boot == m.bootCount) && elapsed >= m.lastElapsedMs
            val delta = when {
                m.checkedAtMs <= 0L -> 0L
                sameBoot -> elapsed - m.lastElapsedMs
                else -> elapsed
            }
            val next = EscStorage.MonotonicPoint(m.totalMs + delta, elapsed, boot, now, clockOffsetMs)
            mono = next
            storage.saveMonotonic(next)
            mutate { s -> s.copy(protection = s.protection.copy(monotonicMs = next.totalMs, monotonicCheckedAtMs = now)) }
        }
        applyDueLooseningRequests(now)
        expireStaleExit(now)
    }

    /**
     * The wall clock was changed by hand. Every wall-clock timer shifts by the same amount, so
     * moving the clock can't shorten a wait, a lockout or the panic switch, or inflate the streak.
     */
    fun onWallClockChanged() {
        val newOffset = clock.nowMs() - clock.elapsedRealtimeMs()
        val delta = newOffset - clockOffsetMs
        clockOffsetMs = newOffset
        if (kotlin.math.abs(delta) < 2_000L) return
        fun Long.shifted() = if (this > 0L) this + delta else this
        synchronized(lock) {
            codes.shiftLockout(delta)
            mono = mono.copy(checkedAtMs = mono.checkedAtMs.shifted(), clockOffsetMs = newOffset)
            storage.saveMonotonic(mono)
            log.shiftWallClock(delta)
            updateProtection { p ->
                p.copy(
                    activatedAtMs = p.activatedAtMs.shifted(),
                    exitRequestedAtMs = p.exitRequestedAtMs.shifted(),
                    cleanSinceMs = p.cleanSinceMs.shifted(),
                    panicUntilMs = p.panicUntilMs.shifted(),
                    looseWindowUntilMs = p.looseWindowUntilMs.shifted(),
                    monotonicCheckedAtMs = mono.checkedAtMs,
                    pendingLoosening = p.pendingLoosening.map { it.copy(requestedAtMs = it.requestedAtMs + delta) }
                )
            }
        }
    }

    // =============================================================================================
    // Preferences and personal details
    // =============================================================================================

    fun setWhyNote(note: String) = updateProtection { it.copy(whyNote = note.take(600)) }

    /**
     * The friend's number: digits, spaces, `+ - ( )` only, at most 32 characters. Blank clears it.
     * While protection is on it can only be added, not changed: a new number would dodge the messages.
     */
    fun setFriendPhone(phone: String) = updateProtection {
        val clean = phone.filter { c -> c.isDigit() || c in "+-() " }.trim().take(32)
        if (canChangeFriendPhone(it)) it.copy(friendPhone = clean) else it
    }

    /** How esc sends the friend messages. While protection is on it can only be chosen once. */
    fun setFriendChannel(channel: FriendChannel) = updateProtection {
        if (canChangeFriendChannel(it)) it.copy(friendChannel = channel) else it
    }

    /** The friend has been told about the 7-day wait that started at [exitRequestedAtMs]. */
    fun markWaitNoticeSent(exitRequestedAtMs: Long) = updateProtection {
        if (it.exitRequestedAtMs == exitRequestedAtMs) it.copy(waitNoticeForMs = exitRequestedAtMs) else it
    }

    /** Extra reasons: trimmed, blanks and duplicates dropped, at most 10 of 300 characters each. */
    fun setReasons(reasons: List<String>) = updateProtection {
        it.copy(reasons = reasons.map { r -> r.trim().take(300) }.filter { r -> r.isNotEmpty() }.distinct().take(10))
    }

    /** Saves reminder choices. Scheduling them is the notification layer's job. */
    fun setReminderPrefs(prefs: ReminderPrefs) = mutate { s ->
        val clean = prefs.copy(morningHour = prefs.morningHour.coerceIn(0, 23), eveningHour = prefs.eveningHour.coerceIn(0, 23))
        storage.saveReminders(clean)
        s.copy(reminders = clean)
    }

    /** Records that the [days] milestone was celebrated. Never goes down. */
    fun markMilestoneCelebrated(days: Int) = mutate { s ->
        if (days <= s.lastCelebratedMilestoneDays) return@mutate s
        storage.setLastCelebratedMilestone(days)
        s.copy(lastCelebratedMilestoneDays = days)
    }

    fun setOnboardingDone() = mutate { s ->
        storage.setOnboardingDone(true)
        s.copy(onboardingDone = true)
    }

    fun setIslamicReminders(on: Boolean) = mutate { s ->
        storage.setIslamicReminders(on)
        s.copy(islamicReminders = on)
    }

    fun setThemePreference(pref: ThemePreference) = mutate { s ->
        storage.setThemePreference(pref)
        s.copy(themePreference = pref)
    }

    fun setRequireDeviceUnlock(required: Boolean) = mutate { s ->
        storage.setRequireDeviceUnlock(required)
        s.copy(requireDeviceUnlock = required)
    }

    /** Called right before esc launches a system settings screen on purpose. */
    fun beginSystemSettingsVisit(durationMs: Long = 90_000L) {
        skipNextUnlockUntilMs = now() + durationMs
    }

    /** Called right before esc opens its own notification settings (to switch them on). */
    fun beginOwnNotificationSettingsVisit(durationMs: Long = 90_000L) {
        beginSystemSettingsVisit(durationMs)
        ownNotificationPageUntilMs = now() + durationMs
    }

    companion object {
        fun canChangeFriendPhone(p: ProtectionState): Boolean = !p.active || p.friendPhone.isBlank()
        fun canChangeFriendChannel(p: ProtectionState): Boolean = !p.active || p.friendChannel == null

        /** D2: a secure screen lock is required to start protection. */
        const val REQUIRE_SECURE_LOCK = true

        /** Silence longer than this while protection is on counts as a gap. */
        const val GAP_THRESHOLD_MS = 10L * 60 * 1000

        private const val DNS_NEEDS_OWNER =
            "While protection is on, the DNS filter can only change with full lockdown. Android's Private DNS setting stays locked."

        @Volatile
        private var instance: EscRepository? = null

        fun getInstance(context: Context): EscRepository {
            return instance ?: synchronized(this) {
                instance ?: create(context.applicationContext).also { instance = it }
            }
        }

        private fun create(app: Context): EscRepository = EscRepository(
            storage = EscStorage(app),
            clock = SystemEscClock(app),
            platform = AndroidProtectionPlatform(app)
        )
    }
}
