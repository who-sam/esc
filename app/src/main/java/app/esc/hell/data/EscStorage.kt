package app.esc.hell.data

import android.content.Context
import android.content.SharedPreferences
import app.esc.hell.core.platform.deviceProtectedContext
import app.esc.hell.model.CheckIn
import app.esc.hell.model.DailyStat
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.FriendChannel
import app.esc.hell.model.EscUiState
import app.esc.hell.model.LifetimeTotals
import app.esc.hell.model.LooseningRequest
import app.esc.hell.model.ProtectionGap
import app.esc.hell.model.ProtectionState
import app.esc.hell.model.ReminderPrefs
import app.esc.hell.model.SlipEntry
import app.esc.hell.model.TamperEvent
import app.esc.hell.model.ThemePreference
import app.esc.hell.model.UrgeEntry

/**
 * Direct-Boot safe storage backed by device-protected SharedPreferences.
 *
 * Protection-critical writes (the protection state, codes, lockout, hidden packages) use
 * `commit()`, so a crash or reboot right after can't lose them. Logs and counters use `apply()`.
 * Not synchronized by itself: [EscRepository] serializes all writes.
 */
class EscStorage(private val prefs: SharedPreferences) {

    constructor(context: Context) : this(
        context.deviceProtectedContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    init {
        migrate()
    }

    /**
     * Updating from esc 1.x or 2.0 keeps what those versions stored in the same keys and formats
     * ([CARRIED_KEYS]: protection on, the friend code, the streak, the extra locks, the DNS choice).
     * Otherwise an update would switch protection off and erase the friend code. Every other old
     * key (the focus-era PIN, sessions, app locks) is dropped.
     */
    private fun migrate() {
        if (prefs.getInt(KEY_SCHEMA, 0) >= SCHEMA_VERSION) return
        val edit = prefs.edit()
        prefs.all.keys.filterNot { it in CARRIED_KEYS }.forEach { edit.remove(it) }
        edit.putInt(KEY_SCHEMA, SCHEMA_VERSION).commit()
    }

    fun schemaVersion(): Int = prefs.getInt(KEY_SCHEMA, 0)

    // --- Preferences ---

    fun isOnboardingDone(): Boolean = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
    fun setOnboardingDone(done: Boolean) = prefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).apply()

    fun getThemePreference(): ThemePreference = ThemePreference.fromName(prefs.getString(KEY_THEME, null))
    fun setThemePreference(pref: ThemePreference) = prefs.edit().putString(KEY_THEME, pref.name).apply()

    fun islamicReminders(): Boolean = prefs.getBoolean(KEY_ISLAMIC, true)
    fun setIslamicReminders(on: Boolean) = prefs.edit().putBoolean(KEY_ISLAMIC, on).apply()

    fun requireDeviceUnlock(): Boolean = prefs.getBoolean(KEY_REQUIRE_DEVICE_UNLOCK, true)
    fun setRequireDeviceUnlock(required: Boolean) = prefs.edit().putBoolean(KEY_REQUIRE_DEVICE_UNLOCK, required).apply()

    fun loadReminders(): ReminderPrefs = ReminderPrefs(
        morningPledge = prefs.getBoolean(KEY_REM_MORNING, false),
        morningHour = prefs.getInt(KEY_REM_MORNING_HOUR, 8).coerceIn(0, 23),
        eveningCheckIn = prefs.getBoolean(KEY_REM_EVENING, false),
        eveningHour = prefs.getInt(KEY_REM_EVENING_HOUR, 21).coerceIn(0, 23),
        ongoingStatus = prefs.getBoolean(KEY_REM_ONGOING, false)
    )

    fun saveReminders(r: ReminderPrefs) {
        prefs.edit()
            .putBoolean(KEY_REM_MORNING, r.morningPledge)
            .putInt(KEY_REM_MORNING_HOUR, r.morningHour)
            .putBoolean(KEY_REM_EVENING, r.eveningCheckIn)
            .putInt(KEY_REM_EVENING_HOUR, r.eveningHour)
            .putBoolean(KEY_REM_ONGOING, r.ongoingStatus)
            .apply()
    }

    fun lastCelebratedMilestone(): Int = prefs.getInt(KEY_MILESTONE, 0)
    fun setLastCelebratedMilestone(days: Int) = prefs.edit().putInt(KEY_MILESTONE, days).apply()

    // --- Protection ---

