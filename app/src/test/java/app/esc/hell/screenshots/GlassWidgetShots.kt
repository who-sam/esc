package app.esc.hell.screenshots

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Looper
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import app.esc.hell.core.surface.ActionsWidget
import app.esc.hell.core.surface.DhikrWidget
import app.esc.hell.core.surface.ShieldWidget
import app.esc.hell.core.surface.VerseWidget
import app.esc.hell.core.surface.WeekWidget
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ProtectionState
import app.esc.hell.model.SlipEntry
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
 * Renders the verse, dhikr, week, protection and quick-action widgets (their real RemoteViews)
 * on a colourful wallpaper, light and dark. Output: app/build/outputs/roborazzi/widgets_glass_*.png
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7, application = android.app.Application::class)
class GlassWidgetShots {

    private val now = System.currentTimeMillis()
    private val day = ProtectionState.DAY_MS

    private val on = EscUiState(
        protection = ProtectionState(active = true, activatedAtMs = now - 40 * day, cleanSinceMs = now - 5 * day - 3_600_000L, longestStreakMs = 21 * day),
        slips = listOf(SlipEntry(atMs = now - 5 * day - 7_200_000L))
    )

    @Test fun glassLight() = shoot("light", night = false)
    @Test fun glassDark() = shoot("dark", night = true)

    private fun options(h: Int) = Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h) }

    private fun shoot(suffix: String, night: Boolean) {
        RuntimeEnvironment.setQualifiers(if (night) "+night" else "+notnight")
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val density = activity.resources.displayMetrics.density
        fun px(dp: Int) = (dp * density).toInt()

        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                if (night) intArrayOf(Color.rgb(20, 40, 70), Color.rgb(90, 30, 60), Color.rgb(20, 60, 50))
                else intArrayOf(Color.rgb(250, 190, 120), Color.rgb(120, 170, 230), Color.rgb(150, 210, 160))
            )
            setPadding(px(12), px(12), px(12), px(12))
        }
        fun row(vararg items: Triple<RemoteViews, Int, Int>) {
            val r = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            items.forEach { (views, w, h) ->
                val frame = FrameLayout(activity)
                frame.addView(views.apply(activity, frame), FrameLayout.LayoutParams(px(w), px(h)))
                r.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = px(12) })
            }
            column.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = px(12) })
        }
        val ctx: Context = activity
        row(Triple(VerseWidget.views(ctx, options(180)), 340, 180))
        row(Triple(DhikrWidget.views(ctx), 164, 170), Triple(ShieldWidget.views(ctx, true, listOf(true, true, false)), 164, 170))
        row(Triple(WeekWidget.views(ctx, on, options(76), now), 340, 76))
        row(Triple(WeekWidget.views(ctx, on, options(130), now), 340, 130))
        row(Triple(ActionsWidget.views(ctx, pledged = false), 340, 84))
        row(Triple(ActionsWidget.views(ctx, pledged = true), 340, 84))
        row(Triple(ShieldWidget.views(ctx, true, listOf(true, true, true)), 164, 170), Triple(ShieldWidget.views(ctx, false, listOf(false, true, true)), 164, 170))
        activity.setContentView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        shadowOf(Looper.getMainLooper()).idle()
        column.captureRoboImage("build/outputs/roborazzi/widgets_glass_$suffix.png")
        RuntimeEnvironment.setQualifiers(RobolectricDeviceQualifiers.Pixel7)
    }
}
