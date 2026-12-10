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
            // A busy two-tone wallpaper, so the glass's translucency shows.
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                if (night) intArrayOf(Color.rgb(20, 40, 70), Color.rgb(90, 30, 60), Color.rgb(20, 60, 50))
                else intArrayOf(Color.rgb(250, 190, 120), Color.rgb(120, 170, 230), Color.rgb(150, 210, 160))
            )
            setPadding(px(16), px(16), px(16), px(16))
        }
        // (state, width dp, height dp): a 2x1 cell on a phone, a compact 2x1, a 4x1 stretch, a 4x2 with
        // the verse of the day, protection off, and a 4x2 with Islamic reminders off.
        listOf(
            Triple(on, 200, 76), Triple(on, 140, 76), Triple(on, 330, 80), Triple(on, 330, 170), Triple(on.copy(), 330, 220),
            Triple(off, 200, 76), Triple(off.copy(islamicReminders = false), 330, 170)
        ).forEach { (state, w, h) ->
            val options = Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h)
            }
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
