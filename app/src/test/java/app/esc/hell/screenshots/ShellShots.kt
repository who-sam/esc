package app.esc.hell.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import app.esc.hell.core.platform.DeviceHealth
import app.esc.hell.data.EscRepository
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.EscUiState
import app.esc.hell.model.LifetimeTotals
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.shell.EscShell
import app.esc.hell.ui.shell.MainScaffold
import app.esc.hell.ui.shell.MainTab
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

/** Shell renders: top bar and status pill states, the tab bar, and the root shell. See [ShotHarness] for output names and how to render. */
@RunWith(RobolectricTestRunner::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7, application = android.app.Application::class)
class ShellShots {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val shots = ShotHarness(compose, "shell")

    private val repository: EscRepository
        get() = EscRepository.getInstance(ApplicationProvider.getApplicationContext())

    private val now = System.currentTimeMillis()
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour

    private fun device(guard: Boolean = true, dns: Boolean = true) = DeviceHealth(
        guardOn = guard, adminOn = true, forceLockGranted = true, deviceOwner = false,
        privateDnsHost = if (dns) DnsFilter.CLOUDFLARE_FAMILY.hostname else null,
        batteryUnrestricted = true, notificationsAllowed = true, secureLockScreen = true,
        adbEnabled = false, adbWifiEnabled = false, vpnActive = false, guardOnShortcut = false,
        hibernationExempt = true, extraProfiles = 0, otherBrowsers = emptySet(), hiddenBrowsers = emptySet(),
        checkedAtMs = now
    )

    private val activeProtection = ProtectionState(
        active = true,
        activatedAtMs = now - 60 * day,
        hasFriendCode = true,
        cleanSinceMs = now - 23 * day - 4 * hour,
        longestStreakMs = 31 * day,
        whyNote = "I want my evenings back.",
        dnsFilter = DnsFilter.CLOUDFLARE_FAMILY
    )

    private val onState = EscUiState(
        onboardingDone = true,
        requireDeviceUnlock = false,
        protection = activeProtection,
        lastCelebratedMilestoneDays = 14,
        lifetime = LifetimeTotals(trackedSinceMs = now - 60 * day, completedCleanMs = 18 * day)
    )

    private val offState = EscUiState(onboardingDone = true, requireDeviceUnlock = false)

    private fun render(name: String, fontScale: Float = 1f, interact: () -> Unit = {}, content: @Composable () -> Unit) =
        shots.render(name, fontScale = fontScale, settleMs = 2_000, interact = interact, content = content)

    @Composable
    private fun Scaffold(state: EscUiState, health: DeviceHealthState, tab: MainTab = MainTab.HOME) = MainScaffold(
        repo = repository,
        state = state,
        health = health,
        tab = tab,
        onTab = {},
        onOpenSettings = {},
        onOpenUrge = {},
        onOpenSetup = {},
        onOpenCheckIn = {},
        onSlip = {}
    )

    // --- Renders ---------------------------------------------------------------------------------

    @Test fun a_protected() = render("protected") {
        Scaffold(onState, DeviceHealthState.preview(device(), activeProtection))
    }

    @Test fun b_attention() = render("attention") {
        Scaffold(onState, DeviceHealthState.preview(device(dns = false), activeProtection), MainTab.PROTECTION)
    }

    @Test fun c_off() = render("off") {
        Scaffold(offState, DeviceHealthState.preview(device(guard = false, dns = false), ProtectionState()))
    }

    @Test fun e_attentionFontScale2() = render("attention_fs2", fontScale = 2f) {
        Scaffold(onState, DeviceHealthState.preview(device(dns = false), activeProtection))
    }

    /** The shell probes the (Robolectric) phone on a background thread: wait for it so both themes show the same verdict. */
    private fun waitForProbe() {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline &&
            compose.onAllNodesWithText("Checking", substring = true, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        ) {
            Thread.sleep(20)
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
    }

    @Test fun f_shell() = render("root", interact = ::waitForProbe) {
        EscShell(
            repo = repository,
            state = onState,
            launchRequest = null,
            onLaunchRequestHandled = {},
            isChangingConfigurations = { false },
            onExitApp = {}
        )
    }
}
