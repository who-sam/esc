package app.esc.hell.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import app.esc.hell.core.platform.DeviceHealth
import app.esc.hell.data.EscRepository
import app.esc.hell.model.CheckIn
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.EscUiState
import app.esc.hell.model.LifetimeTotals
import app.esc.hell.model.ProtectionGap
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.home.HomeTab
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
import java.time.LocalDate

/** Home tab renders: protected, a fresh streak with a hard stop running, off, and 2x font. See [ShotHarness] for output names and how to render. */
@RunWith(RobolectricTestRunner::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7, application = android.app.Application::class)
class HomeShots {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val shots = ShotHarness(compose, null)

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
        slipCount = 2,
        whyNote = "I want my evenings back, and to be someone my family can count on.",
        reasons = listOf("Sleep properly again", "Be present with Sam"),
        dnsFilter = DnsFilter.CLOUDFLARE_FAMILY
    )

    private val onState = EscUiState(
        onboardingDone = true,
        protection = activeProtection,
        checkIns = listOf(CheckIn(LocalDate.now().toString(), pledgedAtMs = now - 3 * hour)),
        gaps = listOf(ProtectionGap(now - 20 * hour, now - 18 * hour + 15 * 60 * 1000)),
        lifetime = LifetimeTotals(trackedSinceMs = now - 60 * day, completedCleanMs = 18 * day)
    )

    private val freshState = EscUiState(
        onboardingDone = true,
        protection = ProtectionState(
            active = true, activatedAtMs = now - 3 * hour, hasFriendCode = true, cleanSinceMs = now - 3 * hour,
            panicUntilMs = now + 2 * hour + 14 * 60 * 1000
        ),
        lifetime = LifetimeTotals(trackedSinceMs = now - 3 * hour)
    )

    private val offState = EscUiState(onboardingDone = true)

    private fun render(name: String, long: Boolean = false, fontScale: Float = 1f, content: @Composable () -> Unit) =
        shots.render(name, tallDp = if (long) 2200 else null, fontScale = fontScale, content = content)

    @Composable
    private fun Home(state: EscUiState, device: DeviceHealth) = HomeTab(
        repo = repository,
        state = state,
        health = DeviceHealthState.preview(device, state.protection),
        onOpenUrge = {}, onOpenProtection = {}, onOpenSetup = {}, onOpenCheckIn = {}, onSlip = {}
    )

    @Test fun b_homeOnLong() = render("home_on", long = true) { Home(onState, device(dns = false)) }

    @Test fun c_homeFresh() = render("home_fresh", long = true) { Home(freshState, device()) }

    @Test fun d_homeOff() = render("home_off") { Home(offState, device(guard = false, dns = false)) }

    @Test fun e_homeOnFont2() = render("home_on_font2", long = true, fontScale = 2f) { Home(onState, device(dns = false)) }
}