    fun loadProtection(): ProtectionState {
        val mono = loadMonotonic()
        return ProtectionState(
            active = prefs.getBoolean(KEY_PROT_ACTIVE, false),
            activatedAtMs = prefs.getLong(KEY_PROT_ACTIVATED_AT, 0L),
            hasFriendCode = !prefs.getString(KEY_PROT_CODE_HASH, null).isNullOrBlank(),
            exitRequestedAtMs = prefs.getLong(KEY_PROT_EXIT_REQUESTED_AT, 0L),
            cleanSinceMs = prefs.getLong(KEY_PROT_CLEAN_SINCE, 0L),
            longestStreakMs = prefs.getLong(KEY_PROT_LONGEST_STREAK, 0L),
            slipCount = prefs.getInt(KEY_PROT_SLIPS, 0),
            whyNote = prefs.getString(KEY_PROT_WHY, "") ?: "",
            dnsFilter = DnsFilter.fromName(prefs.getString(KEY_PROT_DNS, null)),
            customWords = prefs.getStringSet(KEY_PROT_WORDS, emptySet())?.toSet() ?: emptySet(),
            blockAllBrowsers = prefs.getBoolean(KEY_PROT_BLOCK_ALL_BROWSERS, false),
            blockAppStores = prefs.getBoolean(KEY_PROT_BLOCK_APP_STORES, false),
            blockSocialMedia = prefs.getBoolean(KEY_PROT_BLOCK_SOCIAL, false),
            socialKeptOpen = prefs.getStringSet(KEY_PROT_SOCIAL_OPEN, emptySet())?.toSet() ?: emptySet(),
            panicUntilMs = prefs.getLong(KEY_PROT_PANIC_UNTIL, 0L),
            friendPhone = prefs.getString(KEY_PROT_FRIEND_PHONE, "") ?: "",
            friendChannel = FriendChannel.fromName(prefs.getString(KEY_PROT_FRIEND_CHANNEL, null)),
            waitNoticeForMs = prefs.getLong(KEY_PROT_WAIT_NOTICE_FOR, 0L),
            reasons = EscJson.decodeStrings(prefs.getString(KEY_PROT_REASONS, null)),
            oneTimeCodesLeft = getOneTimeCodeHashes().size,
            looseWindowUntilMs = prefs.getLong(KEY_PROT_LOOSE_UNTIL, 0L),
            pendingLoosening = EscJson.decodeLoosening(prefs.getString(KEY_PROT_LOOSENING, null)),
            exitRequestedMonoMs = prefs.getLong(KEY_PROT_EXIT_MONO, -1L),
            monotonicMs = mono.totalMs,
            monotonicCheckedAtMs = mono.checkedAtMs
        )
    }

    /** Saves everything in [p] except the derived fields (code presence and count, monotonic counter). */
    fun saveProtection(p: ProtectionState) {
        prefs.edit()
            .putBoolean(KEY_PROT_ACTIVE, p.active)
            .putLong(KEY_PROT_ACTIVATED_AT, p.activatedAtMs)
            .putLong(KEY_PROT_EXIT_REQUESTED_AT, p.exitRequestedAtMs)
            .putLong(KEY_PROT_EXIT_MONO, p.exitRequestedMonoMs)
            .putLong(KEY_PROT_CLEAN_SINCE, p.cleanSinceMs)
            .putLong(KEY_PROT_LONGEST_STREAK, p.longestStreakMs)
            .putInt(KEY_PROT_SLIPS, p.slipCount)
            .putString(KEY_PROT_WHY, p.whyNote)
            .putString(KEY_PROT_DNS, p.dnsFilter.name)
            .putStringSet(KEY_PROT_WORDS, p.customWords)
            .putBoolean(KEY_PROT_BLOCK_ALL_BROWSERS, p.blockAllBrowsers)
            .putBoolean(KEY_PROT_BLOCK_APP_STORES, p.blockAppStores)
            .putBoolean(KEY_PROT_BLOCK_SOCIAL, p.blockSocialMedia)
            .putStringSet(KEY_PROT_SOCIAL_OPEN, p.socialKeptOpen)
            .putLong(KEY_PROT_PANIC_UNTIL, p.panicUntilMs)
            .putString(KEY_PROT_FRIEND_PHONE, p.friendPhone)
            .putString(KEY_PROT_FRIEND_CHANNEL, p.friendChannel?.name)
            .putLong(KEY_PROT_WAIT_NOTICE_FOR, p.waitNoticeForMs)
            .putString(KEY_PROT_REASONS, EscJson.encodeStrings(p.reasons))
            .putLong(KEY_PROT_LOOSE_UNTIL, p.looseWindowUntilMs)
            .putString(KEY_PROT_LOOSENING, EscJson.encodeLoosening(p.pendingLoosening))
            .commit()
    }

