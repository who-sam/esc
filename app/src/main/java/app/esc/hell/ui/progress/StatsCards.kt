package app.esc.hell.ui.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.SegmentedControl
import app.esc.hell.ui.theme.TertiaryButton
import app.esc.hell.ui.theme.WeekBars
import app.esc.hell.ui.theme.withFontScaleCap

/** The last 7 days as a bar chart, one metric at a time, with the week's total and a share action. */
@Composable
internal fun WeekCard(
    week: WeekData,
    metric: WeekMetric,
    onMetric: (WeekMetric) -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = EscTheme.colors
    val values = week.values(metric)
    val total = values.sum()
    EscCard(modifier) {
        SectionLabel("Last 7 days")
        Spacer(Modifier.height(EscSpacing.m))
        SegmentedControl(WeekMetric.entries, metric, onMetric, { it.tab })
        Spacer(Modifier.height(EscSpacing.l))
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.semantics(mergeDescendants = true) { }
        ) {
            Text(total.toString(), style = EscType.number.withFontScaleCap(1.3f), color = c.ink)
            Spacer(Modifier.width(EscSpacing.s))
            Text(
                "${metric.spokenName.lowercase()} this week",
                style = EscType.bodySmall,
                color = c.inkMuted,
                modifier = Modifier.padding(bottom = 3.dp)
            )
        }
        Spacer(Modifier.height(EscSpacing.l))
        WeekBars(
            labels = week.labels,
            values = values,
            spokenLabels = week.spokenLabels,
            description = "${metric.spokenName}, last 7 days: " + week.spokenLabels.indices.joinToString(", ") {
                "${week.spokenLabels[it]} ${values[it]}"
            },
            emptyText = metric.emptyText
        )
        Spacer(Modifier.height(EscSpacing.s))
        TertiaryButton(
            text = "Share this week",
            onClick = onShare,
            icon = EscIcons.Share,
            color = c.ink,
            modifier = Modifier.align(Alignment.End)
        )
    }
}

/** Counters that never reset: three equal tiles, then a few quieter rows. */
@Composable
internal fun AllTimeSection(
    cleanDays: Long,
    urges: Int,
    pagesClosed: Int,
    details: List<Pair<String, String>>,
    modifier: Modifier = Modifier
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(EscSpacing.m)) {
        SectionLabel("All time")
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(EscSpacing.m)
        ) {
            StatTile(cleanDays.toString(), if (cleanDays == 1L) "Clean day" else "Clean days", Modifier.weight(1f))
            StatTile(urges.toString(), "Urges ridden out", Modifier.weight(1f))
            StatTile(pagesClosed.toString(), "Pages closed", Modifier.weight(1f))
        }
        if (details.isNotEmpty()) {
            EscCard(contentPadding = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.xs)) {
                details.forEachIndexed { i, (label, value) ->
                    if (i > 0) Hairline()
                    DetailRow(label, value)
                }
            }
        }
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    EscCard(
        modifier = modifier
            .fillMaxHeight()
            .clearAndSetSemantics { contentDescription = "$value ${label.lowercase()}" },
        contentPadding = PaddingValues(horizontal = EscSpacing.m, vertical = EscSpacing.l)
    ) {
        Text(
            value,
            style = EscType.number.withFontScaleCap(1.3f),
            color = c.ink,
            maxLines = 1
        )
        Spacer(Modifier.height(EscSpacing.xs))
        Text(label, style = EscType.bodySmall, color = c.inkMuted)
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    val c = EscTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = EscSpacing.touchTarget)
            .padding(vertical = EscSpacing.s)
            .semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = EscType.body, color = c.inkMuted, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(EscSpacing.m))
        Text(value, style = EscType.body, color = c.ink, textAlign = TextAlign.End)
    }
}
