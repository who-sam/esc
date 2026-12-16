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

/**
 * Everything the UI renders. One immutable snapshot, published by `EscRepository.state`.
 *
 * Lists are newest-last and capped (see the `MAX_*` constants), so they are safe to render whole.
 */
data class EscUiState(
    /** Per-day counters keyed by ISO date, the latest [MAX_DAILY_STATS] days. */
    val dailyStats: Map<String, DailyStat> = emptyMap(),
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val onboardingDone: Boolean = false,
    /** Ask for the phone's own unlock (biometric / device credential) to open esc. */
    val requireDeviceUnlock: Boolean = true,
    /** Show Qur'an verses, dhikr and Islamic touches (see `domain/Faith.kt`). On by default. */
    val islamicReminders: Boolean = true,
    val protection: ProtectionState = ProtectionState(),
    val slips: List<SlipEntry> = emptyList(),
    /** One entry per day that had a pledge or a check-in, oldest first. */
    val checkIns: List<CheckIn> = emptyList(),
    val urgeLog: List<UrgeEntry> = emptyList(),
    /** Stopped bypass attempts and other protection events, oldest first, at most [MAX_TAMPER_EVENTS]. */
    val tamperEvents: List<TamperEvent> = emptyList(),
    /** Times the guard was not running while protection was on, oldest first, at most [MAX_GAPS]. */
    val gaps: List<ProtectionGap> = emptyList(),
    val reminders: ReminderPrefs = ReminderPrefs(),
    /** The largest milestone (in days) already celebrated; 0 when none. See `domain/Milestones.kt`. */
    val lastCelebratedMilestoneDays: Int = 0,
    val lifetime: LifetimeTotals = LifetimeTotals()
) {
    /** The check-in for [dateIso] (YYYY-MM-DD), if any. */
    fun checkInFor(dateIso: String): CheckIn? = checkIns.lastOrNull { it.dateIso == dateIso }

    companion object {
        const val MAX_DAILY_STATS = 400
        const val MAX_SLIPS = 400
        const val MAX_CHECK_INS = 400
        const val MAX_URGES = 500
        const val MAX_TAMPER_EVENTS = 300
        const val MAX_GAPS = 50
    }
}

/**
 * Counters that never reset, not even after a slip.
 *
 * @property trackedSinceMs when the very first streak started; 0 before that.
 * @property completedCleanMs clean time from streaks that already ended in a slip.
 */
data class LifetimeTotals(
    val trackedSinceMs: Long = 0L,
    val completedCleanMs: Long = 0L,
    val urgesResisted: Int = 0,
    val pagesClosed: Int = 0,
    val tamperStopped: Int = 0
) {
    /** All clean time so far: finished streaks plus the current one. */
    fun cleanMs(protection: ProtectionState, now: Long = System.currentTimeMillis()): Long =
        completedCleanMs + protection.currentStreakMs(now)
}

/** Optional tags on a slip. Labels are short, neutral and user-facing. */
enum class SlipTrigger(val label: String) {
    BORED("Bored"),
    TIRED("Tired"),
    ALONE("Alone"),
    STRESSED("Stressed"),
    LATE_NIGHT("Late night"),
    OTHER("Other");

    companion object {
        fun fromName(name: String?): SlipTrigger? = entries.firstOrNull { it.name == name }
    }
}

/** A logged slip. [note] is user text: render it with `TextDirection.Content`. */
data class SlipEntry(
    val atMs: Long,
    val triggers: Set<SlipTrigger> = emptySet(),
    val note: String = ""
)

/**
 * The day's optional pledge and check-in. Both halves are independent: either may be missing.
 *
 * @property pledgedAtMs when the morning pledge was made, or 0.
 * @property mood 1 (low) to 5 (good), or null when not given.
 * @property urges how many urges the user felt that day, or null when not given.
 */
data class CheckIn(
    val dateIso: String,
    val pledgedAtMs: Long = 0L,
    val mood: Int? = null,
    val urges: Int? = null,
    val note: String = "",
    /** When the evening check-in was saved, or 0. */
    val checkedInAtMs: Long = 0L
) {
    val pledged: Boolean get() = pledgedAtMs > 0L
    val checkedIn: Boolean get() = checkedInAtMs > 0L
}