    fun getFriendCodeHash(): String? = prefs.getString(KEY_PROT_CODE_HASH, null)

    fun setFriendCodeHash(hash: String?) {
        prefs.edit().apply { if (hash == null) remove(KEY_PROT_CODE_HASH) else putString(KEY_PROT_CODE_HASH, hash) }.commit()
    }

    /** Salted hashes of the unused one-time codes. The codes themselves are never stored. */
    fun getOneTimeCodeHashes(): List<String> = EscJson.decodeStrings(prefs.getString(KEY_OTC_HASHES, null))

    fun setOneTimeCodeHashes(hashes: List<String>) {
        prefs.edit().putString(KEY_OTC_HASHES, EscJson.encodeStrings(hashes)).commit()
    }

    /**
     * The friend code shown during setup, kept until protection turns on or setup is cancelled, so
     * leaving the setup screen (to send it, or by accident) never swaps it for one nobody holds.
     */
    fun getPendingFriendCode(): String? = prefs.getString(KEY_PENDING_CODE, null)

    fun setPendingFriendCode(code: String?) {
        prefs.edit().apply { if (code == null) remove(KEY_PENDING_CODE) else putString(KEY_PENDING_CODE, code) }.commit()
    }

    fun getCodeFailedAttempts(): Int = prefs.getInt(KEY_CODE_FAILS, 0)
    fun getCodeLockedUntil(): Long = prefs.getLong(KEY_CODE_LOCKED_UNTIL, 0L)
    fun setCodeLockout(failedAttempts: Int, lockedUntil: Long) {
        prefs.edit().putInt(KEY_CODE_FAILS, failedAttempts).putLong(KEY_CODE_LOCKED_UNTIL, lockedUntil).commit()
    }

    /** Packages esc hid through device-owner policy (so they can be restored later). */
    fun getHiddenPackages(): Set<String> = prefs.getStringSet(KEY_HIDDEN_PACKAGES, emptySet())?.toSet() ?: emptySet()
    fun setHiddenPackages(pkgs: Set<String>) {
        prefs.edit().putStringSet(KEY_HIDDEN_PACKAGES, pkgs).commit()
    }

    // --- Clock and heartbeat ---

    /** The persisted monotonic (phone-on) counter. See `EscRepository.tickMonotonic`. */
    data class MonotonicPoint(
        val totalMs: Long = 0L,
        val lastElapsedMs: Long = 0L,
        val bootCount: Int = -1,
        val checkedAtMs: Long = 0L,
        /** Wall clock minus elapsed realtime at the last tick, or [NO_OFFSET]. */
        val clockOffsetMs: Long = NO_OFFSET
    ) {
        companion object {
            const val NO_OFFSET = Long.MIN_VALUE
        }
    }

    fun loadMonotonic(): MonotonicPoint = MonotonicPoint(
        totalMs = prefs.getLong(KEY_MONO_TOTAL, 0L),
        lastElapsedMs = prefs.getLong(KEY_MONO_LAST_ELAPSED, 0L),
        bootCount = prefs.getInt(KEY_MONO_BOOT_COUNT, -1),
        checkedAtMs = prefs.getLong(KEY_MONO_CHECKED_AT, 0L),
        clockOffsetMs = prefs.getLong(KEY_MONO_CLOCK_OFFSET, MonotonicPoint.NO_OFFSET)
    )

    fun saveMonotonic(m: MonotonicPoint) {
        prefs.edit()
            .putLong(KEY_MONO_TOTAL, m.totalMs)
            .putLong(KEY_MONO_LAST_ELAPSED, m.lastElapsedMs)
            .putInt(KEY_MONO_BOOT_COUNT, m.bootCount)
            .putLong(KEY_MONO_CHECKED_AT, m.checkedAtMs)
            .putLong(KEY_MONO_CLOCK_OFFSET, m.clockOffsetMs)
            .apply()
    }

    /** Last time the guard proved it was running, or 0. */
    fun lastAliveMs(): Long = prefs.getLong(KEY_LAST_ALIVE, 0L)

    /** True when the guard said the screen went off after [lastAliveMs], so silence since then is expected. */
    fun wasAsleep(): Boolean = prefs.getBoolean(KEY_ASLEEP, false)

    /** The boot count when [lastAliveMs] was written, or -1 when unknown. */
    fun lastAliveBoot(): Int = prefs.getInt(KEY_LAST_ALIVE_BOOT, -1)

