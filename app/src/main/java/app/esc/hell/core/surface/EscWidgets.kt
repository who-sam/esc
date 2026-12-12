package app.esc.hell.core.surface

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import app.esc.hell.R
import app.esc.hell.core.platform.escRepository
import app.esc.hell.core.platform.isAccessibilityServiceEnabled
import app.esc.hell.core.platform.isDeviceAdminActive
import app.esc.hell.core.platform.privateDnsHost
import app.esc.hell.core.surface.EscLaunch.Destination
import app.esc.hell.core.watchdog.EscBackground
import app.esc.hell.domain.DayStatus
import app.esc.hell.domain.Faith
import app.esc.hell.domain.Verse
import app.esc.hell.domain.Milestones
import app.esc.hell.domain.Patterns
import app.esc.hell.model.DnsFilter
import app.esc.hell.model.EscUiState
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.progress.trackedSinceMs
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * esc's glass home-screen widgets besides the streak widget ([EscWidgetProvider]): the verse of
 * the day, a dhikr counter, this week, protection at a glance and quick actions.
 *
 * Taps act in place wherever they can (next verse, count, cycle the figures, pledge, re-check):
 * each goes to the widget's own receiver as a broadcast, which updates its state and re-renders.
 * Only labelled buttons open esc (urge help, protection, "Open esc", and "Tap to fix / set up").
 *
 * None is polled by the host (updatePeriodMillis = 0). EscBackground calls [updateAll] when the
 * streak day, protection, the day or the faith setting change; the guard check refreshes them too.
 */
object EscWidgets {

    /** Re-renders every placed esc widget from [state]. Cheap when none are placed. */
    fun updateAll(context: Context, state: EscUiState) {
        EscWidgetProvider.updateAll(context, state)
        update(context, VerseWidget::class.java) { VerseWidget.views(context, it) }
        update(context, DhikrWidget::class.java) { DhikrWidget.views(context) }
        update(context, WeekWidget::class.java) { WeekWidget.views(context, state, it) }
        update(context, ShieldWidget::class.java) { ShieldWidget.views(context, state) }
        update(context, ActionsWidget::class.java) { ActionsWidget.views(context, state) }
    }

    internal fun update(context: Context, cls: Class<out AppWidgetProvider>, render: (Bundle?) -> RemoteViews) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = runCatching { manager.getAppWidgetIds(ComponentName(context, cls)) }.getOrNull()
        if (ids == null || ids.isEmpty()) return
        ids.forEach { id -> runCatching { manager.updateAppWidget(id, render(manager.getAppWidgetOptions(id))) } }
    }

    /** The placement's portrait height in dp, or 0 when unknown. */
    internal fun Bundle?.heightDp(): Int = this?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0

    /** A tap that stays on the home screen: an explicit broadcast to [cls] with [action]. */
    internal fun broadcast(context: Context, cls: Class<out AppWidgetProvider>, action: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            code,
            Intent(context, cls).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}

/**
 * What the widgets show between taps: the verse offset (reset each day, so the day starts on the
 * verse of the day) and which figure the streak and week widgets show. Device-protected storage,
 * so taps work before the first unlock too.
 */
internal object WidgetState {
    private const val PREFS = "widget_state"
    private const val KEY_VERSE_DAY = "verse_day"
    private const val KEY_VERSE_OFFSET = "verse_offset"
    private const val KEY_STREAK_VIEW = "streak_view"
    private const val KEY_WEEK_VIEW = "week_view"

    private fun prefs(context: Context) =
        context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** How many verses past the verse of the day [epochDay] the widgets are; 0 on a new day. */
    fun verseOffset(context: Context, epochDay: Long): Int {
        val p = prefs(context)
        return if (p.getLong(KEY_VERSE_DAY, Long.MIN_VALUE) == epochDay) p.getInt(KEY_VERSE_OFFSET, 0).coerceAtLeast(0) else 0
    }

    fun nextVerse(context: Context, epochDay: Long) {
        val next = (verseOffset(context, epochDay) + 1) % Faith.ALL.size
        prefs(context).edit().putLong(KEY_VERSE_DAY, epochDay).putInt(KEY_VERSE_OFFSET, next).apply()
    }

    /** The verse the widgets show on [epochDay]. */
    fun verse(context: Context, epochDay: Long): Verse = Faith.verseOfTheDay(epochDay + verseOffset(context, epochDay))

