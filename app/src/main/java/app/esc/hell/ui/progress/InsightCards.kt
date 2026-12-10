package app.esc.hell.ui.progress

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.esc.hell.domain.PatternInsight
import app.esc.hell.domain.Patterns
import app.esc.hell.model.UrgeTool
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.SectionLabel

/** "What works for you": how often each urge tool helped, as labelled bars. */
@Composable
internal fun WhatWorksCard(counts: Map<UrgeTool, Int>, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    EscCard(modifier) {
        SectionLabel("What works for you")
        Spacer(Modifier.height(EscSpacing.m))
        if (counts.isEmpty()) {
            Text(
                "When an urge passes, esc asks what helped. Your answers show up here.",
                style = EscType.body,
                color = c.inkMuted
            )
            return@EscCard
        }
        val max = counts.values.max().coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(EscSpacing.m)) {
            counts.forEach { (tool, n) -> ToolBar(tool, n, n / max.toFloat()) }
        }
    }
}

@Composable
private fun ToolBar(tool: UrgeTool, count: Int, fraction: Float) {
    val c = EscTheme.colors
    val shown by animateFloatAsState(fraction, EscMotion.emphasizedOrSnap(), label = "tool")
    val times = if (count == 1) "1 time" else "$count times"
    Column(Modifier.clearAndSetSemantics { contentDescription = "${tool.label}, helped $times" }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tool.label, style = EscType.body, color = c.ink, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(EscSpacing.s))
            Text(times, style = EscType.bodySmall, color = c.inkMuted)
        }
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(EscShapes.pill)
                .background(c.growthMuted)
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(shown.coerceIn(0.04f, 1f))
                    .clip(EscShapes.pill)
                    .background(c.growth)
            )
        }
    }
}

/**
 * "Patterns": on-device insights from urges and slips. Until there are [Patterns.MIN_ENTRIES]
 * moments it says how many more it needs; after that it never makes up a pattern.
 */
@Composable
internal fun PatternsCard(insights: List<PatternInsight>, moments: Int, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    EscCard(modifier) {
        SectionLabel("Patterns")
        Spacer(Modifier.height(EscSpacing.m))
        when {
            insights.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(EscSpacing.m)) {
                insights.forEach { InsightRow(it) }
            }
            moments < Patterns.MIN_ENTRIES -> {
                val more = Patterns.MIN_ENTRIES - moments
                Text(
                    "Patterns show up after a few logged urges or slips. " +
                        (if (more == 1) "1 more to go." else "$more more to go."),
                    style = EscType.body,
                    color = c.inkMuted
                )
            }
            else -> Text("No clear pattern yet. That is fine.", style = EscType.body, color = c.inkMuted)
        }
        Spacer(Modifier.height(EscSpacing.m))
        Text("Worked out on this phone. Nothing leaves it.", style = EscType.bodySmall, color = c.inkMuted)
    }
}

@Composable
private fun InsightRow(insight: PatternInsight) {
    val c = EscTheme.colors
    val icon: ImageVector = when (insight.kind) {
        PatternInsight.Kind.TIME_OF_DAY -> EscIcons.Timer
        PatternInsight.Kind.WEEKDAY -> EscIcons.Calendar
        PatternInsight.Kind.TOP_TRIGGER -> EscIcons.Insights
        PatternInsight.Kind.TOP_TOOL -> EscIcons.Sprout
    }
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.semantics(mergeDescendants = true) { }
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(EscShapes.pill)
                .background(c.surfaceSunken),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(EscSpacing.m))
        Text(
            insight.text,
            style = EscType.body,
            color = c.ink,
            modifier = Modifier
                .weight(1f)
                .padding(top = 5.dp)
        )
    }
}