/** Things on the urge screen that can help. */
enum class UrgeTool(val label: String) {
    BREATHING("Breathing"),
    RIDE_IT_OUT("Riding it out"),
    CALL_FRIEND("Calling my friend"),
    REASONS("My reasons"),
    SWAP("Doing something else"),
    DHIKR("Remembering Allah");

    companion object {
        fun fromName(name: String?): UrgeTool? = entries.firstOrNull { it.name == name }
    }
}

/** An urge that passed. [helped] is the tool the user said helped, if any. */
data class UrgeEntry(val atMs: Long, val helped: UrgeTool? = null)

/** Kinds of protection events. Labels are neutral and safe to show in a timeline. */
enum class TamperKind(val label: String) {
    SETTINGS_PAGE("Protected settings page closed"),
    APP_INFO("App info for esc closed"),
    SAFE_MODE("Safe mode prompt closed"),
    OTHER_BROWSER("Other browser closed"),
    ADMIN_DEACTIVATION("Uninstall protection was switched off"),
    GUARD_GAP("Guard was not running"),
    DNS_OFF("Family DNS filter was off"),
    VPN("A VPN was on"),
    PROXY("A proxy was set"),
    ADB_ON("USB debugging was on"),
    DATA_CLEARED("esc's data was cleared");

    companion object {
        fun fromName(name: String?): TamperKind? = entries.firstOrNull { it.name == name }
    }
}

/** One protection event. [detail] is short, neutral, and never names blocked content. */
data class TamperEvent(val atMs: Long, val kind: TamperKind, val detail: String = "")

/** A stretch of time while protection was on but the guard was not running. */
data class ProtectionGap(val startMs: Long, val endMs: Long) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

/** Opt-in reminders (D7: all off by default). Hours are 0..23 in local time. */
data class ReminderPrefs(
    val morningPledge: Boolean = false,
    val morningHour: Int = 8,
    val eveningCheckIn: Boolean = false,
    val eveningHour: Int = 21,
    /** A quiet ongoing "Protected · n days" notification. */
    val ongoingStatus: Boolean = false
) {
    val anyOn: Boolean get() = morningPledge || eveningCheckIn || ongoingStatus
}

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
        fun isFilterHost(host: String?): Boolean = fromHost(host) != null

        /** The filter whose hostname is [host] (case and trailing dot ignored), or null. */
        fun fromHost(host: String?): DnsFilter? {
            val h = host?.trim()?.trimEnd('.') ?: return null
            return entries.firstOrNull { it.hostname.equals(h, ignoreCase = true) }
        }
    }
}

/** The optional extra locks. */
enum class ExtraLock(val title: String) {
    /** Close every browser, Chrome and the Google app included. */
    ALL_BROWSERS("Every browser"),
    APP_STORES("App stores"),
    SOCIAL_MEDIA("Social media");

    companion object {
        fun fromName(name: String?): ExtraLock? = entries.firstOrNull { it.name == name }
    }
}

/**
 * A change that weakens protection (D5). While protection is on it needs the friend code, a
 * one-time code (which opens a 15-minute loose window), or a 24-hour delayed request.
 */
sealed interface LooseningChange {
    /** Remove these blocked words. */
    data class RemoveWords(val words: Set<String>) : LooseningChange
    /** Switch to another family DNS provider. */
    data class ChangeDns(val filter: DnsFilter) : LooseningChange
    /** Switch an extra lock off. */
    data class ExtraLockOff(val lock: ExtraLock) : LooseningChange
    /** Keep these social platforms open while the social media lock is on. */
    data class KeepSocialOpen(val platforms: Set<String>) : LooseningChange
}

/**
 * A loosening change waiting out its delay. It applies once both [LOOSENING_DELAY_MS] of wall-clock
 * time and the same amount of phone-on (monotonic) time have passed.
 *
 * @property id unique id (the request time); pass it to `cancelLooseningRequest`.
 * @property requestedMonoMs the monotonic counter when it was requested, or -1 if unknown.
 */
