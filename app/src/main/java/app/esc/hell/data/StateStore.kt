package app.esc.hell.data

import app.esc.hell.model.EscUiState
import app.esc.hell.model.ProtectionState
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The published [EscUiState] plus the one lock every write goes through. Shared by
 * [EscRepository] and [ActivityLogImpl] so both halves stay consistent.
 */
internal class StateStore(val storage: EscStorage) {
    val lock = Any()

    val flow = MutableStateFlow(
        EscUiState(
            dailyStats = storage.loadDailyStats(),
            themePreference = storage.getThemePreference(),
            onboardingDone = storage.isOnboardingDone(),
            requireDeviceUnlock = storage.requireDeviceUnlock(),
            islamicReminders = storage.islamicReminders(),
            protection = storage.loadProtection(),
            slips = storage.loadSlips(),
            checkIns = storage.loadCheckIns(),
            urgeLog = storage.loadUrges(),
            tamperEvents = storage.loadTamperEvents(),
            gaps = storage.loadGaps(),
            reminders = storage.loadReminders(),
            lastCelebratedMilestoneDays = storage.lastCelebratedMilestone(),
            lifetime = storage.loadLifetime()
        )
    )

    val value: EscUiState get() = flow.value

    /** Runs [block] under the lock and publishes its result. [block] persists what it changes. */
    inline fun mutate(block: (EscUiState) -> EscUiState) {
        synchronized(lock) { flow.value = block(flow.value) }
    }

    /** Applies [transform] to the protection state, saves it with `commit()`, and publishes it. */
    fun updateProtection(transform: (ProtectionState) -> ProtectionState) = mutate { s ->
        val next = transform(s.protection)
        if (next != s.protection) storage.saveProtection(next)
        s.copy(protection = next)
    }
}