    fun streakView(context: Context): Int = prefs(context).getInt(KEY_STREAK_VIEW, 0).coerceAtLeast(0)
    fun nextStreakView(context: Context) = prefs(context).edit().putInt(KEY_STREAK_VIEW, streakView(context) + 1).apply()

    fun weekView(context: Context): Int = prefs(context).getInt(KEY_WEEK_VIEW, 0).coerceAtLeast(0)
    fun nextWeekView(context: Context) = prefs(context).edit().putInt(KEY_WEEK_VIEW, weekView(context) + 1).apply()
}

/** Shared plumbing: render on update and on resize, and keep the background work running. */
abstract class GlassWidgetProvider : AppWidgetProvider() {

    protected abstract fun render(context: Context, state: EscUiState, options: Bundle?): RemoteViews

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        EscBackground.start(context)
        val state = context.escRepository().state.value
        ids.forEach { id -> runCatching { manager.updateAppWidget(id, render(context, state, manager.getAppWidgetOptions(id))) } }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        runCatching { manager.updateAppWidget(id, render(context, context.escRepository().state.value, options)) }
    }
}

/** The verse of the day in Arabic, its meaning and reference. Tapping shows another verse, in place. */
class VerseWidget : GlassWidgetProvider() {
    override fun render(context: Context, state: EscUiState, options: Bundle?) = views(context, options)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_NEXT) return super.onReceive(context, intent)
        WidgetState.nextVerse(context, LocalDate.now().toEpochDay())
        EscWidgets.update(context, VerseWidget::class.java) { views(context, it) }
        // The streak widget shows the same verse when tall.
        EscWidgetProvider.updateAll(context, context.escRepository().state.value)
    }

    companion object {
        const val ACTION_NEXT = "app.esc.hell.widget.VERSE_NEXT"

        fun views(context: Context, options: Bundle?, today: LocalDate = LocalDate.now()): RemoteViews {
            val offset = WidgetState.verseOffset(context, today.toEpochDay())
            val verse = WidgetState.verse(context, today.toEpochDay())
            // Short placements keep the Arabic and the reference; the meaning needs the room.
            val height = with(EscWidgets) { options.heightDp() }
            val roomy = height == 0 || height >= 150
            return RemoteViews(context.packageName, R.layout.widget_verse).apply {
                setTextViewText(R.id.widget_verse_ar, verse.arabic)
                setTextViewText(R.id.widget_verse_en, "“${verse.english}”")
                setViewVisibility(R.id.widget_verse_en, if (roomy) View.VISIBLE else View.GONE)
                setInt(R.id.widget_verse_ar, "setMaxLines", if (roomy) 3 else 2)
                setTextViewText(R.id.widget_verse_cite, verse.citation)
                setTextViewText(R.id.widget_verse_header, if (offset == 0) context.getString(R.string.widget_verse_header) else "Another verse")
                setContentDescription(
                    R.id.widget_root,
                    (if (offset == 0) "Verse of the day" else "Another verse") + ", ${verse.citation}: ${verse.english} Tap for another verse."
                )
                setOnClickPendingIntent(R.id.widget_root, EscWidgets.broadcast(context, VerseWidget::class.java, ACTION_NEXT, 575))
            }
        }
    }
}

/**
 * A dhikr counter on the home screen. Tapping the bead counts; at the phrase's target it moves to
 * the next phrase. Tapping the phrase skips to the next one; Reset sets the count back to 0.
 */
