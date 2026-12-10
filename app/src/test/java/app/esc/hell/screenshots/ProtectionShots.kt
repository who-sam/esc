package app.esc.hell.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.esc.hell.core.platform.DeviceHealth
import app.esc.hell.data.EscRepository
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ExtraLock
import app.esc.hell.model.LooseningChange
import app.esc.hell.model.LooseningRequest
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.protection.DeviceOwnerSheet
import app.esc.hell.ui.protection.DnsStepsSheet
import app.esc.hell.ui.protection.ExitSheet
import app.esc.hell.ui.protection.HowEscProtectsSheet
import app.esc.hell.ui.protection.LooseningSheet
import app.esc.hell.ui.protection.OneTimeCodesSheet
import app.esc.hell.ui.protection.PanicSheet
import app.esc.hell.ui.protection.ProtectionTab
import app.esc.hell.ui.protection.WordsSheet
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

/** Protection tab renders and its sheets, including 2x font. See [ShotHarness] for output names and how to render. */
@RunWith(RobolectricTestRunner::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7, application = android.app.Application::class)
class ProtectionShots {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val shots = ShotHarness(compose, "protection")

    private val repository: EscRepository
        get() = EscRepository.getInstance(ApplicationProvider.getApplicationContext())

    private val now = System.currentTimeMillis()
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour

    private fun device(
        guard: Boolean = true,
        dns: Boolean = true,
        owner: Boolean = false,
        battery: Boolean = true,
        adb: Boolean = false
    ) = DeviceHealth(
        guardOn = guard, adminOn = true, forceLockGranted = true, deviceOwner = owner,
        privateDnsHost = if (dns) DnsFilter.CLEANBROWSING.hostname else null,
        batteryUnrestricted = battery, notificationsAllowed = true, secureLockScreen = true,
        adbEnabled = adb, adbWifiEnabled = false, vpnActive = false, guardOnShortcut = false,
        hibernationExempt = true, extraProfiles = 0, otherBrowsers = setOf("org.example.browser"), hiddenBrowsers = emptySet(),
        checkedAtMs = now
    )

    private val active = ProtectionState(
        active = true,
        activatedAtMs = now - 40 * day,
        hasFriendCode = true,
        cleanSinceMs = now - 23 * day,
        blockAppStores = true,
        customWords = setOf("example", "late night", "someone"),
        oneTimeCodesLeft = 7,
        pendingLoosening = listOf(
            LooseningRequest(now - 5 * hour, LooseningChange.RemoveWords(setOf("someone")), now - 5 * hour)
        )
    )

    private val onState = EscUiState(onboardingDone = true, protection = active)
    private val fullState = EscUiState(
        onboardingDone = true,
        protection = active.copy(pendingLoosening = emptyList(), panicUntilMs = now + 2 * hour + 14 * 60_000, looseWindowUntilMs = now + 11 * 60_000)
    )
    private val waitState = EscUiState(
        onboardingDone = true,
        protection = active.copy(pendingLoosening = emptyList(), exitRequestedAtMs = now - 3 * day - 5 * hour, friendPhone = "+1 555 0100")
    )
    private val offState = EscUiState(onboardingDone = true)

    private fun render(
        name: String,
        long: Boolean = false,
        screen: Boolean = false,
        fontScale: Float = 1f,
        interact: () -> Unit = {},
        content: @Composable () -> Unit
    ) = shots.render(name, tallDp = if (long) (if (fontScale > 1f) 5000 else 2400) else null, fontScale = fontScale, screen = screen, interact = interact, content = content)

    @Composable
    private fun Tab(state: EscUiState, device: DeviceHealth) = ProtectionTab(
        repo = repository,
        state = state,
        health = DeviceHealthState.preview(device, state.protection),
        onOpenSetup = {}
    )

    private fun health(state: EscUiState, device: DeviceHealth) = DeviceHealthState.preview(device, state.protection)

    // --- Tab ---

    @Test fun a_tabAttention() = render("tab_attention", long = true) { Tab(onState, device(dns = false, battery = false)) }

    @Test fun b_tabFull() = render("tab_full", long = true) { Tab(fullState, device(owner = true)) }

    @Test fun c_tabOff() = render("tab_off", long = true) { Tab(offState, device(guard = false, dns = false)) }

    @Test fun d_tabWait() = render("tab_wait") { Tab(waitState, device()) }

    @Test fun e_tabFont2() = render("tab_font2", long = true, fontScale = 2f) { Tab(onState, device(dns = false, adb = true)) }

    // --- Sheets ---

    @Test fun g_words() = render("sheet_words", screen = true) {
        WordsSheet(repository, active, now, onNeedsApproval = {}, onDismiss = {})
    }

    @Test fun h_dnsSteps() = render("sheet_dns", screen = true) {
        DnsStepsSheet(repository, active, device(dns = false), onDismiss = {})
    }

    @Test fun i_ownerSteps() = render("sheet_owner", screen = true) {
        DeviceOwnerSheet(active, health(onState, device()), onDismiss = {})
    }

    @Test fun j_ownerOn() = render("sheet_owner_on", screen = true) {
        DeviceOwnerSheet(active, health(onState, device(owner = true)), onDismiss = {})
    }

    @Test fun k_exitCode() = render("sheet_exit", screen = true) { ExitSheet(repository, active, onDismiss = {}) }

    @Test fun l_exitSentence() = render(
        "sheet_exit_sentence",
        screen = true,
        interact = { compose.onNodeWithText("Start the 7-day wait…").performClick() }
    ) { ExitSheet(repository, active, onDismiss = {}) }

    @Test fun m_oneTimeCodes() = render("sheet_otc", screen = true) { OneTimeCodesSheet(repository, active, onDismiss = {}) }

    @Test fun n_loosen() = render("sheet_loosen", screen = true) {
        LooseningSheet(repository, onState, LooseningChange.ExtraLockOff(ExtraLock.APP_STORES), onDismiss = {}, onDone = {})
    }

    @Test fun o_panic() = render("sheet_panic", screen = true) { PanicSheet(repository, onState, onDismiss = {}) }

    @Test fun p_panicRunning() = render("sheet_panic_running", screen = true) { PanicSheet(repository, fullState, onDismiss = {}) }

    @Test fun q_how() = render("sheet_how", screen = true) {
        HowEscProtectsSheet(active, health(onState, device(dns = false)).health, now, onDismiss = {})
    }
}
