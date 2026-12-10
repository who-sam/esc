package app.esc.hell.data

import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.model.PinLockout
import app.esc.hell.model.ProtectionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * The friend code, one-time codes and the loose window (D4/D5). Implemented by [EscRepository].
 *
 * Codes are hashed with PBKDF2 (slow on purpose). Use the `suspend` functions from the UI; the
 * plain [checkFriendCode] / [replaceFriendCode] must not run on the main thread. Every check
 * shares one brute-force throttle, [codeLockout], persisted with `commit()`.
 */
interface EscFriendCodes {
    /** The repository's wall clock. */
    fun nowMs(): Long

    /** The shared throttle: [PinLockout.remainingMs] > 0 means "wait before trying again". */
    val codeLockout: StateFlow<PinLockout>

    /** Checks the friend code on the caller's thread. Prefer [checkFriendCodeAsync]. */
    fun checkFriendCode(input: String, now: Long = nowMs()): PinCheck

    /** Checks the friend code on [Dispatchers.Default]. */
    suspend fun checkFriendCodeAsync(input: String): PinCheck

    /**
     * Replaces the friend code (caller verified the current one). Ends a running 7-day wait.
     * Hashes on the caller's thread: prefer [replaceFriendCodeAsync].
     */
    fun replaceFriendCode(newCode: String): Boolean

    suspend fun replaceFriendCodeAsync(newCode: String): Boolean

    /**
     * Makes [count] (1..20) fresh one-time codes, replacing unused ones, and returns them formatted
     * like `ABCDE-FGHJK` to show once. Only salted hashes are stored. Allowed while protection is off
     * (setup), or when [authorized] (the friend code was just verified); otherwise returns an empty
     * list. A one-time code can never mint new ones.
     */
    suspend fun generateOneTimeCodes(count: Int = 10, authorized: Boolean = false): List<String>

    /** Burns a matching one-time code and opens the loose window for [ProtectionState.LOOSE_WINDOW_MS]. */
    suspend fun redeemOneTimeCode(input: String): PinCheck

    /**
     * "Approve a loosening change": takes the friend code or a one-time code (told apart by
     * length). Both open the loose window; only a one-time code is burned.
     */
    suspend fun unlockLoosening(input: String): PinCheck

    /** Opens the loose window. Call only right after verifying the friend code. */
    fun openLooseWindow(now: Long = nowMs())

    /** Ends the loose window early (the user is done). */
    fun closeLooseWindow()

    fun hasLooseWindow(now: Long = nowMs()): Boolean

    /** D4: installing an update from a file is allowed (protection off, or loose window open). */
    fun isUpdateAllowed(now: Long = nowMs()): Boolean
}

internal class FriendCodesImpl(private val store: StateStore, private val clock: EscClock) : EscFriendCodes {
    private val storage get() = store.storage

    private val lockout = MutableStateFlow(PinLockout(storage.getCodeFailedAttempts(), storage.getCodeLockedUntil()))
    override val codeLockout: StateFlow<PinLockout> = lockout.asStateFlow()

    override fun nowMs(): Long = clock.nowMs()

    override fun checkFriendCode(input: String, now: Long): PinCheck {
        lockedOut(now)?.let { return it }
        val ok = SecurityUtils.verifySecret(SecurityUtils.normalizeFriendCode(input), storage.getFriendCodeHash())
        return throttle(ok, now)
    }

    override suspend fun checkFriendCodeAsync(input: String): PinCheck =
        withContext(Dispatchers.Default) { checkFriendCode(input, nowMs()) }

    override fun replaceFriendCode(newCode: String): Boolean {
        if (!SecurityUtils.looksLikeFriendCode(newCode)) return false
        val hash = SecurityUtils.hashSecret(SecurityUtils.normalizeFriendCode(newCode))
        synchronized(store.lock) {
            storage.setFriendCodeHash(hash)
            store.updateProtection { it.copy(hasFriendCode = true, exitRequestedAtMs = 0L, exitRequestedMonoMs = -1L) }
        }
        return true
    }

    override suspend fun replaceFriendCodeAsync(newCode: String): Boolean =
        withContext(Dispatchers.Default) { replaceFriendCode(newCode) }

