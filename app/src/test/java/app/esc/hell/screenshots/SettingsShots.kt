package app.esc.hell.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import app.esc.hell.core.platform.DeviceHealth
import app.esc.hell.data.EscRepository
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ProtectionState
import app.esc.hell.model.ReminderPrefs
import app.esc.hell.model.ThemePreference
import app.esc.hell.ui.protection.HowEscProtectsSheet
import app.esc.hell.ui.settings.SettingsScreen
import app.esc.hell.ui.settings.UpdateSheet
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

/** Settings renders, including the update gate and the how-esc-works sheet. See [ShotHarness] for output names and how to render. */
@RunWith(RobolectricTestRunner::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7, application = android.app.Application::class)
class SettingsShots {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val shots = ShotHarness(compose, null)

    private val repository: EscRepository
        get() = EscRepository.getInstance(ApplicationProvider.getApplicationContext())

    private val now = System.currentTimeMillis()
    private val day = 24L * 60 * 60 * 1000

    private fun device(admin: Boolean = true, secure: Boolean = true, notifications: Boolean = true) = DeviceHealth(
        guardOn = true, adminOn = admin, forceLockGranted = admin, deviceOwner = false,
        privateDnsHost = DnsFilter.CLOUDFLARE_FAMILY.hostname,
        batteryUnrestricted = true, notificationsAllowed = notifications, secureLockScreen = secure,
        adbEnabled = false, adbWifiEnabled = false, vpnActive = false, guardOnShortcut = false,
        hibernationExempt = true, extraProfiles = 0, otherBrowsers = emptySet(), hiddenBrowsers = emptySet(),
        checkedAtMs = now
    )

    private val onState = EscUiState(
        onboardingDone = true,
        protection = ProtectionState(
            active = true, activatedAtMs = now - 40 * day, hasFriendCode = true, cleanSinceMs = now - 23 * day,
            dnsFilter = DnsFilter.CLOUDFLARE_FAMILY
        ),
        reminders = ReminderPrefs(morningPledge = true, morningHour = 8)
    )

    private val unlockedState = onState.copy(
        protection = onState.protection.copy(looseWindowUntilMs = now + 14 * 60 * 1000)
    )

    private val offState = EscUiState(
        onboardingDone = true,
        requireDeviceUnlock = false,
        themePreference = ThemePreference.BRUTALIST_DARK,
        reminders = ReminderPrefs(eveningCheckIn = true, eveningHour = 21, ongoingStatus = true)
    )

    private fun render(
        name: String,
        long: Boolean = false,
        fontScale: Float = 1f,
        screen: Boolean = false,
        content: @Composable () -> Unit
    ) = shots.render(name, tallDp = if (long) (if (fontScale > 1f) 4400 else 2200) else null, fontScale = fontScale, screen = screen, content = content)

    @Composable
    private fun Settings(state: EscUiState, device: DeviceHealth) = SettingsScreen(
        repo = repository,
        state = state,
        health = DeviceHealthState.preview(device, state.protection),
        onBack = {}
    )

    @Test fun b_settingsOnLong() = render("settings_on", long = true) { Settings(onState, device()) }

    @Test fun c_settingsOffLong() = render("settings_off", long = true) {
        Settings(offState, device(admin = false, secure = false, notifications = false))
    }

    @Test fun d_settingsFont2() = render("settings_font2", long = true, fontScale = 2f) { Settings(onState, device()) }

    @Test fun e_updateGate() = render("update_gate", screen = true) { UpdateSheet(repository, onState, onDismiss = {}) }

    @Test fun f_updateUnlocked() = render("update_unlocked", screen = true) { UpdateSheet(repository, unlockedState, onDismiss = {}) }

    @Test fun g_howEscWorks() = render("how_esc_works", screen = true) {
        HowEscProtectsSheet(onState.protection, app.esc.hell.domain.ProtectionHealth.from(device(), onState.protection), now, onDismiss = {})
    }
}
