package app.esc.hell.ui.progress

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.esc.hell.data.EscRepository
import app.esc.hell.domain.PatternInsight
import app.esc.hell.domain.Patterns
import app.esc.hell.model.EscUiState
import app.esc.hell.ui.theme.Banner
import app.esc.hell.ui.theme.BannerTone
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.ScreenHeader
import app.esc.hell.util.formatDateWithYear
import app.esc.hell.model.ProtectionState
import app.esc.hell.util.formatDays
import app.esc.hell.util.formatLongDuration
import kotlinx.coroutines.delay
import java.time.YearMonth

/**
 * The Progress tab: the month calendar, the milestone track, the last 7 days, all-time totals,
 * what helps, patterns and the protection log. Read-only: it never writes to the repository.
 *
 * Contract fixed by the shell (S2-1). [repo] is the clock source, so tests can move time.
 */
@Composable
fun ProgressTab(
    repo: EscRepository,
    state: EscUiState,
) {
    val context = LocalContext.current
    val now = rememberMinuteClock(repo::nowMs)
    val today = remember(now) { localDate(now) } // follows midnight while the tab stays open
    val thisMonth = YearMonth.from(today)
    val p = state.protection

    // --- Derived data (cheap: lists are capped in EscUiState) ---
    val firstMonth = remember(state.lifetime.trackedSinceMs, p.cleanSinceMs, state.slips, thisMonth) {
        firstMonth(state, now)
    }
    var monthKey by rememberSaveable { mutableStateOf(thisMonth.toString()) }
    val month = YearMonth.parse(monthKey).coerceIn(firstMonth, thisMonth)
    val summary = remember(month, state.slips, state.lifetime.trackedSinceMs, p.cleanSinceMs, today) {
        monthSummary(state, month, now)
    }
    val week = remember(state.dailyStats, today) { weekOf(state, today) }
    var metric by rememberSaveable { mutableStateOf(WeekMetric.CLOSED) }
    val toolCounts = remember(state.urgeLog) { Patterns.toolCounts(state.urgeLog) }
    // The top tool already leads "What works for you", so Patterns leaves it out.
    val insights = remember(state.urgeLog, state.slips) {
        Patterns.insights(state.urgeLog, state.slips).filter { it.kind != PatternInsight.Kind.TOP_TOOL }
    }
    val events = remember(state.tamperEvents) { state.tamperEvents.asReversed().toList() }
    val gaps = remember(state.gaps, today) { recentGaps(state.gaps, now) }
    var logVisible by rememberSaveable { mutableIntStateOf(LOG_PAGE) }

    val everTracked = trackedSinceMs(state) > 0L || state.slips.isNotEmpty()
    val details = buildList {
        val best = p.bestStreakMs(now)
        if (best > 0L) add("Best streak" to if (best >= ProtectionState.DAY_MS) formatDays((best / ProtectionState.DAY_MS).toInt()) else formatLongDuration(best))
        add("Bypass attempts stopped" to state.lifetime.tamperStopped.toString())
        if (everTracked) add("Slips" to p.slipCount.toString())
        trackedSinceMs(state).takeIf { it > 0L }?.let { add("Tracking since" to formatDateWithYear(it)) }
    }

    LazyColumn(
        state = rememberLazyListState(),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = EscSpacing.screen, end = EscSpacing.screen, top = EscSpacing.s, bottom = EscSpacing.xxl),
        verticalArrangement = Arrangement.spacedBy(EscSpacing.l)
    ) {
        item(key = "header") {
            ScreenHeader(
                "Progress",
                subtitle = if (p.cleanSinceMs > 0L) "Clean since ${formatDateWithYear(p.cleanSinceMs)}" else null
            )
        }
        if (!everTracked) {
            item(key = "intro") {
                Banner(
                    text = "Your progress starts when protection is on. Clean days, milestones and patterns build up here.",
                    tone = BannerTone.GROWTH
                )
            }
        } else {
            item(key = "month") {
                MonthCard(
                    summary = summary,
                    today = today,
                    canGoBack = month > firstMonth,
                    canGoForward = month < thisMonth,
                    onPrevious = { monthKey = month.minusMonths(1).toString() },
                    onNext = { monthKey = month.plusMonths(1).toString() }
                )
            }
            if (p.cleanSinceMs > 0L) {
                item(key = "milestones") { MilestoneCard(streakMs = p.currentStreakMs(now)) }
            }
        }
        item(key = "week") {
            WeekCard(
                week = week,
                metric = metric,
                onMetric = { metric = it },
                onShare = { context.shareText(weeklyShareText(state, now, today), "Share this week") }
            )
        }
        item(key = "alltime") {
            AllTimeSection(
                cleanDays = lifetimeCleanDays(state, now),
                urges = state.lifetime.urgesResisted,
                pagesClosed = state.lifetime.pagesClosed,
                details = details
            )
        }
        item(key = "works") { WhatWorksCard(toolCounts) }
        item(key = "patterns") { PatternsCard(insights, moments = state.urgeLog.size + state.slips.size) }
        item(key = "log") {
            ProtectionLogCard(
                events = events,
                recentGaps = gaps,
                visible = logVisible,
                everProtected = p.active || p.activatedAtMs > 0L || events.isNotEmpty(),
                now = now,
                onShowMore = { logVisible += LOG_PAGE * 2 }
            )
        }
    }
}

/** The current time, refreshed on each new minute so stamps, streaks and "today" stay right. */
@Composable
private fun rememberMinuteClock(clock: () -> Long): Long {
    var now by remember { mutableLongStateOf(clock()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L - now % 60_000L + 50L)
            now = clock()
        }
    }
    return now
}

/** Plain-text share through the system sheet. No files, no permissions. */
private fun Context.shareText(text: String, title: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, "My week with esc")
        .putExtra(Intent.EXTRA_TEXT, text)
    val chooser = Intent.createChooser(send, title)
    if (this !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        // No app can take text. Nothing to share to, nothing to report.
    }
}