    override suspend fun generateOneTimeCodes(count: Int, authorized: Boolean): List<String> {
        if (store.value.protection.active && !authorized) return emptyList()
        return withContext(Dispatchers.Default) {
            val codes = List(count.coerceIn(1, 20)) { SecurityUtils.generateOneTimeCode() }
            val hashes = codes.map { SecurityUtils.hashSecret(SecurityUtils.normalizeFriendCode(it)) }
            synchronized(store.lock) {
                storage.setOneTimeCodeHashes(hashes)
                store.mutate { it.copy(protection = it.protection.copy(oneTimeCodesLeft = hashes.size)) }
            }
            codes
        }
    }

    override suspend fun redeemOneTimeCode(input: String): PinCheck = withContext(Dispatchers.Default) {
        val now = nowMs()
        lockedOut(now)?.let { return@withContext it }
        val code = SecurityUtils.normalizeFriendCode(input)
        val match = if (code.length == SecurityUtils.ONE_TIME_CODE_LENGTH) {
            storage.getOneTimeCodeHashes().firstOrNull { SecurityUtils.verifySecret(code, it) }
        } else null
        if (match != null) {
            synchronized(store.lock) {
                val left = storage.getOneTimeCodeHashes() - match
                storage.setOneTimeCodeHashes(left)
                store.updateProtection {
                    it.copy(oneTimeCodesLeft = left.size, looseWindowUntilMs = now + ProtectionState.LOOSE_WINDOW_MS)
                }
            }
        }
        throttle(match != null, now)
    }

    override suspend fun unlockLoosening(input: String): PinCheck {
        if (!SecurityUtils.looksLikeFriendCode(input)) return redeemOneTimeCode(input)
        val result = checkFriendCodeAsync(input)
        if (result == PinCheck.Ok) openLooseWindow(nowMs())
        return result
    }

    override fun openLooseWindow(now: Long) =
        store.updateProtection { it.copy(looseWindowUntilMs = now + ProtectionState.LOOSE_WINDOW_MS) }

    override fun closeLooseWindow() = store.updateProtection { it.copy(looseWindowUntilMs = 0L) }

    override fun hasLooseWindow(now: Long): Boolean = store.value.protection.hasLooseWindow(now)

    override fun isUpdateAllowed(now: Long): Boolean = store.value.protection.isUpdateAllowed(now)

    /** A new protection period starts with a clean slate. */
    fun resetLockout() = synchronized(store.lock) {
        storage.setCodeLockout(0, 0L)
        lockout.value = PinLockout()
    }

    /** The wall clock jumped: a lockout can't be skipped by moving it forward. */
    fun shiftLockout(delta: Long) = synchronized(store.lock) {
        val current = lockout.value
        if (current.lockedUntilEpochMs > 0L) {
            val shifted = current.copy(lockedUntilEpochMs = current.lockedUntilEpochMs + delta)
            storage.setCodeLockout(shifted.failedAttempts, shifted.lockedUntilEpochMs)
            lockout.value = shifted
        }
    }

    private fun lockedOut(now: Long): PinCheck.LockedOut? {
        val remaining = lockout.value.remainingMs(now)
        return if (remaining > 0) PinCheck.LockedOut(remaining) else null
    }

    /** [FREE_ATTEMPTS] tries, then 30 s doubling up to 15 minutes. */
    private fun throttle(ok: Boolean, now: Long): PinCheck = synchronized(store.lock) {
        if (ok) {
            if (lockout.value != PinLockout()) resetLockout()
            return PinCheck.Ok
        }
        val fails = lockout.value.failedAttempts + 1
        if (fails >= FREE_ATTEMPTS) {
            val step = (fails - FREE_ATTEMPTS).coerceAtMost(5)
            val lockMs = (30_000L shl step).coerceAtMost(15 * 60_000L)
            storage.setCodeLockout(fails, now + lockMs)
            lockout.value = PinLockout(fails, now + lockMs)
            PinCheck.LockedOut(lockMs)
        } else {
            storage.setCodeLockout(fails, 0L)
            lockout.value = PinLockout(fails, 0L)
            PinCheck.Wrong(FREE_ATTEMPTS - fails)
        }
    }

    private companion object {
        const val FREE_ATTEMPTS = 5
    }
}