data class LooseningRequest(
    val id: Long,
    val change: LooseningChange,
    val requestedAtMs: Long,
    val requestedMonoMs: Long = -1L
) {
    /** Wall-clock time it becomes due (the monotonic half may push it later; see [isDue]). */
    val readyAtMs: Long get() = requestedAtMs + LOOSENING_DELAY_MS

    fun isDue(now: Long, monotonicNowMs: Long?): Boolean {
        if (now < readyAtMs) return false
        if (requestedMonoMs < 0L || monotonicNowMs == null) return true
        return monotonicNowMs - requestedMonoMs >= LOOSENING_DELAY_MS
    }

    companion object {
        const val LOOSENING_DELAY_MS = 24L * 60 * 60 * 1000
    }
}

/** How esc sends messages to the friend. */
enum class FriendChannel(val label: String) {
    /** A text message, sent by esc in the background. It stays in the phone's messages app. */
    SMS("Text message"),
    /** WhatsApp: esc sends it, then deletes it on this side ("Delete for me"). */
    WHATSAPP("WhatsApp");

    companion object {
        fun fromName(name: String?): FriendChannel? = entries.firstOrNull { it.name == name }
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
    /** Close every browser, Chrome included. Can be switched on any time; off needs D5 approval while protection is on. */
    val blockAllBrowsers: Boolean = false,
    /** Close Google Play and other app stores, and the installer's "install this app?" prompt. Same lock rule. */
    val blockAppStores: Boolean = false,
    /** Close social media apps and their sites in Chrome. Same lock rule. */
    val blockSocialMedia: Boolean = false,
    /**
     * Social platforms ([app.esc.hell.domain.SocialMedia] ids) the user keeps open while
     * [blockSocialMedia] is on. Adding one while protection is on is a loosening change (D5).
     */
    val socialKeptOpen: Set<String> = emptySet(),
    /** Panic switch: every extra lock counts as on until this wall-clock time. Can only be extended. */
    val panicUntilMs: Long = 0L,
    /** The friend's phone number for "Call my friend" and the messages esc sends them, or blank. */
    val friendPhone: String = "",
    /** How esc sends the friend messages, or null when not chosen yet (SMS until then). Locked while on. */
    val friendChannel: FriendChannel? = null,
    /** The [exitRequestedAtMs] the friend was last told about; the 7-day wait message is due while it differs. */
    val waitNoticeForMs: Long = 0L,
    /** Extra reasons shown on the urge screen, besides [whyNote]. User text. */
    val reasons: List<String> = emptyList(),
    /** Unused one-time codes left. */
    val oneTimeCodesLeft: Int = 0,
    /** A redeemed one-time code (or the friend code) allows loosening changes until this time. */
    val looseWindowUntilMs: Long = 0L,
    /** Loosening changes waiting out their 24-hour delay, oldest first. */
    val pendingLoosening: List<LooseningRequest> = emptyList(),
    /** D6: the 7-day wait also needs 7 days of phone-on time. */
    val requireMonotonicExit: Boolean = true,
    /** The monotonic (phone-on) counter when the 7-day wait started, or -1 if unknown. */
    val exitRequestedMonoMs: Long = -1L,
    /** The monotonic counter as of [monotonicCheckedAtMs] (the last tick). */
    val monotonicMs: Long = 0L,
    /** Wall-clock time of the last monotonic tick, or 0 if never ticked. */
    val monotonicCheckedAtMs: Long = 0L
) {
    val exitPending: Boolean get() = exitRequestedAtMs > 0L

    /** The running 7-day wait still has to be sent to the friend. */
    val waitNoticePending: Boolean get() = exitPending && friendPhone.isNotBlank() && waitNoticeForMs != exitRequestedAtMs

    /** The channel in use: SMS until one is chosen. */
    val friendChannelOrDefault: FriendChannel get() = friendChannel ?: FriendChannel.SMS

    /** The monotonic counter projected to [now], or null when it was never ticked. */
    fun monotonicNowMs(now: Long = System.currentTimeMillis()): Long? =
        if (monotonicCheckedAtMs <= 0L) null else monotonicMs + (now - monotonicCheckedAtMs).coerceAtLeast(0L)

    /**
     * When the 7-day wait ends: the later of 7 wall-clock days and (D6) 7 days of phone-on time,
     * projected from the last monotonic tick.
     */
    fun exitReadyAtMs(): Long {
        val wall = exitRequestedAtMs + FALLBACK_EXIT_DELAY_MS
        if (!requireMonotonicExit || exitRequestedMonoMs < 0L || monotonicCheckedAtMs <= 0L) return wall
        val monoLeft = exitRequestedMonoMs + FALLBACK_EXIT_DELAY_MS - monotonicMs
        return maxOf(wall, monotonicCheckedAtMs + monoLeft)
    }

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

    /** Whole days of the current streak. */
    fun currentStreakDays(now: Long = System.currentTimeMillis()): Int = (currentStreakMs(now) / DAY_MS).toInt()

    // --- Panic switch and effective locks ---

    fun isPanicActive(now: Long = System.currentTimeMillis()): Boolean = panicUntilMs > now
    fun panicRemainingMs(now: Long = System.currentTimeMillis()): Long = (panicUntilMs - now).coerceAtLeast(0L)

    /** What the guard enforces: the stored lock, or on while the panic switch runs. */
    fun effectiveBlockAllBrowsers(now: Long = System.currentTimeMillis()): Boolean = blockAllBrowsers || isPanicActive(now)
    fun effectiveBlockAppStores(now: Long = System.currentTimeMillis()): Boolean = blockAppStores || isPanicActive(now)
    fun effectiveBlockSocialMedia(now: Long = System.currentTimeMillis()): Boolean = blockSocialMedia || isPanicActive(now)

    /** Platforms the guard leaves open right now: none during the hard stop. */
    fun socialKeptOpenNow(now: Long = System.currentTimeMillis()): Set<String> = if (isPanicActive(now)) emptySet() else socialKeptOpen

    fun isLockOn(lock: ExtraLock): Boolean = when (lock) {
        ExtraLock.ALL_BROWSERS -> blockAllBrowsers
        ExtraLock.APP_STORES -> blockAppStores
        ExtraLock.SOCIAL_MEDIA -> blockSocialMedia
    }

    fun withLock(lock: ExtraLock, on: Boolean): ProtectionState = when (lock) {
        ExtraLock.ALL_BROWSERS -> copy(blockAllBrowsers = on)
        ExtraLock.APP_STORES -> copy(blockAppStores = on)
        ExtraLock.SOCIAL_MEDIA -> copy(blockSocialMedia = on)
    }

    // --- Loosening (D5) and self-update (D4) ---

    /**
     * A one-time code (or the friend code) opened a short window for loosening changes. A window
     * longer than [LOOSE_WINDOW_MS] from [now] (the clock was moved back) doesn't count.
     */
    fun hasLooseWindow(now: Long = System.currentTimeMillis()): Boolean =
        looseWindowUntilMs > now && looseWindowUntilMs - now <= LOOSE_WINDOW_MS

    fun looseWindowRemainingMs(now: Long = System.currentTimeMillis()): Long =
        if (hasLooseWindow(now)) looseWindowUntilMs - now else 0L

    /** Loosening changes apply at once: protection is off, or a loose window is open. */
    fun isLooseningAllowed(now: Long = System.currentTimeMillis()): Boolean = !active || hasLooseWindow(now)

    /** D4: installing an update from a file needs protection off or an open loose window. */
    fun isUpdateAllowed(now: Long = System.currentTimeMillis()): Boolean = isLooseningAllowed(now)

    companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
        const val FALLBACK_EXIT_DELAY_MS = 7L * DAY_MS

        /** Once the 7-day wait ends, protection can be turned off for 48 hours. A finished wait isn't a spare key. */
        const val EXIT_WINDOW_MS = 48L * 60 * 60 * 1000

        /** How long a redeemed one-time code allows loosening changes. */
        const val LOOSE_WINDOW_MS = 15L * 60 * 1000

        /** Allowed panic durations: 1, 3, 12 and 24 hours. */
        val PANIC_DURATIONS_MS: List<Long> = listOf(1L, 3L, 12L, 24L).map { it * 60 * 60 * 1000 }
    }
}

/** Brute-force throttle state for the friend code. */
data class PinLockout(
    val failedAttempts: Int = 0,
    val lockedUntilEpochMs: Long = 0L
) {
    fun remainingMs(now: Long = System.currentTimeMillis()): Long = (lockedUntilEpochMs - now).coerceAtLeast(0L)
}
