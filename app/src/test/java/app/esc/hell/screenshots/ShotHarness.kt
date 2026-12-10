@file:OptIn(ExperimentalRoborazziApi::class)

package app.esc.hell.screenshots

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import app.esc.hell.model.ThemePreference
import app.esc.hell.ui.theme.EscTheme
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment

/**
 * The shared screenshot harness. Every render is made twice, in the light and the dark theme, and
 * written to `app/build/outputs/roborazzi/<prefix>_<name>[_long]_<light|dark>.png`.
 *
 * Screenshot tests are opt-in (see app/build.gradle.kts); render them all with
 *   ./gradlew recordRoborazziDebug --tests 'app.esc.hell.screenshots.*'
 *
 * The compose clock is advanced by hand: with auto-advance, infinite animations keep the test from
 * ever going idle. For the same reason, avoid performScrollTo in `interact`.
 */
internal class ShotHarness(private val compose: ComposeTestRule, private val prefix: String? = null) {

    /**
     * @param tallDp renders in a window this many dp tall (file name gets `_long`), so a whole
     *   scrolling screen fits; null keeps the Pixel 7 size.
     * @param screen captures the whole screen, including dialogs and bottom sheets in their own windows.
     */
    fun render(
        name: String,
        tallDp: Int? = null,
        fontScale: Float = 1f,
        screen: Boolean = false,
        settleMs: Long = 2_500,
        interact: () -> Unit = {},
        content: @Composable () -> Unit
    ) {
        for ((suffix, pref) in listOf("light" to ThemePreference.PAPER_LIGHT, "dark" to ThemePreference.BRUTALIST_DARK)) {
            if (tallDp != null) RuntimeEnvironment.setQualifiers("+h${tallDp}dp")
            compose.mainClock.autoAdvance = false
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            controller.get().setContent {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                    EscTheme(themePreference = pref) {
                        Box(Modifier.fillMaxSize().background(EscTheme.colors.background)) { content() }
                    }
                }
            }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            interact()
            compose.mainClock.advanceTimeBy(settleMs)
            compose.waitForIdle()
            val base = listOfNotNull(prefix, name).joinToString("_")
            val file = "build/outputs/roborazzi/$base${if (tallDp != null) "_long" else ""}_$suffix.png"
            if (screen) captureScreenRoboImage(file) else compose.onRoot().captureRoboImage(file)
            controller.pause().stop().destroy()
            if (tallDp != null) RuntimeEnvironment.setQualifiers(RobolectricDeviceQualifiers.Pixel7)
        }
    }
}
