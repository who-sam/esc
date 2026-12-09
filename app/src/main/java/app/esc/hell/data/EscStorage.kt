package app.esc.hell.data

import android.content.Context
import android.content.SharedPreferences
import app.esc.hell.core.platform.deviceProtectedContext
import app.esc.hell.model.DailyStat
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.ProtectionState
import app.esc.hell.model.ThemePreference
import org.json.JSONArray
import org.json.JSONObject

/**
 * Direct-Boot safe storage backed by Device-Protected SharedPreferences.
 */
class EscStorage(context: Context) {
    private val prefs: SharedPreferences =
        context.deviceProtectedContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        migrate()
    }

    /** Drops the focus-era keys (master PIN, sessions, schedules, app locks) once. Protection keys stay. */
    private fun migrate() {
        val schema = prefs.getInt(KEY_SCHEMA, 1)
        if (schema >= SCHEMA_VERSION) return
        prefs.edit().apply {
            LEGACY_FOCUS_KEYS.forEach { remove(it) }
            putInt(KEY_SCHEMA, SCHEMA_VERSION)
        }.commit()
    }

    fun isOnboardingDone(): Boolean = prefs.getBoolean(KEY_ONBOARDING_DONE, false)

    fun setOnboardingDone(done: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).apply()
    }

    fun getThemePreference(): ThemePreference =
        ThemePreference.fromName(prefs.getString(KEY_THEME, ThemePreference.SYSTEM.name))

    fun setThemePreference(pref: ThemePreference) {
        prefs.edit().putString(KEY_THEME, pref.name).apply()
    }

    fun requireDeviceUnlock(): Boolean = prefs.getBoolean(KEY_REQUIRE_DEVICE_UNLOCK, true)

    fun setRequireDeviceUnlock(required: Boolean) {
        prefs.edit().putBoolean(KEY_REQUIRE_DEVICE_UNLOCK, required).apply()
    }

    // --- Protection (quitting) ---

    fun loadProtection(): ProtectionState = ProtectionState(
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
        blockSocialMedia = prefs.getBoolean(KEY_PROT_BLOCK_SOCIAL, false)
    )

    fun saveProtection(p: ProtectionState) {
        prefs.edit()
            .putBoolean(KEY_PROT_ACTIVE, p.active)
            .putLong(KEY_PROT_ACTIVATED_AT, p.activatedAtMs)
            .putLong(KEY_PROT_EXIT_REQUESTED_AT, p.exitRequestedAtMs)
            .putLong(KEY_PROT_CLEAN_SINCE, p.cleanSinceMs)
            .putLong(KEY_PROT_LONGEST_STREAK, p.longestStreakMs)
            .putInt(KEY_PROT_SLIPS, p.slipCount)
            .putString(KEY_PROT_WHY, p.whyNote)
            .putString(KEY_PROT_DNS, p.dnsFilter.name)
            .putStringSet(KEY_PROT_WORDS, p.customWords)
            .putBoolean(KEY_PROT_BLOCK_ALL_BROWSERS, p.blockAllBrowsers)
            .putBoolean(KEY_PROT_BLOCK_APP_STORES, p.blockAppStores)
            .putBoolean(KEY_PROT_BLOCK_SOCIAL, p.blockSocialMedia)
            .commit()
    }

    fun getFriendCodeHash(): String? = prefs.getString(KEY_PROT_CODE_HASH, null)

    fun setFriendCodeHash(hash: String?) {
        prefs.edit().apply { if (hash == null) remove(KEY_PROT_CODE_HASH) else putString(KEY_PROT_CODE_HASH, hash) }.commit()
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
        prefs.edit().putInt(KEY_CODE_FAILS, failedAttempts).putLong(KEY_CODE_LOCKED_UNTIL, lockedUntil).apply()
    }

    /** Packages esc hid through device-owner policy (so they can be restored later). */
    fun getHiddenPackages(): Set<String> = prefs.getStringSet(KEY_HIDDEN_PACKAGES, emptySet())?.toSet() ?: emptySet()
    fun setHiddenPackages(pkgs: Set<String>) {
        prefs.edit().putStringSet(KEY_HIDDEN_PACKAGES, pkgs).commit()
    }

    fun loadDailyStats(): Map<String, DailyStat> {
        val raw = prefs.getString(KEY_DAILY_STATS, null) ?: return emptyMap()
        return try {
            val arr = JSONArray(raw)
            buildMap {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val date = o.getString("date")
                    put(
                        date,
                        DailyStat(
                            dateIso = date,
                            urgesResisted = o.optInt("urges", 0),
                            contentBlockedCount = o.optInt("contentBlocked", 0),
                            tamperBlockedCount = o.optInt("tamperBlocked", 0)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveDailyStats(stats: Map<String, DailyStat>) {
        // Keep the latest 30 days
        val trimmed = stats.entries.sortedByDescending { it.key }.take(30)
        val arr = JSONArray()
        trimmed.forEach { (_, stat) ->
            arr.put(JSONObject().apply {
                put("date", stat.dateIso)
                put("urges", stat.urgesResisted)
                put("contentBlocked", stat.contentBlockedCount)
                put("tamperBlocked", stat.tamperBlockedCount)
            })
        }
        prefs.edit().putString(KEY_DAILY_STATS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "esc_device_protected_prefs"
        private const val KEY_THEME = "theme_pref"
        private const val KEY_DAILY_STATS = "daily_stats"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_PROT_ACTIVE = "prot_active"
        private const val KEY_PROT_ACTIVATED_AT = "prot_activated_at"
        private const val KEY_PROT_CODE_HASH = "prot_friend_code_hash"
        private const val KEY_PROT_EXIT_REQUESTED_AT = "prot_exit_requested_at"
        private const val KEY_PROT_CLEAN_SINCE = "prot_clean_since"
        private const val KEY_PROT_LONGEST_STREAK = "prot_longest_streak"
        private const val KEY_PROT_SLIPS = "prot_slips"
        private const val KEY_PROT_WHY = "prot_why"
        private const val KEY_PROT_DNS = "prot_dns"
        private const val KEY_PROT_WORDS = "prot_custom_words"
        private const val KEY_PROT_BLOCK_ALL_BROWSERS = "prot_block_all_browsers"
        private const val KEY_PROT_BLOCK_APP_STORES = "prot_block_app_stores"
        private const val KEY_PROT_BLOCK_SOCIAL = "prot_block_social_media"
        private const val KEY_PENDING_CODE = "prot_pending_friend_code"
        private const val KEY_CODE_FAILS = "code_failed_attempts"
        private const val KEY_CODE_LOCKED_UNTIL = "code_locked_until"
        private const val KEY_HIDDEN_PACKAGES = "do_hidden_packages"
        private const val KEY_REQUIRE_DEVICE_UNLOCK = "require_device_unlock"
        private const val KEY_SCHEMA = "schema_version"
        private const val SCHEMA_VERSION = 2

        /** Focus-era keys from 1.x, removed on upgrade to schema 2. */
        private val LEGACY_FOCUS_KEYS = listOf(
            "pin_hash",
            "pin_failed_attempts",
            "pin_locked_until",
            "pin_grace_minutes",
            "show_system_apps",
            "anti_tamper_enabled",
            "protection_enabled",
            "active_focus_session",
            "app_lock_rules",
            "block_schedules",
            "schedules_seeded_v1",
            "total_sessions_completed"
        )
    }
}
