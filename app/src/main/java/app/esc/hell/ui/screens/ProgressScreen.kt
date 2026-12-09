package app.esc.hell.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import app.esc.hell.ui.theme.WeekBars
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private enum class Metric(val label: String) { CLOSED("Pages closed"), URGES("Urges ridden out") }

@Composable
fun ProgressScreen(state: EscUiState) {
    val c = EscTheme.colors
    val p = state.protection
    var metric by rememberSaveable { mutableStateOf(Metric.CLOSED) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(30_000)
        }
    }

    val today = remember(now) { LocalDate.now() } // follows midnight while the screen stays open
    val days = remember(today) { (6 downTo 0).map { today.minusDays(it.toLong()) } }
    val labels = remember(days) {
        days.map { it.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.US) }
    }
    val week = remember(state.dailyStats, days) { days.map { state.dailyStats[it.toString()] ?: DailyStat(it.toString()) } }

    val urges = week.sumOf { it.urgesResisted }
    val contentBlocked = week.sumOf { it.contentBlockedCount }
    val tamperBlocked = week.sumOf { it.tamperBlockedCount }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(0.dp))
        ScreenHeader("Progress")

        EscCard {
            SectionLabel("Streak")
            Spacer(Modifier.height(8.dp))
            Text(
                if (p.cleanSinceMs > 0L) formatLongDuration(p.currentStreakMs(now)) else "Not started",
                style = EscType.number.copy(fontSize = EscType.headline.fontSize),
                color = c.ink
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (p.cleanSinceMs > 0L) "Clean since ${formatDate(p.cleanSinceMs)}" else "Starts when you turn protection on",
                style = EscType.bodySmall,
                color = c.inkMuted
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            StatTile(
                "Best streak",
                p.bestStreakMs(now).let { if (it > 0L) formatLongDuration(it) else "—" },
                Modifier.weight(1f)
            )
            StatTile("Slips", p.slipCount.toString(), Modifier.weight(1f), caption = "all time")
        }

        EscCard {
            SegmentedControl(Metric.entries, metric, { metric = it }, { it.label })
            Spacer(Modifier.height(20.dp))
            WeekBars(
                labels = labels,
                values = week.map { if (metric == Metric.CLOSED) it.contentBlockedCount else it.urgesResisted },
                valueFormatter = { it.toString() }
            )
        }

        SectionLabel("Last 7 days")
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            StatTile("Urges ridden out", urges.toString(), Modifier.weight(1f))
            StatTile("Pages closed", contentBlocked.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            StatTile(
                "Bypass attempts stopped",
                tamperBlocked.toString(),
                Modifier.weight(1f),
                caption = "Settings, safe mode, other browsers"
            )
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier, caption: String? = null) {
    val c = EscTheme.colors
    EscCard(modifier = modifier, contentPadding = PaddingValues(18.dp)) {
        Text(value, style = EscType.number.copy(fontSize = EscType.headline.fontSize), color = c.ink)
        Spacer(Modifier.height(6.dp))
        Text(label, style = EscType.bodySmall, color = c.inkMuted, maxLines = 1)
        if (caption != null) Text(caption, style = EscType.label, color = c.inkFaint)
    }
}