    fun setLastAlive(ms: Long, asleep: Boolean, bootCount: Int = lastAliveBoot()) {
        prefs.edit().putLong(KEY_LAST_ALIVE, ms).putBoolean(KEY_ASLEEP, asleep).putInt(KEY_LAST_ALIVE_BOOT, bootCount).apply()
    }

    // --- Stats and logs ---

    fun loadDailyStats(): Map<String, DailyStat> = EscJson.decodeDailyStats(prefs.getString(KEY_DAILY_STATS, null))

    /** Keeps the latest [EscUiState.MAX_DAILY_STATS] days. */
    fun saveDailyStats(stats: Map<String, DailyStat>) {
        val trimmed = stats.values.sortedByDescending { it.dateIso }.take(EscUiState.MAX_DAILY_STATS)
        prefs.edit().putString(KEY_DAILY_STATS, EscJson.encodeDailyStats(trimmed)).apply()
    }

    fun loadSlips(): List<SlipEntry> = EscJson.decodeSlips(prefs.getString(KEY_SLIPS, null))
    fun saveSlips(items: List<SlipEntry>) = putJson(KEY_SLIPS, EscJson.encodeSlips(items))

    fun loadCheckIns(): List<CheckIn> = EscJson.decodeCheckIns(prefs.getString(KEY_CHECK_INS, null))
    fun saveCheckIns(items: List<CheckIn>) = putJson(KEY_CHECK_INS, EscJson.encodeCheckIns(items))

    fun loadUrges(): List<UrgeEntry> = EscJson.decodeUrges(prefs.getString(KEY_URGES, null))
    fun saveUrges(items: List<UrgeEntry>) = putJson(KEY_URGES, EscJson.encodeUrges(items))

    fun loadTamperEvents(): List<TamperEvent> = EscJson.decodeTamperEvents(prefs.getString(KEY_TAMPER, null))
    fun saveTamperEvents(items: List<TamperEvent>) = putJson(KEY_TAMPER, EscJson.encodeTamperEvents(items))

    fun loadGaps(): List<ProtectionGap> = EscJson.decodeGaps(prefs.getString(KEY_GAPS, null))
    fun saveGaps(items: List<ProtectionGap>) = putJson(KEY_GAPS, EscJson.encodeGaps(items))

    fun loadLifetime(): LifetimeTotals = LifetimeTotals(
        trackedSinceMs = prefs.getLong(KEY_LIFE_TRACKED_SINCE, 0L),
        completedCleanMs = prefs.getLong(KEY_LIFE_CLEAN_MS, 0L),
        urgesResisted = prefs.getInt(KEY_LIFE_URGES, 0),
        pagesClosed = prefs.getInt(KEY_LIFE_PAGES, 0),
        tamperStopped = prefs.getInt(KEY_LIFE_TAMPER, 0)
    )

    fun saveLifetime(t: LifetimeTotals) {
        prefs.edit()
            .putLong(KEY_LIFE_TRACKED_SINCE, t.trackedSinceMs)
            .putLong(KEY_LIFE_CLEAN_MS, t.completedCleanMs)
            .putInt(KEY_LIFE_URGES, t.urgesResisted)
            .putInt(KEY_LIFE_PAGES, t.pagesClosed)
            .putInt(KEY_LIFE_TAMPER, t.tamperStopped)
            .apply()
    }

    private fun putJson(key: String, json: String) = prefs.edit().putString(key, json).apply()

