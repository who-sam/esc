package app.esc.hell.data

import android.content.Context
import android.content.SharedPreferences
import app.esc.hell.core.platform.deviceProtectedContext
import app.esc.hell.model.AppLockRule
import app.esc.hell.model.BlockSchedule
import app.esc.hell.model.DailyStat
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.ProtectionState
import app.esc.hell.model.FocusSession
import app.esc.hell.model.StrictnessMode
import app.esc.hell.model.ThemePreference
import org.json.JSONArray
import org.json.JSONObject

/**
 * Direct-Boot safe storage backed by Device-Protected SharedPreferences.
 */
class EscStorage(context: Context) {
    private val prefs: SharedPreferences =
        context.deviceProtectedContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getPinHash(): String? = prefs.getString(KEY_PIN_HASH, null)

    fun setPinHash(hash: String) {
        prefs.edit().putString(KEY_PIN_HASH, hash).commit()
    }

    fun isProtectionEnabled(): Boolean = prefs.getBoolean(KEY_PROTECTION_ENABLED, true)

    fun setProtectionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PROTECTION_ENABLED, enabled).apply()
    }

    fun isAntiTamperEnabled(): Boolean = prefs.getBoolean(KEY_ANTI_TAMPER, false)

    fun isOnboardingDone(): Boolean = prefs.getBoolean(KEY_ONBOARDING_DONE, false)

    fun setOnboardingDone(done: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).apply()
    }

    fun getPinFailedAttempts(): Int = prefs.getInt(KEY_PIN_FAILS, 0)

    fun getPinLockedUntil(): Long = prefs.getLong(KEY_PIN_LOCKED_UNTIL, 0L)

    fun setPinLockout(failedAttempts: Int, lockedUntil: Long) {
        prefs.edit()
            .putInt(KEY_PIN_FAILS, failedAttempts)
            .putLong(KEY_PIN_LOCKED_UNTIL, lockedUntil)
            .apply()
    }

    fun setAntiTamperEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ANTI_TAMPER, enabled).apply()
    }

    fun getPinGraceMinutes(): Int = prefs.getInt(KEY_PIN_GRACE_MINUTES, 0)

    fun setPinGraceMinutes(minutes: Int) {
        prefs.edit().putInt(KEY_PIN_GRACE_MINUTES, minutes.coerceAtLeast(0)).apply()
    }

    fun getThemePreference(): ThemePreference =
        ThemePreference.fromName(prefs.getString(KEY_THEME, ThemePreference.SYSTEM.name))

    fun setThemePreference(pref: ThemePreference) {
        prefs.edit().putString(KEY_THEME, pref.name).apply()
    }

    fun shouldShowSystemApps(): Boolean = prefs.getBoolean(KEY_SHOW_SYSTEM_APPS, false)

    fun setShowSystemApps(show: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_SYSTEM_APPS, show).apply()
    }

    fun getTotalSessionsCompleted(): Int = prefs.getInt(KEY_TOTAL_SESSIONS_COMPLETED, 0)

    fun setTotalSessionsCompleted(count: Int) {
        prefs.edit().putInt(KEY_TOTAL_SESSIONS_COMPLETED, count).apply()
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
        customWords = prefs.getStringSet(KEY_PROT_WORDS, emptySet())?.toSet() ?: emptySet()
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
            .commit()
    }

    fun getFriendCodeHash(): String? = prefs.getString(KEY_PROT_CODE_HASH, null)

    fun setFriendCodeHash(hash: String?) {
        prefs.edit().apply { if (hash == null) remove(KEY_PROT_CODE_HASH) else putString(KEY_PROT_CODE_HASH, hash) }.commit()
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

    fun loadActiveSession(): FocusSession? {
        val raw = prefs.getString(KEY_ACTIVE_SESSION, null) ?: return null
        return try {
            val obj = JSONObject(raw)
            FocusSession(
                id = obj.getString("id"),
                label = obj.optString("label", "FOCUS ESCAPE"),
                startEpochMs = obj.getLong("start"),
                endEpochMs = obj.getLong("end"),
                strictness = StrictnessMode.fromName(obj.optString("strictness")),
                targetPackages = obj.optJSONArray("pkgs").toStringSet(),
                applyToAllLockedApps = obj.optBoolean("allLocked", true)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun saveActiveSession(session: FocusSession?) {
        if (session == null) {
            prefs.edit().remove(KEY_ACTIVE_SESSION).commit()
            return
        }
        val obj = JSONObject().apply {
            put("id", session.id)
            put("label", session.label)
            put("start", session.startEpochMs)
            put("end", session.endEpochMs)
            put("strictness", session.strictness.name)
            put("pkgs", JSONArray(session.targetPackages.toList()))
            put("allLocked", session.applyToAllLockedApps)
        }
        prefs.edit().putString(KEY_ACTIVE_SESSION, obj.toString()).commit()
    }

    fun loadAppLockRules(): Map<String, AppLockRule> {
        val raw = prefs.getString(KEY_APP_RULES, null) ?: return emptyMap()
        return try {
            val arr = JSONArray(raw)
            buildMap {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val pkg = o.getString("pkg")
                    val mode = StrictnessMode.fromName(o.optString("mode"))
                    // Per-app permanent rules only allow PIN or FRICTION to prevent accidental permanent bricking
                    val safeMode = if (mode == StrictnessMode.STRICT) StrictnessMode.FRICTION else mode
                    put(pkg, AppLockRule(pkg, safeMode))
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveAppLockRules(rules: Map<String, AppLockRule>) {
        val arr = JSONArray()
        rules.values.forEach { rule ->
            arr.put(JSONObject().apply {
                put("pkg", rule.packageName)
                put("mode", rule.strictness.name)
            })
        }
        prefs.edit().putString(KEY_APP_RULES, arr.toString()).apply()
    }

    fun loadSchedules(): List<BlockSchedule> {
        if (!prefs.contains(KEY_SCHEDULES_SEEDED)) {
            val defaults = defaultSeedSchedules()
            saveSchedules(defaults)
            prefs.edit().putBoolean(KEY_SCHEDULES_SEEDED, true).apply()
            return defaults
        }
        val raw = prefs.getString(KEY_SCHEDULES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        BlockSchedule(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            startMinuteOfDay = o.getInt("startMin"),
                            endMinuteOfDay = o.getInt("endMin"),
                            daysOfWeek = o.optJSONArray("days").toIntSet(),
                            strictness = StrictnessMode.fromName(o.optString("strictness")),
                            targetPackages = o.optJSONArray("pkgs").toStringSet(),
                            applyToAllLockedApps = o.optBoolean("allLocked", true),
                            enabled = o.optBoolean("enabled", false)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveSchedules(schedules: List<BlockSchedule>) {
        val arr = JSONArray()
        schedules.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("startMin", s.startMinuteOfDay)
                put("endMin", s.endMinuteOfDay)
                put("days", JSONArray(s.daysOfWeek.sorted()))
                put("strictness", s.strictness.name)
                put("pkgs", JSONArray(s.targetPackages.toList()))
                put("allLocked", s.applyToAllLockedApps)
                put("enabled", s.enabled)
            })
        }
        prefs.edit().putString(KEY_SCHEDULES, arr.toString()).apply()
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
                            blockedCount = o.optInt("blocked", 0),
                            splitScreenBlockedCount = o.optInt("splitBlocked", 0),
                            focusMinutesCompleted = o.optInt("focusMin", 0),
                            walkAwayCount = o.optInt("walkAway", 0),
                            frictionUnlockCount = o.optInt("frictionUnlock", 0),
                            urgesResisted = o.optInt("urges", 0),
                            contentBlockedCount = o.optInt("contentBlocked", 0)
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
                put("blocked", stat.blockedCount)
                put("splitBlocked", stat.splitScreenBlockedCount)
                put("focusMin", stat.focusMinutesCompleted)
                put("walkAway", stat.walkAwayCount)
                put("frictionUnlock", stat.frictionUnlockCount)
                put("urges", stat.urgesResisted)
                put("contentBlocked", stat.contentBlockedCount)
            })
        }
        prefs.edit().putString(KEY_DAILY_STATS, arr.toString()).apply()
    }

    private fun defaultSeedSchedules(): List<BlockSchedule> = listOf(
        BlockSchedule(
            id = "seed_deep_work",
            name = "Deep work",
            startMinuteOfDay = 9 * 60,
            endMinuteOfDay = 17 * 60,
            daysOfWeek = setOf(1, 2, 3, 4, 5),
            strictness = StrictnessMode.STRICT,
            targetPackages = emptySet(),
            applyToAllLockedApps = true,
            enabled = false
        ),
        BlockSchedule(
            id = "seed_night_detox",
            name = "Night wind-down",
            startMinuteOfDay = 23 * 60,
            endMinuteOfDay = 7 * 60,
            daysOfWeek = setOf(1, 2, 3, 4, 5, 6, 7),
            strictness = StrictnessMode.FRICTION,
            targetPackages = emptySet(),
            applyToAllLockedApps = true,
            enabled = false
        )
    )

    private fun JSONArray?.toStringSet(): Set<String> {
        if (this == null) return emptySet()
        return buildSet {
            for (i in 0 until length()) {
                val value = optString(i)
                if (value.isNotBlank()) add(value)
            }
        }
    }

    private fun JSONArray?.toIntSet(): Set<Int> {
        if (this == null) return emptySet()
        return buildSet {
            for (i in 0 until length()) {
                add(optInt(i))
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "esc_device_protected_prefs"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PROTECTION_ENABLED = "protection_enabled"
        private const val KEY_ANTI_TAMPER = "anti_tamper_enabled"
        private const val KEY_PIN_GRACE_MINUTES = "pin_grace_minutes"
        private const val KEY_THEME = "theme_pref"
        private const val KEY_SHOW_SYSTEM_APPS = "show_system_apps"
        private const val KEY_ACTIVE_SESSION = "active_focus_session"
        private const val KEY_APP_RULES = "app_lock_rules"
        private const val KEY_SCHEDULES = "block_schedules"
        private const val KEY_SCHEDULES_SEEDED = "schedules_seeded_v1"
        private const val KEY_DAILY_STATS = "daily_stats"
        private const val KEY_TOTAL_SESSIONS_COMPLETED = "total_sessions_completed"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_PIN_FAILS = "pin_failed_attempts"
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
        private const val KEY_CODE_FAILS = "code_failed_attempts"
        private const val KEY_CODE_LOCKED_UNTIL = "code_locked_until"
        private const val KEY_HIDDEN_PACKAGES = "do_hidden_packages"
        private const val KEY_PIN_LOCKED_UNTIL = "pin_locked_until"
    }
}