class DhikrWidget : GlassWidgetProvider() {
    override fun render(context: Context, state: EscUiState, options: Bundle?) = views(context)

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TAP -> DhikrCount.tap(context)
            ACTION_NEXT -> DhikrCount.next(context)
            ACTION_RESET -> DhikrCount.reset(context)
            else -> return super.onReceive(context, intent)
        }
        EscWidgets.update(context, DhikrWidget::class.java) { views(context) }
    }

    companion object {
        const val ACTION_TAP = "app.esc.hell.widget.DHIKR_TAP"
        const val ACTION_NEXT = "app.esc.hell.widget.DHIKR_NEXT"
        const val ACTION_RESET = "app.esc.hell.widget.DHIKR_RESET"

        fun views(context: Context): RemoteViews {
            val (index, count) = DhikrCount.read(context)
            val dhikr = Faith.DHIKR[index]
            return RemoteViews(context.packageName, R.layout.widget_dhikr).apply {
                setTextViewText(R.id.widget_dhikr_ar, dhikr.arabic)
                setTextViewText(R.id.widget_dhikr_en, dhikr.english)
                setTextViewText(R.id.widget_dhikr_count, count.toString())
                setTextViewText(R.id.widget_dhikr_of, "of ${dhikr.target}")
                setContentDescription(R.id.widget_dhikr_bead, "Count. $count of ${dhikr.target}: ${dhikr.english}")
                setContentDescription(R.id.widget_dhikr_phrase, "${dhikr.english} Tap for the next phrase.")
                // The whole card counts, like a tasbih; a tap anywhere unhandled would make the launcher open esc.
                setOnClickPendingIntent(R.id.widget_root, EscWidgets.broadcast(context, DhikrWidget::class.java, ACTION_TAP, 580))
                setOnClickPendingIntent(R.id.widget_dhikr_bead, EscWidgets.broadcast(context, DhikrWidget::class.java, ACTION_TAP, 580))
                setOnClickPendingIntent(R.id.widget_dhikr_phrase, EscWidgets.broadcast(context, DhikrWidget::class.java, ACTION_NEXT, 581))
                setOnClickPendingIntent(R.id.widget_dhikr_reset, EscWidgets.broadcast(context, DhikrWidget::class.java, ACTION_RESET, 582))
            }
        }
    }
}

/** The widget counter's phrase and count, kept in device-protected storage so it works before unlock. */
internal object DhikrCount {
    private const val PREFS = "widget_dhikr"
    private const val KEY_INDEX = "index"
    private const val KEY_COUNT = "count"

    private fun prefs(context: Context) =
        context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun read(context: Context): Pair<Int, Int> {
        val p = prefs(context)
        val index = p.getInt(KEY_INDEX, 0).let { if (it in Faith.DHIKR.indices) it else 0 }
        return index to p.getInt(KEY_COUNT, 0).coerceAtLeast(0)
    }

    fun tap(context: Context) {
        val (index, count) = read(context)
        val next = count + 1
        if (next >= Faith.DHIKR[index].target) write(context, (index + 1) % Faith.DHIKR.size, 0)
        else write(context, index, next)
    }

    fun next(context: Context) = write(context, (read(context).first + 1) % Faith.DHIKR.size, 0)

    fun reset(context: Context) = write(context, read(context).first, 0)

    private fun write(context: Context, index: Int, count: Int) {
        prefs(context).edit().putInt(KEY_INDEX, index).putInt(KEY_COUNT, count).apply()
    }
}

/**
 * The streak, the last seven days as dots and, when tall, the bar to the next milestone. Tapping
 * cycles the caption in place: streak and best, clean days this week, time to the next milestone.
 */
