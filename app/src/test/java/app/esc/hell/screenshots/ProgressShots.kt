package app.esc.hell.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.esc.hell.data.EscRepository
import app.esc.hell.model.DailyStat
import app.esc.hell.model.EscUiState
import app.esc.hell.model.LifetimeTotals
import app.esc.hell.model.ProtectionGap
import app.esc.hell.model.ProtectionState
import app.esc.hell.model.SlipEntry
import app.esc.hell.model.SlipTrigger
import app.esc.hell.model.TamperEvent
import app.esc.hell.model.TamperKind
import app.esc.hell.model.UrgeEntry
import app.esc.hell.model.UrgeTool
import app.esc.hell.ui.progress.ProgressTab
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
import java.time.ZoneId

/** Progress tab renders: calendar heatmap, milestones, week chart, all-time stats, patterns and the log. See [ShotHarness] for output names and how to render. */
@RunWith(RobolectricTestRunner::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7, application = android.app.Application::class)
class ProgressShots {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val shots = ShotHarness(compose, null)

    private val repository: EscRepository
        get() = EscRepository.getInstance(ApplicationProvider.getApplicationContext())

    private val now = System.currentTimeMillis()
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    /** [daysAgo] days back, at [h]:[m] local time. */
    private fun at(daysAgo: Int, h: Int, m: Int = 0): Long =
        LocalDate.now().minusDays(daysAgo.toLong()).atTime(h, m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun week(): Map<String, DailyStat> {
        val today = LocalDate.now()
        val closed = listOf(4, 2, 6, 1, 0, 3, 2)
        val urges = listOf(1, 0, 2, 1, 0, 1, 1)
        val tamper = listOf(0, 1, 0, 0, 0, 2, 0)
        return (0..6).associate { i ->
            val d = today.minusDays((6 - i).toLong()).toString()
            d to DailyStat(d, urgesResisted = urges[i], contentBlockedCount = closed[i], tamperBlockedCount = tamper[i])
        }
    }

    private val richState = EscUiState(
        dailyStats = week(),
        onboardingDone = true,
        protection = ProtectionState(
            active = true,
            activatedAtMs = now - 70 * day,
            hasFriendCode = true,
            cleanSinceMs = now - 23 * day - 4 * hour,
            longestStreakMs = 31 * day,
            slipCount = 3
        ),
        slips = listOf(
            SlipEntry(at(56, 23, 40), setOf(SlipTrigger.TIRED, SlipTrigger.LATE_NIGHT)),
            SlipEntry(at(38, 0, 15), setOf(SlipTrigger.LATE_NIGHT)),
            SlipEntry(at(24, 23, 5), setOf(SlipTrigger.LATE_NIGHT, SlipTrigger.ALONE))
        ),
        urgeLog = listOf(
            UrgeEntry(at(20, 23, 12), UrgeTool.BREATHING),
            UrgeEntry(at(15, 22, 50), UrgeTool.RIDE_IT_OUT),
            UrgeEntry(at(11, 23, 30), UrgeTool.BREATHING),
            UrgeEntry(at(6, 23, 45), UrgeTool.CALL_FRIEND),
            UrgeEntry(at(4, 14, 10), UrgeTool.BREATHING),
            UrgeEntry(at(1, 23, 20), UrgeTool.BREATHING),
            UrgeEntry(at(0, 0, 30), null)
        ),
        tamperEvents = listOf(
            TamperEvent(at(9, 21, 3), TamperKind.SAFE_MODE),
            TamperEvent(at(5, 23, 50), TamperKind.OTHER_BROWSER),
            TamperEvent(at(2, 3, 10), TamperKind.GUARD_GAP, "Off for 2h 15m"),
            TamperEvent(at(1, 22, 41), TamperKind.SETTINGS_PAGE),
            TamperEvent(now - 50 * minute, TamperKind.APP_INFO)
        ),
        gaps = listOf(ProtectionGap(at(2, 1, 0), at(2, 3, 15))),
        lifetime = LifetimeTotals(
            trackedSinceMs = now - 70 * day,
            completedCleanMs = 44 * day,
            urgesResisted = 37,
            pagesClosed = 212,
            tamperStopped = 9
        )
    )

    private val freshState = EscUiState(
        onboardingDone = true,
        protection = ProtectionState(active = true, activatedAtMs = now - 3 * hour, hasFriendCode = true, cleanSinceMs = now - 3 * hour),
        lifetime = LifetimeTotals(trackedSinceMs = now - 3 * hour)
    )

    private val offState = EscUiState(onboardingDone = true)

    private fun render(
        name: String,
        long: Boolean = false,
        fontScale: Float = 1f,
        interact: () -> Unit = {},
        content: @Composable () -> Unit
    ) = shots.render(name, tallDp = if (long) 3400 else null, fontScale = fontScale, interact = interact, content = content)

    @Composable
    private fun Progress(state: EscUiState) = ProgressTab(repo = repository, state = state)

    @Test fun b_progressLong() = render("progress", long = true) { Progress(richState) }

    @Test fun c_progressFresh() = render("progress_fresh", long = true) { Progress(freshState) }

    @Test fun d_progressOff() = render("progress_off", long = true) { Progress(offState) }

    @Test fun e_progressFont2() = render("progress_font2", long = true, fontScale = 2f) { Progress(richState) }

    @Test fun f_urgesMetric() = render(
        "progress_urges",
        long = true,
        interact = { compose.onNodeWithText("Urges").performClick() }
    ) { Progress(richState) }
}
