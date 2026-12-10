package app.esc.hell.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.esc.hell.data.EscRepository
import app.esc.hell.model.EscUiState
import app.esc.hell.model.LifetimeTotals
import app.esc.hell.model.ProtectionState
import app.esc.hell.service.OverlayAlertKind
import app.esc.hell.service.OverlayPayload
import app.esc.hell.ui.moments.CheckInSheet
import app.esc.hell.ui.moments.MilestoneScreen
import app.esc.hell.ui.moments.SlipReflectScreen
import app.esc.hell.ui.overlay.NoticeOverlayScreen
import app.esc.hell.ui.overlay.NoticeStats
import app.esc.hell.ui.urge.UrgeFlow
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Urge helper, slip reflection, milestone, check-in and notice overlay renders. See [ShotHarness] for output names and how to render. */
@RunWith(RobolectricTestRunner::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7, application = android.app.Application::class)
class MomentsShots {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val shots = ShotHarness(compose, null)

    private val repository: EscRepository
        get() = EscRepository.getInstance(ApplicationProvider.getApplicationContext())

    private val now = System.currentTimeMillis()
    private val day = 24L * 60 * 60 * 1000

    private val state = EscUiState(
        onboardingDone = true,
        lifetime = LifetimeTotals(trackedSinceMs = now - 40 * day, completedCleanMs = 12 * day, urgesResisted = 17, pagesClosed = 40),
        protection = ProtectionState(
            active = true,
            activatedAtMs = now - 40 * day,
            hasFriendCode = true,
            cleanSinceMs = now - 12 * day,
            whyNote = "I want my evenings back, and to be someone my family can count on.",
            reasons = listOf("Sleep before midnight.", "Be present with the kids."),
            friendPhone = "+44 7700 900123"
        )
    )

    private fun render(
        name: String,
        long: Boolean = false,
        dialog: Boolean = false,
        interact: () -> Unit = {},
        content: @Composable () -> Unit
    ) = shots.render(name, tallDp = if (long) 1600 else null, screen = dialog, interact = interact, content = content)

    private fun click(text: String) {
        val node = compose.onNodeWithText(text)
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    @Test fun a_urgeHub() = render("urge_hub", long = true) { UrgeFlow(repository, state, onClose = {}) }

    @Test fun b_urgeBreathe() = render("urge_breathe", interact = {
        click("Breathe for a minute")
        compose.mainClock.advanceTimeBy(1_500)
    }) { UrgeFlow(repository, state, onClose = {}) }

    @Test fun c_urgeRideOut() = render("urge_ride_out", interact = { click("Ride it out") }) {
        UrgeFlow(repository, state, onClose = {})
    }

    @Test fun d_urgeSwap() = render("urge_swap", interact = {
        click("Do something else")
        click("Drink a full glass of water, slowly.")
    }) { UrgeFlow(repository, state, onClose = {}) }

    @Test fun d2_urgeDhikr() = render("urge_dhikr", interact = {
        click("Remember Allah")
        click("0")
        click("1")
    }) { UrgeFlow(repository, state, onClose = {}) }

    @Test fun e_urgeDone() = render("urge_done", interact = {
        compose.mainClock.advanceTimeBy(21_000)
        compose.waitForIdle()
        click("It passed")
    }) { UrgeFlow(repository, state, onClose = {}) }

    @Test fun f_urgeEmpty() = render("urge_hub_minimal") {
        UrgeFlow(repository, EscUiState(onboardingDone = true), onClose = {})
    }

    @Test fun g_slipReflect() {
        // The slip screen reads the repository itself: seed it with the protected fixture.
        repository.showStateForTest(state)
        render("slip", long = true) { SlipReflectScreen(repository, onDone = {}) }
    }

    @Test fun h_slipSaved() = render("slip_saved", interact = { click("Save and start again") }) {
        SlipReflectScreen(repository, onDone = {})
    }

    @Test fun i_milestone() = render("milestone_7") { MilestoneScreen(days = 7, onDone = {}) }

    @Test fun j_milestoneYear() = render("milestone_365") { MilestoneScreen(days = 365, onDone = {}) }

    @Test fun k_checkIn() = render("checkin", dialog = true) { CheckInSheet(repository, state, onDone = {}) }

    @Test fun l_noticeContent() = render("notice_content") {
        NoticeOverlayScreen(
            payload = OverlayPayload(
                packageName = "app.esc.hell",
                appLabel = "esc",
                alertKind = OverlayAlertKind.CONTENT_BLOCKED,
                alertTitle = "Not this one",
                alertReason = app.esc.hell.service.GuardNotices.BLOCKED_TEXT
            ),
            onDismiss = {},
            stats = NoticeStats(cleanDays = 12, urgesRidden = 17)
        )
    }

    @Test fun m_noticeTamper() = render("notice_tamper") {
        NoticeOverlayScreen(
            payload = OverlayPayload(
                packageName = "app.esc.hell",
                appLabel = "esc",
                alertKind = OverlayAlertKind.NOTICE,
                alertTitle = "This setting is locked",
                alertReason = "Protection is on, so Chrome stays filtered."
            ),
            onDismiss = {},
            stats = NoticeStats(cleanDays = 0, urgesRidden = 0)
        )
    }
}