class WeekWidget : GlassWidgetProvider() {
    override fun render(context: Context, state: EscUiState, options: Bundle?) = views(context, state, options)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CYCLE) return super.onReceive(context, intent)
        WidgetState.nextWeekView(context)
        val state = context.escRepository().state.value
        EscWidgets.update(context, WeekWidget::class.java) { views(context, state, it) }
    }

    companion object {
        const val ACTION_CYCLE = "app.esc.hell.widget.WEEK_CYCLE"

        /** From this height the milestone bar shows under the days. */
        private const val TALL_HEIGHT_DP = 110

        private val LETTERS = intArrayOf(R.id.widget_l0, R.id.widget_l1, R.id.widget_l2, R.id.widget_l3, R.id.widget_l4, R.id.widget_l5, R.id.widget_l6)
        private val MARKS = intArrayOf(R.id.widget_m0, R.id.widget_m1, R.id.widget_m2, R.id.widget_m3, R.id.widget_m4, R.id.widget_m5, R.id.widget_m6)

        fun views(
            context: Context,
            state: EscUiState,
            options: Bundle?,
            now: Long = System.currentTimeMillis(),
            view: Int = WidgetState.weekView(context)
        ): RemoteViews {
            val p = state.protection
            val days = lastSevenDays(state, now)
            val streak = p.currentStreakDays(now)
            val best = (p.bestStreakMs(now) / ProtectionState.DAY_MS).toInt()
            val tall = with(EscWidgets) { options.heightDp() } >= TALL_HEIGHT_DP
            val clean = days.count { it.second == DayStatus.CLEAN }
            return RemoteViews(context.packageName, R.layout.widget_week).apply {
                setTextViewText(R.id.widget_week_count, if (p.active) streak.toString() else "esc")
                setTextColor(R.id.widget_week_count, context.getColor(if (p.active) R.color.widget_growth else R.color.widget_ink))
                val unit = if (streak == 1) "day" else "days"
                val captions = buildList {
                    if (p.active) add("$unit clean" + (if (best > streak) " · best $best" else ""))
                    add("$clean of 7 days clean")
                    if (!p.active) add("Protection off")
                    // The tall layout shows the next milestone under the days already.
                    if (p.active && !tall) add("${Milestones.timeToNextText(p.currentStreakMs(now))} to ${Milestones.label(Milestones.nextMilestone(streak))}")
                }
                setTextViewText(R.id.widget_week_caption, captions[Math.floorMod(view, captions.size)])
                days.forEachIndexed { i, (date, status) ->
                    val isToday = i == days.lastIndex
                    setTextViewText(LETTERS[i], date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()))
                    setTextColor(LETTERS[i], context.getColor(if (isToday) R.color.widget_ink else R.color.widget_muted))
                    setImageViewResource(
                        MARKS[i],
                        when (status) {
                            DayStatus.CLEAN -> R.drawable.widget_day_clean
                            DayStatus.SLIP -> R.drawable.widget_day_slip
                            DayStatus.UNTRACKED -> R.drawable.widget_day_none
                            DayStatus.FUTURE -> R.drawable.widget_day_future
                        }
                    )
                }
                val showNext = tall && p.active
                setViewVisibility(R.id.widget_week_next, if (showNext) View.VISIBLE else View.GONE)
                if (showNext) {
                    val streakMs = p.currentStreakMs(now)
                    val next = Milestones.nextMilestone(streak)
                    setProgressBar(R.id.widget_week_bar, 100, (Milestones.progressToNext(streakMs) * 100).toInt(), false)
                    setTextViewText(R.id.widget_week_next_text, "${Milestones.timeToNextText(streakMs)} to ${Milestones.label(next)}")
                }
                setContentDescription(
                    R.id.widget_root,
                    (if (p.active) "$streak $unit clean. " else "") + "$clean of the last 7 days clean." +
                        " Tap for more."
                )
                // Always set: where a widget has no tap action the launcher opens esc instead.
                setOnClickPendingIntent(R.id.widget_root, EscWidgets.broadcast(context, WeekWidget::class.java, ACTION_CYCLE, 585))
            }
        }

        /** The last seven days, oldest first, ending today. */
        internal fun lastSevenDays(state: EscUiState, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Pair<LocalDate, DayStatus>> {
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            val dates = (6 downTo 0).map { today.minusDays(it.toLong()) }
            val tracked = trackedSinceMs(state)
            val months = dates.map { YearMonth.from(it) }.distinct()
                .associateWith { Patterns.month(it, state.slips, tracked, now, zone) }
            return dates.map { it to (months.getValue(YearMonth.from(it)).days[it] ?: DayStatus.UNTRACKED) }
        }
    }
}

/**
 * Protection at a glance: on, off or needing attention, and its three layers. While all is well a
 * tap checks the layers again in place; only "Tap to fix" and "Tap to set up" open esc.
 */
