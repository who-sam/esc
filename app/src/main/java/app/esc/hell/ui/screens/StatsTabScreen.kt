package app.esc.hell.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.esc.hell.model.DailyStat
import app.esc.hell.model.EscUiState
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.ScreenHeader
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.SegmentedControl
import app.esc.hell.ui.theme.TickDial
import app.esc.hell.ui.theme.WeekBars
import app.esc.hell.ui.theme.formatMinutesLong
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private enum class Metric(val label: String) { BLOCKED("Blocked"), FOCUS("Focus time") }

@Composable
fun StatsTabScreen(state: EscUiState) {
    val c = EscTheme.colors
    var metric by rememberSaveable { mutableStateOf(Metric.BLOCKED) }

    val today = remember { LocalDate.now() }
    val days = remember(today) { (6 downTo 0).map { today.minusDays(it.toLong()) } }
    val labels = remember(days) {
        days.map { it.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.US) }
    }
    val week = remember(state.dailyStats, days) { days.map { state.dailyStats[it.toString()] ?: DailyStat(it.toString()) } }

    val blocked = week.sumOf { it.blockedCount }
    val split = week.sumOf { it.splitScreenBlockedCount }
    val focus = week.sumOf { it.focusMinutesCompleted }
    val walked = week.sumOf { it.walkAwayCount }
    val urges = week.sumOf { it.urgesResisted }
    val contentBlocked = week.sumOf { it.contentBlockedCount }
    val gaveIn = week.sumOf { it.frictionUnlockCount }
    val decisions = walked + gaveIn
    val rate = if (decisions > 0) walked / decisions.toFloat() else null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(0.dp))
        ScreenHeader("Insights", "Last 7 days")

        EscCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TickDial(progress = rate ?: 0f, size = 148.dp, tickCount = 40) {
                    Text(
                        text = if (rate != null) "${(rate * 100).toInt()}%" else "—",
                        style = EscType.number.copy(fontSize = EscType.headline.fontSize),
                        color = c.ink
                    )
                }
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    SectionLabel("Escape rate")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (rate == null) {
                            "When a blocked app stops you, how often you walk away instead of unlocking."
                        } else {
                            "You walked away $walked of $decisions times a blocked app stopped you."
                        },
                        style = EscType.bodySmall,
                        color = c.inkMuted
                    )
                }
            }
        }

        EscCard {
            SegmentedControl(Metric.entries, metric, { metric = it }, { it.label })
            Spacer(Modifier.height(20.dp))
            WeekBars(
                labels = labels,
                values = week.map { if (metric == Metric.BLOCKED) it.blockedCount else it.focusMinutesCompleted },
                valueFormatter = { if (metric == Metric.FOCUS) formatMinutesLong(it) else it.toString() }
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            StatTile("Urges ridden out", urges.toString(), Modifier.weight(1f))
            StatTile("Pages closed", contentBlocked.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            StatTile("Blocked", blocked.toString(), Modifier.weight(1f))
            StatTile("Focused", formatMinutesLong(focus), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            StatTile("Walked away", walked.toString(), Modifier.weight(1f))
            StatTile("Unlocked anyway", gaveIn.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            StatTile("Split-screen stopped", split.toString(), Modifier.weight(1f))
            StatTile("Sessions done", state.totalSessionsCompleted.toString(), Modifier.weight(1f), caption = "all time")
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier, caption: String? = null) {
    val c = EscTheme.colors
    EscCard(modifier = modifier, contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp)) {
        Text(value, style = EscType.number.copy(fontSize = EscType.headline.fontSize), color = c.ink)
        Spacer(Modifier.height(6.dp))
        Text(label, style = EscType.bodySmall, color = c.inkMuted, maxLines = 1)
        if (caption != null) Text(caption, style = EscType.label, color = c.inkFaint)
    }
}
