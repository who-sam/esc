package app.esc.hell.screenshots

import android.appwidget.AppWidgetManager
import android.graphics.Color
import android.os.Bundle
import android.os.Looper
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import app.esc.hell.core.surface.EscWidgetProvider
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ProtectionState
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the home-screen widget (the real RemoteViews layout) at its common sizes, light and
 * dark, on a neutral wallpaper. Output: app/build/outputs/roborazzi/widget_*.png
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7, application = android.app.Application::class)
class WidgetShots {

    private val now = System.currentTimeMillis()

    private val on = EscUiState(
        protection = ProtectionState(active = true, activatedAtMs = now - 23 * ProtectionState.DAY_MS, cleanSinceMs = now - 23 * ProtectionState.DAY_MS - 3_600_000L)
    )
    private val off = EscUiState()

    @Test fun widgetLight() = shoot("light", night = false)
    @Test fun widgetDark() = shoot("dark", night = true)

    private fun shoot(suffix: String, night: Boolean) {
        RuntimeEnvironment.setQualifiers(if (night) "+night" else "+notnight")
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val density = activity.resources.displayMetrics.density
        fun px(dp: Int) = (dp * density).toInt()

        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (night) Color.rgb(32, 36, 44) else Color.rgb(176, 190, 204))
            setPadding(px(16), px(16), px(16), px(16))
        }
        // (state, width dp, height dp): a 2x1 cell on a phone, a compact 2x1, a 4x1 stretch, and protection off.
        listOf(Triple(on, 200, 64), Triple(on, 140, 64), Triple(on, 330, 72), Triple(off, 200, 64), Triple(off, 140, 64)).forEach { (state, w, h) ->
            val options = Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w) }
            val frame = FrameLayout(activity)
            val view = EscWidgetProvider.render(activity, state, options).apply(activity, frame)
            frame.addView(view, FrameLayout.LayoutParams(px(w), px(h)))
            column.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = px(16) })
        }
        activity.setContentView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        shadowOf(Looper.getMainLooper()).idle()
        column.captureRoboImage("build/outputs/roborazzi/widget_$suffix.png")
        RuntimeEnvironment.setQualifiers(RobolectricDeviceQualifiers.Pixel7)
    }
}