class ShieldWidget : GlassWidgetProvider() {
    override fun render(context: Context, state: EscUiState, options: Bundle?) = views(context, state)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_REFRESH) return super.onReceive(context, intent)
        val state = context.escRepository().state.value
        EscWidgets.update(context, ShieldWidget::class.java) { views(context, state) }
    }

    companion object {
        const val ACTION_REFRESH = "app.esc.hell.widget.SHIELD_REFRESH"

        private val DOTS = intArrayOf(R.id.widget_r0_dot, R.id.widget_r1_dot, R.id.widget_r2_dot)
        private val STATES = intArrayOf(R.id.widget_r0_state, R.id.widget_r1_state, R.id.widget_r2_state)

        fun views(context: Context, state: EscUiState): RemoteViews {
            val app = context.applicationContext
            val layers = listOf(
                runCatching { app.isAccessibilityServiceEnabled() }.getOrDefault(false),
                runCatching { DnsFilter.isFilterHost(app.privateDnsHost()) }.getOrDefault(false),
                runCatching { app.isDeviceAdminActive() }.getOrDefault(false)
            )
            return views(context, state.protection.active, layers, System.currentTimeMillis())
        }

        internal fun views(context: Context, active: Boolean, layers: List<Boolean>, checkedAtMs: Long? = null): RemoteViews {
            val on = layers.count { it }
            val allOn = active && on == layers.size
            val checked = checkedAtMs?.let {
                " · " + android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(it))
            }.orEmpty()
            val (title, sub, icon) = when {
                !active -> Triple("Off", "Tap to set up", R.drawable.widget_shield_off)
                allOn -> Triple("Protected", "All ${layers.size} layers on$checked", R.drawable.widget_shield_on)
                else -> Triple("Check esc", "$on of ${layers.size} on · tap to fix", R.drawable.widget_shield_warn)
            }
            return RemoteViews(context.packageName, R.layout.widget_shield).apply {
                setImageViewResource(R.id.widget_shield_icon, icon)
                setTextViewText(R.id.widget_shield_title, title)
                setTextViewText(R.id.widget_shield_sub, sub)
                layers.forEachIndexed { i, ok ->
                    setImageViewResource(DOTS[i], if (ok) R.drawable.widget_dot_on else if (active) R.drawable.widget_dot_slip else R.drawable.widget_dot_off)
                    setTextViewText(STATES[i], if (ok) "On" else "Off")
                    setTextColor(STATES[i], context.getColor(if (ok || !active) R.color.widget_muted else R.color.widget_slip))
                }
                setContentDescription(
                    R.id.widget_root,
                    "Protection: $title. " + when {
                        allOn -> "All ${layers.size} layers on. Tap to check again."
                        active -> "$on of ${layers.size} layers on. Opens protection to fix it."
                        else -> "Opens esc to set it up."
                    }
                )
                setOnClickPendingIntent(
                    R.id.widget_root,
                    when {
                        allOn -> EscWidgets.broadcast(context, ShieldWidget::class.java, ACTION_REFRESH, 588)
                        active -> EscLaunch.pendingIntent(context, Destination.HEALTH, 589)
                        else -> EscLaunch.pendingIntent(context, Destination.HOME, 587)
                    }
                )
            }
        }
    }
}

/**
 * Four round buttons: urge help, today's pledge, protection and esc itself. The pledge is made
 * right on the home screen (the button turns green); the other three open esc where they say.
 */
class ActionsWidget : GlassWidgetProvider() {
    override fun render(context: Context, state: EscUiState, options: Bundle?) = views(context, state)

    override fun onReceive(context: Context, intent: Intent) {
        val repo = context.escRepository()
        when (intent.action) {
            ACTION_PLEDGE -> repo.pledgeToday()
            ACTION_IDLE -> Unit
            else -> return super.onReceive(context, intent)
        }
        EscWidgets.updateAll(context, repo.state.value)
    }

    companion object {
        const val ACTION_PLEDGE = "app.esc.hell.widget.PLEDGE"

        /** A tap between the buttons: nothing happens (without it the launcher would open esc). */
        const val ACTION_IDLE = "app.esc.hell.widget.ACTIONS_IDLE"

        fun views(context: Context, state: EscUiState, today: LocalDate = LocalDate.now()): RemoteViews =
            views(context, pledged = state.checkInFor(today.toString())?.pledged == true)

        internal fun views(context: Context, pledged: Boolean): RemoteViews = RemoteViews(context.packageName, R.layout.widget_actions).apply {
            setInt(R.id.widget_act_checkin_circle, "setBackgroundResource", if (pledged) R.drawable.widget_action_circle_done else R.drawable.widget_action_circle)
            setImageViewResource(R.id.widget_act_checkin_icon, if (pledged) R.drawable.widget_ic_check_done else R.drawable.widget_ic_check)
            setTextViewText(R.id.widget_act_checkin_label, if (pledged) "Pledged" else context.getString(R.string.widget_act_checkin))
            setContentDescription(R.id.widget_act_checkin, if (pledged) "Today's pledge made." else "Pledge to stay clean today.")
            setOnClickPendingIntent(R.id.widget_root, EscWidgets.broadcast(context, ActionsWidget::class.java, ACTION_IDLE, 594))
            setOnClickPendingIntent(R.id.widget_act_urge, EscLaunch.pendingIntent(context, Destination.URGE, 590))
            setOnClickPendingIntent(R.id.widget_act_checkin, EscWidgets.broadcast(context, ActionsWidget::class.java, ACTION_PLEDGE, 591))
            setOnClickPendingIntent(R.id.widget_act_shield, EscLaunch.pendingIntent(context, Destination.HEALTH, 592))
            setOnClickPendingIntent(R.id.widget_act_home, EscLaunch.pendingIntent(context, Destination.HOME, 593))
        }
    }
}
