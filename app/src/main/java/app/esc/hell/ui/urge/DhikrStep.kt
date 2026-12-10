package app.esc.hell.ui.urge

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.domain.Faith
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.FaithType
import app.esc.hell.ui.theme.StarDivider
import app.esc.hell.ui.theme.StarOrnament

/**
 * Remembrance of Allah, one phrase at a time, with a tap counter like prayer beads. It starts
 * with seeking refuge (16:98, 7:200), then moves through the others. Each tap is a soft haptic;
 * reaching a phrase's count moves on by itself.
 *
 * [index] and [count] live in the flow's saved state so rotation keeps the place.
 */
@Composable
internal fun DhikrCounter(index: Int, count: Int, onTap: () -> Unit, onPick: (Int) -> Unit) {
    val c = EscTheme.colors
    val haptics = LocalHapticFeedback.current
    val dhikr = Faith.DHIKR[index.mod(Faith.DHIKR.size)]

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(
            "When the pull comes, turn to Allah. Say each one slowly, and tap as you go.",
            style = EscType.body,
            color = c.inkMuted,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(EscSpacing.xl))
        StarDivider()
        Spacer(Modifier.height(EscSpacing.l))
        Text(dhikr.arabic, style = FaithType.verseLarge, color = c.ink, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(EscSpacing.s))
        Text(dhikr.english, style = EscType.body, color = c.inkMuted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(EscSpacing.xl))

        // The bead: one big round target.
        Box(
            Modifier
                .size(168.dp)
                .clip(CircleShape)
                .background(c.growthMuted)
                .semantics {
                    contentDescription = "Count one: ${dhikr.english}"
                    stateDescription = "$count of ${dhikr.target}"
                }
                .clickable(role = Role.Button) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTap()
                },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                StarOrnament(size = 28.dp)
                Spacer(Modifier.height(EscSpacing.s))
                Text("$count", style = EscType.numberLarge, color = c.ink)
                Text("of ${dhikr.target}", style = EscType.label, color = c.inkMuted)
            }
        }
        Spacer(Modifier.height(EscSpacing.xl))

        // Pick another phrase.
        Row(horizontalArrangement = Arrangement.spacedBy(EscSpacing.s), verticalAlignment = Alignment.CenterVertically) {
            Faith.DHIKR.indices.forEach { i ->
                val selected = i == index.mod(Faith.DHIKR.size)
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Tab) { onPick(i) }
                        .semantics { contentDescription = Faith.DHIKR[i].english },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .size(if (selected) 12.dp else 8.dp)
                            .clip(CircleShape)
                            .background(if (selected) c.growth else c.hairline)
                    )
                }
            }
        }
        Spacer(Modifier.height(EscSpacing.l))
        Text(
            "Better still: make wudu and pray two rak'ahs.",
            style = EscType.bodySmall,
            color = c.inkMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = EscSpacing.l)
        )
    }
}
