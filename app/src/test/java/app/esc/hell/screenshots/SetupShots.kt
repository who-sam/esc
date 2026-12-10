package app.esc.hell.screenshots

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import app.esc.hell.core.crypto.SecurityUtils
import app.esc.hell.core.platform.DeviceHealth
import app.esc.hell.data.EscRepository
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.onboarding.UnlockScreen
import app.esc.hell.ui.setup.PledgeMode
import app.esc.hell.ui.setup.SetupDraft
import app.esc.hell.ui.setup.SetupStep
import app.esc.hell.ui.setup.SetupWizard
import app.esc.hell.ui.state.DeviceHealthState
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Setup wizard renders, one per step, plus the unlock screen. See [ShotHarness] for output names and how to render. */
@RunWith(RobolectricTestRunner::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7, application = android.app.Application::class)
class SetupShots {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val shots = ShotHarness(compose, null)

    private val repository: EscRepository
        get() = EscRepository.getInstance(ApplicationProvider.getApplicationContext())

    private val newUser = EscUiState(onboardingDone = false, protection = ProtectionState())

    private fun device(
        guard: Boolean = true,
        admin: Boolean = true,
        lock: Boolean = true,
        dns: String? = DnsFilter.CLOUDFLARE_FAMILY.hostname,
        battery: Boolean = true,
        notifications: Boolean = true,
        adb: Boolean = false,
        owner: Boolean = false
    ) = DeviceHealth(
        guardOn = guard, adminOn = admin, forceLockGranted = admin, deviceOwner = owner, privateDnsHost = dns,
        batteryUnrestricted = battery, notificationsAllowed = notifications, secureLockScreen = lock,
        adbEnabled = adb, adbWifiEnabled = false, vpnActive = false, guardOnShortcut = false,
        hibernationExempt = false, extraProfiles = 0, otherBrowsers = emptySet(), hiddenBrowsers = emptySet(),
        checkedAtMs = 0L
    )

    private fun render(name: String, long: Boolean = false, content: @Composable () -> Unit) =
        shots.render(name, tallDp = if (long) 1600 else null, settleMs = 2_000, content = content)

    private fun wizard(
        name: String,
        step: SetupStep,
        device: DeviceHealth,
        state: EscUiState = newUser,
        long: Boolean = false,
        tweak: SetupDraft.() -> Unit = {}
    ) = render(name, long) {
        val health = remember { DeviceHealthState.preview(device, state.protection) }
        val draft = remember {
            SetupDraft(step = step.ordinal, why = "", reasons = emptyList(), phone = "").apply(tweak)
        }
        SetupWizard(repository, state, health, draft, onFinished = {}, onExit = {})
    }

    @Test fun s01_welcome() = wizard("setup_01_welcome", SetupStep.WELCOME, device())

    @Test fun s02_why() = wizard("setup_02_why", SetupStep.WHY, device(), long = true) {
        why = "I want my evenings back, and to be someone my family can count on."
        reasons = listOf("Sleep before midnight")
        phone = "+44 7700 900123"
    }

    @Test fun s03_pledge() = wizard("setup_03_pledge", SetupStep.PLEDGE, device())

    @Test fun s03b_pledge_typed() = wizard("setup_03b_pledge_typed", SetupStep.PLEDGE, device()) {
        pledgeMode = PledgeMode.TYPE
        typedPledge = "I promise"
    }

    @Test fun s04_checklist() = wizard(
        "setup_04_checklist", SetupStep.CHECKLIST,
        device(guard = false, lock = false, battery = false, notifications = false, adb = true), long = true
    )

    @Test fun s04b_checklist_done() = wizard("setup_04b_checklist_done", SetupStep.CHECKLIST, device(), long = true)

    @Test fun s05_dns() = wizard("setup_05_dns", SetupStep.DNS, device(dns = null), long = true)

    @Test fun s06_locks() = wizard("setup_06_locks", SetupStep.LOCKS, device(), long = true)

    @Test fun s07_code() {
        val code = repository.pendingFriendCode()
        wizard("setup_07_code", SetupStep.CODE, device(), long = true) {
            readback = SecurityUtils.normalizeFriendCode(code).takeLast(4)
            oneTimeCodes = List(10) { SecurityUtils.generateOneTimeCode() }
        }
    }

    @Test fun s08_lockdown() = wizard("setup_08_lockdown", SetupStep.LOCKDOWN, device(), long = true)

    @Test fun s09_confirm() = wizard("setup_09_confirm", SetupStep.CONFIRM, device(lock = false), long = true)

    @Test fun s09b_confirm_ready() = wizard("setup_09b_confirm_ready", SetupStep.CONFIRM, device())

    @Test fun s10_test_drive() = wizard("setup_10_test_drive", SetupStep.TEST_DRIVE, device()) {
        activated = true
        testBaseline = 0
    }

    @Test fun s11_done() = wizard("setup_11_done", SetupStep.DONE, device()) { activated = true }

    @Test fun s12_unlock() = render("unlock") { UnlockScreen(onUnlocked = {}) }
}
