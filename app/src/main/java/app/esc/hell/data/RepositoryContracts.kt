package app.esc.hell.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import app.esc.hell.core.platform.isDeviceSecure
import app.esc.hell.core.policy.LockdownController
import app.esc.hell.model.ProtectionState

/** Result of checking the friend code or a one-time code. */
sealed interface PinCheck {
    data object Ok : PinCheck
    data class Wrong(val attemptsBeforeLockout: Int) : PinCheck
    data class LockedOut(val remainingMs: Long) : PinCheck
}

/** Result of a change that may weaken protection (D5). */
sealed interface ChangeResult {
    /** Saved and in effect. */
    data object Applied : ChangeResult

    /**
     * Protection is on and this change loosens it. Offer the friend code, a one-time code
     * (`unlockLoosening`), or a 24-hour delayed request (`requestLoosening`).
     */
    data object NeedsApproval : ChangeResult

    /** Queued; it applies by itself at [readyAtMs] (wall clock; phone-on time must also pass). */
    data class Scheduled(val readyAtMs: Long) : ChangeResult

    /** Can't be done right now, for a reason that can be shown as-is. */
    data class Unavailable(val reason: String) : ChangeResult

    val applied: Boolean get() = this == Applied
}

/** Why protection can't start yet (D2). [reason] is user-facing. */
enum class ActivationBlocker(val reason: String) {
    NO_SCREEN_LOCK(
        "Set a screen lock first (PIN, pattern or password). Without one, esc's uninstall lock can be switched off in a few taps."
    ),
    INVALID_CODE("This friend code isn't complete.")
}

/** Time sources. Swappable so the repository logic runs in plain unit tests. */
interface EscClock {
    /** Wall-clock time, `System.currentTimeMillis()`. */
    fun nowMs(): Long

    /** Time since boot, deep sleep included, `SystemClock.elapsedRealtime()`. */
    fun elapsedRealtimeMs(): Long

    /** Boots since the factory reset (`Settings.Global.BOOT_COUNT`), or -1 when unknown. */
    fun bootCount(): Int
}

/** The device-facing side effects of the repository. */
interface ProtectionPlatform {
    fun isDeviceOwner(): Boolean

    /** True when the phone has a secure lock screen. */
    fun isDeviceSecure(): Boolean

    /** Tells esc lock protection is on and, as device owner, re-applies full lockdown for [protection]. */
    fun applyLockdown(protection: ProtectionState)

    /** Tells esc lock protection is off and lifts every full-lockdown policy. */
    fun releaseLockdown()
}

internal class SystemEscClock(context: Context) : EscClock {
    private val resolver = context.applicationContext.contentResolver
    override fun nowMs(): Long = System.currentTimeMillis()
    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
    override fun bootCount(): Int =
        runCatching { Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1)
}

internal class AndroidProtectionPlatform(context: Context) : ProtectionPlatform {
    private val app = context.applicationContext
    override fun isDeviceOwner(): Boolean = LockdownController.isDeviceOwner(app)
    override fun isDeviceSecure(): Boolean = app.isDeviceSecure()
    override fun applyLockdown(protection: ProtectionState) {
        // The stored lock, not the panic-effective one: panic is enforced by the guard, so the
        // browsers it would hide never need un-hiding when the timer ends.
        LockdownController.apply(app, protection.dnsFilter, protection.blockAllBrowsers)
    }
    override fun releaseLockdown() = LockdownController.release(app)
}
