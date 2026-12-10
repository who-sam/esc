@file:OptIn(ExperimentalRoborazziApi::class)

package app.esc.hell.screenshots

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import app.esc.hell.ui.theme.PreviewButtonsAndBanners
import app.esc.hell.ui.theme.PreviewConfirmDialog
import app.esc.hell.ui.theme.PreviewControls
import app.esc.hell.ui.theme.PreviewGrowth
import app.esc.hell.ui.theme.PreviewHealth
import app.esc.hell.ui.theme.PreviewHeroes
import app.esc.hell.ui.theme.PreviewStepScaffold
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the design-system component previews (ui/theme/EscPreviews.kt) in light and dark. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7, application = android.app.Application::class)
class DesignSystemShots {

    @get:Rule
    val compose = createEmptyComposeRule()

    private fun render(name: String, tall: Boolean = true, dialog: Boolean = false, content: @Composable (Boolean) -> Unit) {
        for (dark in listOf(false, true)) {
            if (tall) RuntimeEnvironment.setQualifiers("+h1400dp")
            compose.mainClock.autoAdvance = false
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            controller.get().setContent { content(dark) }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(2_500)
            compose.waitForIdle()
            val file = "build/outputs/roborazzi/ds_${name}_${if (dark) "dark" else "light"}.png"
            if (dialog) captureScreenRoboImage(file) else compose.onRoot().captureRoboImage(file)
            controller.pause().stop().destroy()
            if (tall) RuntimeEnvironment.setQualifiers(RobolectricDeviceQualifiers.Pixel7)
        }
    }

    @Test fun buttons() = render("buttons") { PreviewButtonsAndBanners(it) }
    @Test fun controls() = render("controls") { PreviewControls(it) }
    @Test fun health() = render("health") { PreviewHealth(it) }
    @Test fun heroes() = render("heroes") { PreviewHeroes(it) }
    @Test fun growth() = render("growth") { PreviewGrowth(it) }
    @Test fun step() = render("step", tall = false) { PreviewStepScaffold(it) }
    @Test fun dialog() = render("dialog", tall = false, dialog = true) { PreviewConfirmDialog(it) }
}
