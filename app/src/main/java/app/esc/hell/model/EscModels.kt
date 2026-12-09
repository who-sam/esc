package app.esc.hell.model

enum class ThemePreference(val title: String) {
    SYSTEM("System"),
    PAPER_LIGHT("Light"),
    BRUTALIST_DARK("Dark");

    companion object {
        fun fromName(name: String?): ThemePreference = entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

data class DailyStat(
    val dateIso: String, // YYYY-MM-DD
    val urgesResisted: Int = 0,
    val contentBlockedCount: Int = 0,
    /** Settings / safe-mode / other-browser stops while protection is on. */
    val tamperBlockedCount: Int = 0
)

data class EscUiState(
    val dailyStats: Map<String, DailyStat> = emptyMap(),
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val onboardingDone: Boolean = false,
    /** Ask for the phone's own unlock (biometric / device credential) to open esc. */
    val requireDeviceUnlock: Boolean = true,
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
    val customWords: Set<String> = emptySet(),
    /** Close every browser, Chrome included. Can be switched on any time, off only while protection is off. */
    val blockAllBrowsers: Boolean = false,
    /** Close Google Play and other app stores, and the installer's "install this app?" prompt. Same lock rule. */
    val blockAppStores: Boolean = false,
    /** Close social media apps and their sites in Chrome. Same lock rule. */
    val blockSocialMedia: Boolean = false
) {
    val exitPending: Boolean get() = exitRequestedAtMs > 0L
    fun exitReadyAtMs(): Long = exitRequestedAtMs + FALLBACK_EXIT_DELAY_MS
    fun exitRemainingMs(now: Long = System.currentTimeMillis()): Long =
        if (!exitPending) FALLBACK_EXIT_DELAY_MS else (exitReadyAtMs() - now).coerceAtLeast(0L)

    /** The wait is over and the off switch is open, but only for [EXIT_WINDOW_MS]; then the wait starts over. */
    fun isExitReady(now: Long = System.currentTimeMillis()): Boolean =
        exitPending && now >= exitReadyAtMs() && now < exitReadyAtMs() + EXIT_WINDOW_MS

    /** The off switch was open and went unused: the pending exit should be dropped. */
    fun isExitExpired(now: Long = System.currentTimeMillis()): Boolean =
        exitPending && now >= exitReadyAtMs() + EXIT_WINDOW_MS

    /** Time left to use the open off switch. */
    fun exitWindowRemainingMs(now: Long = System.currentTimeMillis()): Long =
        (exitReadyAtMs() + EXIT_WINDOW_MS - now).coerceAtLeast(0L)
    fun currentStreakMs(now: Long = System.currentTimeMillis()): Long =
        if (cleanSinceMs <= 0L) 0L else (now - cleanSinceMs).coerceAtLeast(0L)
    fun bestStreakMs(now: Long = System.currentTimeMillis()): Long = maxOf(longestStreakMs, currentStreakMs(now))

    companion object {
        const val FALLBACK_EXIT_DELAY_MS = 7L * 24 * 60 * 60 * 1000

        /** Once the 7-day wait ends, protection can be turned off for 48 hours. A finished wait isn't a spare key. */
        const val EXIT_WINDOW_MS = 48L * 60 * 60 * 1000
    }
}

/** Brute-force throttle state for the friend code. */
data class PinLockout(
    val failedAttempts: Int = 0,
    val lockedUntilEpochMs: Long = 0L
) {
    fun remainingMs(now: Long = System.currentTimeMillis()): Long = (lockedUntilEpochMs - now).coerceAtLeast(0L)
}
