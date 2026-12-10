package app.esc.hell.core.surface

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import app.esc.hell.R
import app.esc.hell.core.platform.escRepository
import app.esc.hell.core.surface.EscLaunch.Destination
import app.esc.hell.core.watchdog.EscBackground
import app.esc.hell.model.EscUiState

/**
 * The 2x1 home-screen widget: the current streak, and an "Urge help" button that opens the urge
 * flow straight away (no unlock gate). Plain RemoteViews, so it needs no dependency.
 *
 * The host never polls it (updatePeriodMillis = 0). EscBackground calls [updateAll] when the
 * streak day, protection or the hard stop change, and the watchdog job does it while protection
 * is on.
 */
class EscWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        EscBackground.start(context)
        val state = context.escRepository().state.value
        ids.forEach { id -> manager.updateAppWidget(id, render(context, state, manager.getAppWidgetOptions(id))) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        manager.updateAppWidget(id, render(context, context.escRepository().state.value, options))
    }

    companion object {
        /** Below this width the caption shortens to fit next to the button. */
        private const val COMPACT_WIDTH_DP = 180

        /** Re-renders every placed widget from [state]. Cheap when none are placed. */
        fun updateAll(context: Context, state: EscUiState) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = runCatching { manager.getAppWidgetIds(ComponentName(context, EscWidgetProvider::class.java)) }.getOrNull()
            if (ids == null || ids.isEmpty()) return
            ids.forEach { id ->
                runCatching { manager.updateAppWidget(id, render(context, state, manager.getAppWidgetOptions(id))) }
            }
        }

        internal fun render(context: Context, state: EscUiState, options: Bundle?): RemoteViews {
            val compact = (options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0)
                .let { it in 1 until COMPACT_WIDTH_DP }
            val content = WidgetContent.from(state, System.currentTimeMillis(), compact)
            return RemoteViews(context.packageName, R.layout.widget_urge).apply {
                setTextViewText(R.id.widget_count, content.count)
                // The growth accent is for the streak only; "esc" while off stays in ink.
                setTextColor(R.id.widget_count, context.getColor(if (content.isStreak) R.color.widget_growth else R.color.widget_ink))
                setTextViewText(R.id.widget_caption, content.caption)
                setViewVisibility(R.id.widget_caption, if (content.caption.isEmpty()) View.GONE else View.VISIBLE)
                setContentDescription(R.id.widget_info, content.spoken)
                // Narrow placements keep the button short so the streak stays readable.
                setTextViewText(R.id.widget_urge, if (compact) "Help" else context.getString(R.string.widget_urge_label))
                val pad = ((if (compact) 14 else 18) * context.resources.displayMetrics.density).toInt()
                setViewPadding(R.id.widget_urge, pad, 0, pad, 0)
                setContentDescription(R.id.widget_urge, "Urge help. Opens esc's urge tools.")
                setOnClickPendingIntent(R.id.widget_info, EscLaunch.pendingIntent(context, Destination.HOME, 570))
                setOnClickPendingIntent(R.id.widget_urge, EscLaunch.pendingIntent(context, Destination.URGE, 571))
            }
        }
    }
}

/** The widget's text, kept apart from RemoteViews so it is easy to test. */
internal data class WidgetContent(val count: String, val caption: String, val spoken: String, val isStreak: Boolean = false) {
    companion object {
        fun from(state: EscUiState, now: Long, compact: Boolean): WidgetContent {
            val p = state.protection
            if (!p.active) {
                return WidgetContent(
                    count = "esc",
                    caption = "Off",
                    spoken = "esc. Protection is off. Opens esc."
                )
            }
            val days = p.currentStreakDays(now)
            val unit = if (days == 1) "day" else "days"
            return WidgetContent(
                count = days.toString(),
                caption = if (compact) unit else "$unit clean",
                spoken = "$days $unit clean. Opens esc.",
                isStreak = true
            )
        }
    }
}