    companion object {
        /** Read by the admin receiver's cold path: one boolean, no repository. */
        const val PREFS_NAME = "esc_device_protected_prefs"

        /** Protection on/off. Public so cold paths can read it straight from [PREFS_NAME]. */
        const val KEY_PROT_ACTIVE = "prot_active"

        private const val KEY_THEME = "theme_pref"
        private const val KEY_ISLAMIC = "islamic_reminders"
        private const val KEY_DAILY_STATS = "daily_stats"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_PROT_ACTIVATED_AT = "prot_activated_at"
        private const val KEY_PROT_CODE_HASH = "prot_friend_code_hash"
        private const val KEY_PROT_EXIT_REQUESTED_AT = "prot_exit_requested_at"
        private const val KEY_PROT_EXIT_MONO = "prot_exit_requested_mono"
        private const val KEY_PROT_CLEAN_SINCE = "prot_clean_since"
        private const val KEY_PROT_LONGEST_STREAK = "prot_longest_streak"
        private const val KEY_PROT_SLIPS = "prot_slips"
        private const val KEY_PROT_WHY = "prot_why"
        private const val KEY_PROT_DNS = "prot_dns"
        private const val KEY_PROT_WORDS = "prot_custom_words"
        private const val KEY_PROT_BLOCK_ALL_BROWSERS = "prot_block_all_browsers"
        private const val KEY_PROT_BLOCK_APP_STORES = "prot_block_app_stores"
        private const val KEY_PROT_BLOCK_SOCIAL = "prot_block_social_media"
        private const val KEY_PROT_SOCIAL_OPEN = "prot_social_kept_open"
        private const val KEY_PROT_PANIC_UNTIL = "prot_panic_until"
        private const val KEY_PROT_FRIEND_PHONE = "prot_friend_phone"
        private const val KEY_PROT_FRIEND_CHANNEL = "prot_friend_channel"
        private const val KEY_PROT_WAIT_NOTICE_FOR = "prot_wait_notice_for"
        private const val KEY_PROT_REASONS = "prot_reasons"
        private const val KEY_PROT_LOOSE_UNTIL = "prot_loose_until"
        private const val KEY_PROT_LOOSENING = "prot_pending_loosening"
        private const val KEY_OTC_HASHES = "prot_one_time_code_hashes"
        private const val KEY_PENDING_CODE = "prot_pending_friend_code"
        private const val KEY_CODE_FAILS = "code_failed_attempts"
        private const val KEY_CODE_LOCKED_UNTIL = "code_locked_until"
        private const val KEY_HIDDEN_PACKAGES = "do_hidden_packages"
        private const val KEY_REQUIRE_DEVICE_UNLOCK = "require_device_unlock"
        private const val KEY_REM_MORNING = "rem_morning"
        private const val KEY_REM_MORNING_HOUR = "rem_morning_hour"
        private const val KEY_REM_EVENING = "rem_evening"
        private const val KEY_REM_EVENING_HOUR = "rem_evening_hour"
        private const val KEY_REM_ONGOING = "rem_ongoing"
        private const val KEY_MILESTONE = "milestone_celebrated"
        private const val KEY_MONO_TOTAL = "mono_total"
        private const val KEY_MONO_LAST_ELAPSED = "mono_last_elapsed"
        private const val KEY_MONO_BOOT_COUNT = "mono_boot_count"
        private const val KEY_MONO_CLOCK_OFFSET = "mono_clock_offset"
        private const val KEY_MONO_CHECKED_AT = "mono_checked_at"
        private const val KEY_LAST_ALIVE = "guard_last_alive"
        private const val KEY_ASLEEP = "guard_asleep"
        private const val KEY_LAST_ALIVE_BOOT = "guard_last_alive_boot"
        private const val KEY_SLIPS = "log_slips"
        private const val KEY_CHECK_INS = "log_check_ins"
        private const val KEY_URGES = "log_urges"
        private const val KEY_TAMPER = "log_tamper"
        private const val KEY_GAPS = "log_gaps"
        private const val KEY_LIFE_TRACKED_SINCE = "life_tracked_since"
        private const val KEY_LIFE_CLEAN_MS = "life_clean_ms"
        private const val KEY_LIFE_URGES = "life_urges"
        private const val KEY_LIFE_PAGES = "life_pages"
        private const val KEY_LIFE_TAMPER = "life_tamper"
        private const val KEY_SCHEMA = "schema_version"
        const val SCHEMA_VERSION = 3

        /** Keys esc 1.x / 2.0 stored with the same meaning and format as now: kept by [migrate]. */
        private val CARRIED_KEYS = setOf(
            KEY_THEME, KEY_DAILY_STATS, KEY_ONBOARDING_DONE, KEY_PROT_ACTIVE, KEY_PROT_ACTIVATED_AT,
            KEY_PROT_CODE_HASH, KEY_PROT_EXIT_REQUESTED_AT, KEY_PROT_CLEAN_SINCE, KEY_PROT_LONGEST_STREAK,
            KEY_PROT_SLIPS, KEY_PROT_WHY, KEY_PROT_DNS, KEY_PROT_WORDS, KEY_PROT_BLOCK_ALL_BROWSERS,
            KEY_PROT_BLOCK_APP_STORES, KEY_PROT_BLOCK_SOCIAL, KEY_PENDING_CODE, KEY_CODE_FAILS,
            KEY_CODE_LOCKED_UNTIL, KEY_HIDDEN_PACKAGES, KEY_REQUIRE_DEVICE_UNLOCK
        )
    }
}
