package app.esc.hell.model

import androidx.compose.ui.graphics.ImageBitmap

enum class StrictnessMode(
    val rank: Int,
    val title: String,
    val shortLabel: String,
    val description: String
) {
    PIN(
        rank = 1,
        title = "PIN",
        shortLabel = "PIN",
        description = "Blocked apps open with your master PIN."
    ),
    FRICTION(
        rank = 2,
        title = "Friction",
        shortLabel = "FRICTION",
        description = "30-second pause, a reason, and a typed promise buy 5 minutes."
    ),
    STRICT(
        rank = 3,
        title = "Strict",
        shortLabel = "STRICT",
        description = "No PIN, no early exit. Blocked until the timer ends."
    );

    companion object {
        fun fromName(name: String?): StrictnessMode = entries.firstOrNull { it.name == name } ?: PIN

        /** Modes allowed for always-on per-app rules (STRICT forever would brick the app). */
        val perAppModes = listOf(PIN, FRICTION)
    }
}

enum class ThemePreference(val title: String) {
    SYSTEM("System"),
    PAPER_LIGHT("Light"),
    BRUTALIST_DARK("Dark");

    companion object {
        fun fromName(name: String?): ThemePreference = entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

data class FocusSession(
    val id: String,
    val label: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val strictness: StrictnessMode,
    val targetPackages: Set<String>,
    val applyToAllLockedApps: Boolean = true
) {
    val totalDurationMs: Long
        get() = (endEpochMs - startEpochMs).coerceAtLeast(1L)

    fun isActive(nowEpochMs: Long): Boolean = nowEpochMs in startEpochMs until endEpochMs
}

data class BlockSchedule(
    val id: String,
    val name: String,
    val startMinuteOfDay: Int, // 0..1439
    val endMinuteOfDay: Int,   // 0..1439 (<= start means overnight; == start means all day)
    val daysOfWeek: Set<Int>,  // 1=Mon .. 7=Sun (java.time.DayOfWeek.value)
    val strictness: StrictnessMode,
    val targetPackages: Set<String>,
    val applyToAllLockedApps: Boolean = true,
    val enabled: Boolean = true
)

data class AppLockRule(
    val packageName: String,
    val strictness: StrictnessMode = StrictnessMode.PIN
)

data class DailyStat(
    val dateIso: String, // YYYY-MM-DD
    val blockedCount: Int = 0,
    val splitScreenBlockedCount: Int = 0,
    val focusMinutesCompleted: Int = 0,
    val walkAwayCount: Int = 0,
    val frictionUnlockCount: Int = 0,
    val urgesResisted: Int = 0,
    val contentBlockedCount: Int = 0
)

enum class BlockSource {
    FOCUS_SESSION,
    SCHEDULE,
    APP_LOCK
}

data class BlockDecision(
    val packageName: String,
    val isBlocked: Boolean,
    val strictness: StrictnessMode,
    val source: BlockSource,
    val sourceLabel: String,
    val remainingMs: Long?,
    val totalMs: Long? = null
)

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
    val icon: ImageBitmap? = null
)

data class EscUiState(
    val isPinConfigured: Boolean = false,
    val activeSession: FocusSession? = null,
    val schedules: List<BlockSchedule> = emptyList(),
    val appLockRules: Map<String, AppLockRule> = emptyMap(),
    val dailyStats: Map<String, DailyStat> = emptyMap(),
    val antiTamperEnabled: Boolean = false,
    val pinGraceMinutes: Int = 0,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val showSystemApps: Boolean = false,
    val isProtectionEnabled: Boolean = true,
    val totalSessionsCompleted: Int = 0,
    val onboardingDone: Boolean = false,
    val protection: ProtectionState = ProtectionState()
)

/** Family DNS resolvers usable as Android "Private DNS" (DNS-over-TLS) hostnames. */
enum class DnsFilter(val title: String, val hostname: String, val description: String) {
    CLEANBROWSING(
        title = "CleanBrowsing",
        hostname = String(java.util.Base64.getDecoder().decode("YWR1bHQtZmlsdGVyLWRucy5jbGVhbmJyb3dzaW5nLm9yZw=="), Charsets.UTF_8), // stored encoded, like the filter lists
        description = "Blocks the sites and forces SafeSearch on Google, Bing and YouTube."
    ),
    CLOUDFLARE_FAMILY(
        title = "Cloudflare Family",
        hostname = "family.cloudflare-dns.com",
        description = "Blocks the sites, plus malware. Fast everywhere."
    );

    companion object {
        fun fromName(name: String?): DnsFilter = entries.firstOrNull { it.name == name } ?: CLEANBROWSING
        fun isFilterHost(host: String?): Boolean =
            host != null && entries.any { it.hostname.equals(host.trim().trimEnd('.'), ignoreCase = true) }
    }
}

/** The quitting side of esc: always-on content protection plus streak tracking. */
data class ProtectionState(
    val active: Boolean = false,
    val activatedAtMs: Long = 0L,
    val hasFriendCode: Boolean = false,
    /** Wall-clock time the 7-day fallback exit was requested, or 0. */
    val exitRequestedAtMs: Long = 0L,
    val cleanSinceMs: Long = 0L,
    val longestStreakMs: Long = 0L,
    val slipCount: Int = 0,
    val whyNote: String = "",
    val dnsFilter: DnsFilter = DnsFilter.CLEANBROWSING,
    val customWords: Set<String> = emptySet()
) {
    val exitPending: Boolean get() = exitRequestedAtMs > 0L
    fun exitReadyAtMs(): Long = exitRequestedAtMs + FALLBACK_EXIT_DELAY_MS
    fun exitRemainingMs(now: Long = System.currentTimeMillis()): Long =
        if (!exitPending) FALLBACK_EXIT_DELAY_MS else (exitReadyAtMs() - now).coerceAtLeast(0L)
    fun isExitReady(now: Long = System.currentTimeMillis()): Boolean = exitPending && exitRemainingMs(now) == 0L
    fun currentStreakMs(now: Long = System.currentTimeMillis()): Long =
        if (cleanSinceMs <= 0L) 0L else (now - cleanSinceMs).coerceAtLeast(0L)
    fun bestStreakMs(now: Long = System.currentTimeMillis()): Long = maxOf(longestStreakMs, currentStreakMs(now))

    companion object {
        const val FALLBACK_EXIT_DELAY_MS = 7L * 24 * 60 * 60 * 1000
    }
}

/** PIN brute-force throttle state. */
data class PinLockout(
    val failedAttempts: Int = 0,
    val lockedUntilEpochMs: Long = 0L
) {
    fun remainingMs(now: Long = System.currentTimeMillis()): Long = (lockedUntilEpochMs - now).coerceAtLeast(0L)
}
