package app.esc.hell.core.surface

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import app.esc.hell.R
import app.esc.hell.core.platform.escRepository
import app.esc.hell.core.surface.EscLaunch.Destination
import app.esc.hell.core.watchdog.EscBackground
import app.esc.hell.domain.Milestones
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ProtectionState

/**
 * The home-screen widget, translucent glass: the current streak, and an "Urge help" button that opens the urge
 * flow straight away (no unlock gate). Plain RemoteViews, so it needs no dependency.
 *
 * Tapping the streak cycles it in place (streak, best streak, time to the next milestone) and
 * tapping the verse shows another one; only "Urge help" (and "Tap to set up" while off) opens esc.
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

    override fun onReceive(context: Context, intent: Intent) {
        val epochDay = LocalDate.now().toEpochDay()
        when (intent.action) {
            ACTION_CYCLE -> WidgetState.nextStreakView(context)
            ACTION_VERSE -> WidgetState.nextVerse(context, epochDay)
            else -> return super.onReceive(context, intent)
        }
        val state = context.escRepository().state.value
        updateAll(context, state)
        if (intent.action == ACTION_VERSE) EscWidgets.update(context, VerseWidget::class.java) { VerseWidget.views(context, it) }
    }

    companion object {
        const val ACTION_CYCLE = "app.esc.hell.widget.STREAK_CYCLE"
        const val ACTION_VERSE = "app.esc.hell.widget.STREAK_VERSE"

        /** Below this width the caption shortens to fit next to the button. */
        private const val COMPACT_WIDTH_DP = 220

        /** From this height the verse of the day shows under the streak. */
        private const val TALL_HEIGHT_DP = 130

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
            // Portrait height is the max; taller placements have room for the verse of the day.
            val height = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0
            val tall = height >= TALL_HEIGHT_DP
            val content = WidgetContent.from(state, System.currentTimeMillis(), compact, WidgetState.streakView(context))
            val verse = if (tall && state.islamicReminders) WidgetState.verse(context, LocalDate.now().toEpochDay()) else null
            return RemoteViews(context.packageName, R.layout.widget_urge).apply {
                setTextViewText(R.id.widget_count, content.count)
                // The growth accent is for the streak only; "esc" while off stays in ink.
                setTextColor(R.id.widget_count, context.getColor(if (content.isStreak) R.color.widget_growth else R.color.widget_ink))
                setImageViewResource(R.id.widget_dot, if (content.isStreak) R.drawable.widget_dot_on else R.drawable.widget_dot_off)
                setTextViewText(R.id.widget_caption, content.caption)
                setContentDescription(R.id.widget_info, content.spoken)
                // Narrow placements keep the button short so the streak stays readable.
                setTextViewText(R.id.widget_urge, if (compact) "Help" else context.getString(R.string.widget_urge_label))
                val pad = ((if (compact) 14 else 18) * context.resources.displayMetrics.density).toInt()
                setViewPadding(R.id.widget_urge, pad, 0, pad, 0)
                setContentDescription(R.id.widget_urge, "Urge help. Opens esc's urge tools.")
                val verseVisibility = if (verse != null) View.VISIBLE else View.GONE
                listOf(R.id.widget_divider, R.id.widget_verse, R.id.widget_cite).forEach { setViewVisibility(it, verseVisibility) }
                if (verse != null) {
                    setTextViewText(R.id.widget_verse, "\u201C${verse.english}\u201D")
                    // About 112dp go to the streak row, divider and citation; each verse line takes ~19dp.
                    setInt(R.id.widget_verse, "setMaxLines", ((height - 112) / 19).coerceIn(2, 8))
                    setTextViewText(R.id.widget_cite, verse.citation)
                    setContentDescription(R.id.widget_verse, "${verse.english} ${verse.citation}. Tap for another verse.")
                    setOnClickPendingIntent(R.id.widget_verse, EscWidgets.broadcast(context, EscWidgetProvider::class.java, ACTION_VERSE, 572))
                }
                val infoTap = if (content.isStreak) EscWidgets.broadcast(context, EscWidgetProvider::class.java, ACTION_CYCLE, 570)
                else EscLaunch.pendingIntent(context, Destination.HOME, 570)
                setOnClickPendingIntent(R.id.widget_info, infoTap)
                // The card's padding does what the streak does; untouched, the launcher would open esc.
                setOnClickPendingIntent(android.R.id.background, infoTap)
                setOnClickPendingIntent(R.id.widget_urge, EscLaunch.pendingIntent(context, Destination.URGE, 571))
            }
        }
    }
}

/**
 * The widget's text, kept apart from RemoteViews so it is easy to test. While protection is on,
 * [from]'s `view` picks the figure: 0 the streak, 1 the best streak, 2 the time to the next
 * milestone (it wraps around, so the widget can just count taps).
 */
internal data class WidgetContent(val count: String, val caption: String, val spoken: String, val isStreak: Boolean = false) {
    companion object {
        const val VIEWS = 3

        fun from(state: EscUiState, now: Long, compact: Boolean, view: Int = 0): WidgetContent {
            val p = state.protection
            if (!p.active) {
                return WidgetContent(
                    count = "esc",
                    caption = if (compact) "Set up" else "Tap to set up",
                    spoken = "esc. Protection is off. Opens esc to set it up."
                )
            }
            val days = p.currentStreakDays(now)
            fun unit(n: Int) = if (n == 1) "day" else "days"
            return when (Math.floorMod(view, VIEWS)) {
                1 -> {
                    val best = (p.bestStreakMs(now) / ProtectionState.DAY_MS).toInt().coerceAtLeast(days)
                    WidgetContent(
                        count = best.toString(),
                        caption = if (compact) "best" else "best streak",
                        spoken = "Best streak $best ${unit(best)}. Tap for the next milestone.",
                        isStreak = true
                    )
                }
                2 -> {
                    val left = Milestones.timeToNextText(p.currentStreakMs(now))
                    val next = Milestones.label(Milestones.nextMilestone(days))
                    WidgetContent(
                        count = left.substringBefore(' '),
                        caption = "${left.substringAfter(' ')} to $next",
                        spoken = "$left to $next. Tap for your streak.",
                        isStreak = true
                    )
                }
                else -> WidgetContent(
                    count = days.toString(),
                    caption = if (compact) unit(days) else "${unit(days)} clean",
                    spoken = "$days ${unit(days)} clean. Tap for your best streak.",
                    isStreak = true
                )
            }
        }
    }
}
