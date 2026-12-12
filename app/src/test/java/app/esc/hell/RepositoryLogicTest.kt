package app.esc.hell

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.data.ActivationBlocker
import app.esc.hell.data.ChangeResult
import app.esc.hell.data.EscClock
import app.esc.hell.data.EscRepository
import app.esc.hell.data.EscStorage
import app.esc.hell.data.PinCheck
import app.esc.hell.data.ProtectionPlatform
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.ExtraLock
import app.esc.hell.model.LooseningChange
import app.esc.hell.model.ProtectionState
import app.esc.hell.model.SlipTrigger
import app.esc.hell.model.TamperKind
import app.esc.hell.model.UrgeTool
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Repository rules, on real (Robolectric) SharedPreferences with a fake clock and platform. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RepositoryLogicTest {

    private class FakeClock(var now: Long = 1_000L * DAY, var elapsed: Long = 1_000_000L, var boot: Int = 7) : EscClock {
        override fun nowMs() = now
        override fun elapsedRealtimeMs() = elapsed
        override fun bootCount() = boot

        /** Time passes with the phone on. */
        fun advance(ms: Long) {
            now += ms
            elapsed += ms
        }

        /** The phone was off for [offMs], then on again for [onMs]. */
        fun reboot(offMs: Long, onMs: Long) {
            now += offMs + onMs
            elapsed = onMs
            boot++
        }
    }

    private class FakePlatform(var owner: Boolean = false, var secure: Boolean = true) : ProtectionPlatform {
        var applied = 0
        var released = 0
        override fun isDeviceOwner() = owner
        override fun isDeviceSecure() = secure
        override fun applyLockdown(protection: ProtectionState) { applied++ }
        override fun releaseLockdown() { released++ }
    }

    private lateinit var prefs: SharedPreferences
    private val clock = FakeClock()
    private val platform = FakePlatform()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        prefs = context.getSharedPreferences("repo-logic-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    private fun newRepo() = EscRepository(EscStorage(prefs), clock, platform)

    private fun activeRepo(): Pair<EscRepository, String> {
        val repo = newRepo()
        val code = SecurityUtils.generateFriendCode()
        assertTrue(repo.activateProtection(code, clock.now))
        return repo to code
    }

    private val p get() = lastRepo!!.state.value.protection
    private var lastRepo: EscRepository? = null

    // --- Storage ---

    @Test
    fun updateFrom20KeepsProtectionAndDropsFocusKeys() {
        prefs.edit().putInt("schema_version", 2).putBoolean("prot_active", true)
            .putString("prot_friend_code_hash", "pbkdf2\$40000\$s\$h").putLong("prot_clean_since", 1234L)
            .putBoolean("prot_block_social_media", true).putString("prot_dns", "CLEANBROWSING")
            .putString("pin_hash", "x").commit()
        val storage = EscStorage(prefs)
        assertEquals(EscStorage.SCHEMA_VERSION, storage.schemaVersion())
        assertFalse(prefs.contains("pin_hash"))
        val p = storage.loadProtection()
        assertTrue(p.active)
        assertTrue(p.hasFriendCode)
        assertEquals(1234L, p.cleanSinceMs)
        assertTrue(p.blockSocialMedia)
        assertEquals(DnsFilter.CLEANBROWSING, p.dnsFilter)
    }

    @Test
    fun updateFrom1xWithoutSchemaKeepsProtection() {
        prefs.edit().putBoolean("prot_active", true).putString("prot_friend_code_hash", "pbkdf2\$40000\$s\$h")
            .putString("session_json", "x").commit()
        val storage = EscStorage(prefs)
        assertFalse(prefs.contains("session_json"))
        assertTrue(storage.loadProtection().active)
        assertTrue(storage.loadProtection().hasFriendCode)
    }

    @Test
    fun logsSurviveARestart() {
        val (repo, _) = activeRepo()
        repo.recordSlip(setOf(SlipTrigger.TIRED), "  late  ", clock.now)
        repo.recordUrge(UrgeTool.BREATHING, clock.now)
        repo.recordTamperEvent(TamperKind.APP_INFO, "", clock.now)
        repo.pledgeToday(clock.now)
        repo.saveCheckIn(mood = 9, urges = -2, note = "ok", now = clock.now)
        repo.setReasons(listOf(" a ", "", "a", "b"))
        repo.setFriendPhone("+1 (555) 010-xyz")
        val again = newRepo().state.value
        assertEquals(setOf(SlipTrigger.TIRED), again.slips.single().triggers)
        assertEquals("late", again.slips.single().note)
        assertEquals(UrgeTool.BREATHING, again.urgeLog.single().helped)
        assertEquals(TamperKind.APP_INFO, again.tamperEvents.single().kind)
        val checkIn = again.checkIns.single()
        assertTrue(checkIn.pledged && checkIn.checkedIn)
        assertEquals(5, checkIn.mood)
        assertEquals(0, checkIn.urges)
        assertEquals(listOf("a", "b"), again.protection.reasons)
        assertEquals("+1 (555) 010-", again.protection.friendPhone)
        assertEquals(1, again.lifetime.urgesResisted)
    }

    // --- D2 ---

    @Test
    fun secureLockIsRequiredToStart() {
        platform.secure = false
        val repo = newRepo()
        val code = SecurityUtils.generateFriendCode()
        assertEquals(ActivationBlocker.NO_SCREEN_LOCK, repo.activationBlocker(code))
        assertFalse(repo.activateProtection(code))
        assertEquals(ActivationBlocker.INVALID_CODE, repo.activationBlocker("ABC"))
        platform.secure = true
        assertNull(runBlocking { repo.startProtection(code) })
        assertTrue(repo.isProtectionActive())
    }

    // --- Codes ---

    @Test
    fun oneTimeCodesAreHashedBurnedAndCounted() = runBlocking {
        val repo = newRepo()
        lastRepo = repo
        val codes = repo.generateOneTimeCodes(10)
        assertEquals(10, codes.size)
        assertEquals(10, codes.toSet().size)
        assertEquals(10, p.oneTimeCodesLeft)
        val stored = EscStorage(prefs).getOneTimeCodeHashes()
        assertEquals(10, stored.size)
        codes.forEach { c ->
            assertTrue(SecurityUtils.looksLikeOneTimeCode(c))
            val raw = SecurityUtils.normalizeFriendCode(c)
            assertTrue(stored.none { it.contains(raw) })
            assertFalse(prefs.all.values.any { it.toString().contains(raw) })
        }

        repo.activateProtection(SecurityUtils.generateFriendCode(), clock.now)
        assertFalse(repo.hasLooseWindow(clock.now))
        assertEquals(PinCheck.Ok, repo.redeemOneTimeCode(codes[3].lowercase()))
        assertEquals(9, p.oneTimeCodesLeft)
        assertTrue(repo.hasLooseWindow(clock.now))
        assertTrue(repo.isUpdateAllowed(clock.now))
        // Burned: the same code fails now.
        assertTrue(repo.redeemOneTimeCode(codes[3]) is PinCheck.Wrong)
        // While protection is on, minting new codes needs the friend code.
        assertTrue(repo.generateOneTimeCodes(10).isEmpty())
        assertEquals(5, repo.generateOneTimeCodes(5, authorized = true).size)
        assertEquals(5, p.oneTimeCodesLeft)
        clock.advance(ProtectionState.LOOSE_WINDOW_MS)
        assertFalse(repo.hasLooseWindow(clock.now))
    }

    @Test
    fun friendCodeUnlocksLooseningWithoutBurningAnything() = runBlocking {
        val (repo, code) = activeRepo()
        lastRepo = repo
        assertTrue(repo.unlockLoosening("wrong") is PinCheck.Wrong)
        assertEquals(PinCheck.Ok, repo.unlockLoosening(code))
        assertTrue(repo.hasLooseWindow(clock.now))
    }

    @Test
    fun lockoutIsPersisted() {
        val (repo, _) = activeRepo()
        repeat(4) { assertTrue(repo.checkFriendCode("nope", clock.now) is PinCheck.Wrong) }
        assertTrue(repo.checkFriendCode("nope", clock.now) is PinCheck.LockedOut)
        val again = newRepo()
        assertTrue(again.codeLockout.value.remainingMs(clock.now) > 0)
        assertTrue(again.checkFriendCode("nope", clock.now) is PinCheck.LockedOut)
    }

    // --- Panic ---

    @Test
    fun panicOnlyExtends() {
        val repo = newRepo()
        lastRepo = repo
        val h = 60 * 60 * 1000L
        assertFalse(repo.startPanicLockdown(2 * h, clock.now))
        assertTrue(repo.startPanicLockdown(3 * h, clock.now))
        assertEquals(clock.now + 3 * h, p.panicUntilMs)
        assertTrue(repo.startPanicLockdown(1 * h, clock.now))
        assertEquals(clock.now + 3 * h, p.panicUntilMs)
        assertTrue(repo.startPanicLockdown(24 * h, clock.now))
        assertEquals(clock.now + 24 * h, p.panicUntilMs)
        assertTrue(p.effectiveBlockAllBrowsers(clock.now))
        assertFalse(p.effectiveBlockAllBrowsers(clock.now + 24 * h))
    }

    // --- Heartbeat ---

    @Test
    fun guardSilenceWhileProtectedIsAGap() {
        val (repo, _) = activeRepo()
        lastRepo = repo
        val min = 60_000L
        clock.advance(min)
        assertNull(repo.heartbeat(clock.now))
        clock.advance(30 * min)
        val gap = repo.heartbeat(clock.now)
        assertNotNull(gap)
        assertEquals(30 * min, gap!!.durationMs)
        assertEquals(gap, repo.state.value.gaps.single())
        assertEquals(TamperKind.GUARD_GAP, repo.state.value.tamperEvents.last().kind)

        // The screen went off: a quiet night is not a gap.
        repo.heartbeat(clock.now, screenOn = false)
        clock.advance(8 * 60 * min)
        assertNull(repo.heartbeat(clock.now))

        // A new process picks up where the last persisted heartbeat left off.
        clock.advance(20 * min)
        assertNotNull(newRepo().heartbeat(clock.now))
    }

    @Test
    fun switchingThePhoneOffIsNotAGap() {
        val (repo, _) = activeRepo()
        lastRepo = repo
        val min = 60_000L
        clock.advance(min)
        assertNull(repo.heartbeat(clock.now))
        // Shut down with the screen on (no "screen off" first), off all night, on again for 2 minutes.
        clock.reboot(offMs = 8 * 60 * min, onMs = 2 * min)
        assertNull(newRepo().heartbeat(clock.now))
        assertTrue(lastRepo!!.state.value.gaps.isEmpty() && newRepo().state.value.gaps.isEmpty())

        // The guard only came back 20 minutes after this boot: those 20 minutes are a gap.
        clock.reboot(offMs = 60 * min, onMs = 20 * min)
        val late = newRepo().heartbeat(clock.now)
        assertNotNull(late)
        assertEquals(20 * min, late!!.durationMs)
    }

    @Test
    fun anExtraBootInBetweenKeepsTheWholeGap() {
        val (repo, _) = activeRepo()
        lastRepo = repo
        val min = 60_000L
        assertNull(repo.heartbeat(clock.now))
        // Two boots since the last heartbeat (one of them into safe mode, where esc doesn't run).
        clock.reboot(offMs = min, onMs = 30 * min)
        clock.reboot(offMs = min, onMs = 2 * min)
        val gap = newRepo().heartbeat(clock.now)
        assertNotNull(gap)
        assertEquals(34 * min, gap!!.durationMs)
    }

    @Test
    fun clockMovedWhileEscWasNotRunningIsCompensated() {
        val (repo, _) = activeRepo()
        lastRepo = repo
        repo.tickMonotonic(clock.now)
        val clean = repo.state.value.protection.cleanSinceMs
        // The process is gone; the clock is moved back a day; a new process starts in the same boot.
        clock.now -= DAY
        val fresh = newRepo()
        assertEquals(clean - DAY, fresh.state.value.protection.cleanSinceMs)
        // Nothing moved: a later start shifts nothing.
        assertEquals(clean - DAY, newRepo().state.value.protection.cleanSinceMs)
    }

    @Test
    fun noGapWhileProtectionIsOff() {
        val repo = newRepo()
        repo.heartbeat(clock.now)
        clock.advance(5 * 60 * 60_000L)
        assertNull(repo.heartbeat(clock.now))
        assertTrue(repo.state.value.gaps.isEmpty())
    }

    // --- 7-day wait (D6) ---

    @Test
    fun exitNeedsWallAndPhoneOnTime() {
        val (repo, _) = activeRepo()
        lastRepo = repo
        repo.requestFallbackExit(clock.now)
        // Phone off for 6 days, then on for 1: the wall clock says 7 days, the counter says 1.
        clock.reboot(offMs = 6 * DAY, onMs = DAY)
        repo.tickMonotonic(clock.now)
        assertFalse(p.isExitReady(clock.now))
        assertFalse(repo.deactivateProtection(codeVerified = false))
        clock.advance(6 * DAY - 1)
        repo.tickMonotonic(clock.now)
        assertFalse(p.isExitReady(clock.now))
        clock.advance(1)
        repo.tickMonotonic(clock.now)
        assertTrue(p.isExitReady(clock.now))
        assertTrue(repo.deactivateProtection(codeVerified = false))
        assertFalse(repo.isProtectionActive())
        assertEquals(1, platform.released)
    }

    @Test
    fun movingTheClockDoesNotShortenTimers() {
        val (repo, _) = activeRepo()
        lastRepo = repo
        repo.requestFallbackExit(clock.now)
        repo.startPanicLockdown(ProtectionState.PANIC_DURATIONS_MS.first(), clock.now)
        val readyAt = p.exitReadyAtMs()
        val panicUntil = p.panicUntilMs
        clock.now += 3 * DAY // moved forward by hand, no time passed
        repo.onWallClockChanged()
        assertEquals(readyAt + 3 * DAY, p.exitReadyAtMs())
        assertEquals(panicUntil + 3 * DAY, p.panicUntilMs)
    }

    // --- Loosening (D5) ---

    @Test
    fun looseningNeedsApprovalOrADay() {
        val (repo, _) = activeRepo()
        lastRepo = repo
        assertEquals(ChangeResult.Applied, repo.changeCustomWords(setOf("alpha", "bravo")))
        assertEquals(ChangeResult.NeedsApproval, repo.changeCustomWords(setOf("alpha")))
        assertEquals(ChangeResult.Applied, repo.changeExtraLock(ExtraLock.SOCIAL_MEDIA, true))
        assertEquals(ChangeResult.NeedsApproval, repo.changeExtraLock(ExtraLock.SOCIAL_MEDIA, false))
        assertTrue(repo.changeDnsFilter(DnsFilter.CLOUDFLARE_FAMILY) is ChangeResult.Unavailable)

        val scheduled = repo.requestLoosening(LooseningChange.RemoveWords(setOf("bravo")), clock.now)
        assertEquals(ChangeResult.Scheduled(clock.now + DAY), scheduled)
        // Asking again doesn't restart the timer.
        clock.advance(DAY / 2)
        assertEquals(scheduled, repo.requestLoosening(LooseningChange.RemoveWords(setOf("bravo")), clock.now))
        assertEquals(1, p.pendingLoosening.size)
        clock.advance(DAY / 2 - 1)
        repo.tickMonotonic(clock.now)
        assertEquals(setOf("alpha", "bravo"), p.customWords)
        clock.advance(1)
        repo.tickMonotonic(clock.now)
        assertEquals(setOf("alpha"), p.customWords)
        assertTrue(p.pendingLoosening.isEmpty())

        // Approved by the friend: instant.
        assertEquals(ChangeResult.Applied, repo.changeExtraLock(ExtraLock.SOCIAL_MEDIA, false, authorized = true))
        // A request can be withdrawn.
        val id = (repo.requestLoosening(LooseningChange.ExtraLockOff(ExtraLock.APP_STORES), clock.now) as ChangeResult.Scheduled).let {
            p.pendingLoosening.single().id
        }
        repo.cancelLooseningRequest(id)
        assertTrue(p.pendingLoosening.isEmpty())
    }

    @Test
    fun ownerCanChangeDnsWithApproval() {
        platform.owner = true
        val (repo, _) = activeRepo()
        lastRepo = repo
        assertEquals(ChangeResult.NeedsApproval, repo.changeDnsFilter(DnsFilter.CLOUDFLARE_FAMILY))
        repo.openLooseWindow(clock.now)
        assertEquals(ChangeResult.Applied, repo.changeDnsFilter(DnsFilter.CLOUDFLARE_FAMILY))
        assertEquals(DnsFilter.CLOUDFLARE_FAMILY, p.dnsFilter)
        assertTrue(platform.applied > 0)
    }

    @Test
    fun socialChoiceKeepingOpenIsLooseningClosingIsInstant() {
        val (repo, _) = activeRepo()
        lastRepo = repo
        // Lock off: the choice doesn't loosen anything yet.
        assertEquals(ChangeResult.Applied, repo.changeSocialKeptOpen(setOf("telegram", "nonsense")))
        assertEquals(setOf("telegram"), p.socialKeptOpen)
        assertEquals(ChangeResult.Applied, repo.changeExtraLock(ExtraLock.SOCIAL_MEDIA, true))
        // Lock on: closing more is instant, keeping more open needs approval.
        assertEquals(ChangeResult.Applied, repo.changeSocialKeptOpen(emptySet()))
        assertEquals(ChangeResult.NeedsApproval, repo.changeSocialKeptOpen(setOf("reddit")))
        assertTrue(p.socialKeptOpen.isEmpty())

        val change = LooseningChange.KeepSocialOpen(setOf("reddit"))
        assertEquals(ChangeResult.Scheduled(clock.now + DAY), repo.requestLoosening(change, clock.now))
        assertEquals(change, EscStorage(prefs).loadProtection().pendingLoosening.single().change)
        clock.advance(DAY)
        repo.tickMonotonic(clock.now)
        assertEquals(setOf("reddit"), p.socialKeptOpen)

        // The hard stop closes every platform, kept-open ones too.
        assertTrue(p.socialKeptOpenNow(clock.now).contains("reddit"))
        assertTrue(p.copy(panicUntilMs = clock.now + DAY).socialKeptOpenNow(clock.now).isEmpty())

        // The friend's approval applies at once.
        assertEquals(ChangeResult.Applied, repo.changeSocialKeptOpen(setOf("reddit", "x"), authorized = true))
        // And the choice survives a restart.
        assertEquals(setOf("reddit", "x"), EscStorage(prefs).loadProtection().socialKeptOpen)
    }

    @Test
    fun everythingIsFreeWhileProtectionIsOff() {
        val repo = newRepo()
        lastRepo = repo
        repo.changeCustomWords(setOf("alpha"))
        assertEquals(ChangeResult.Applied, repo.changeCustomWords(emptySet()))
        assertEquals(ChangeResult.Applied, repo.changeDnsFilter(DnsFilter.CLOUDFLARE_FAMILY))
        assertEquals(ChangeResult.Applied, repo.requestLoosening(LooseningChange.ExtraLockOff(ExtraLock.APP_STORES), clock.now))
    }

    // --- Slips and lifetime ---

    @Test
    fun slipKeepsLifetimeCleanTime() {
        val (repo, _) = activeRepo()
        lastRepo = repo
        clock.advance(10 * DAY)
        repo.recordSlip(setOf(SlipTrigger.BORED), "", clock.now)
        val s = repo.state.value
        assertEquals(10 * DAY, s.lifetime.completedCleanMs)
        assertEquals(10 * DAY, s.protection.longestStreakMs)
        assertEquals(0L, s.protection.currentStreakMs(clock.now))
        assertEquals(1, s.protection.slipCount)
        assertTrue(s.lifetime.trackedSinceMs in 1 until clock.now)
        clock.advance(2 * DAY)
        assertEquals(12 * DAY, s.lifetime.cleanMs(s.protection, clock.now))
    }

    @Test
    fun milestoneCelebrationNeverGoesDown() {
        val repo = newRepo()
        repo.markMilestoneCelebrated(7)
        repo.markMilestoneCelebrated(3)
        assertEquals(7, newRepo().state.value.lastCelebratedMilestoneDays)
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
