package app.esc.hell.ui.urge

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.esc.hell.model.UrgeTool
import app.esc.hell.ui.moments.ChipGroup
import app.esc.hell.ui.moments.ChoiceChip
import app.esc.hell.ui.moments.MomentBody
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscCheckboxRow
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.TertiaryButton
import kotlinx.coroutines.delay

/** Seconds the urge flow has to be open before "It passed" can be pressed. */
internal const val PASS_GATE_S = 20

private const val REASON_ROTATE_MS = 9_000L

/** Things to do instead. Short, physical, and possible right now. */
internal val SWAP_MOVES = listOf(
    "Stand up and leave the room you're in.",
    "Cold water on your face, or a cold shower.",
    "Twenty push-ups, or a fast walk around the block.",
    "Message or call someone. Anyone.",
    "Put the phone in another room for ten minutes.",
    "Drink a full glass of water, slowly."
)

/** A tappable tool on the hub: icon, title, a line of detail and a chevron. Read as one button. */
@Composable
internal fun ToolCard(
    icon: ImageVector,
    title: String,
    detail: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    status: String? = null
) {
    val c = EscTheme.colors
    EscCard(modifier = modifier, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(EscShapes.pill)
                    .background(c.surfaceSunken),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = c.ink, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(EscSpacing.l))
            Column(Modifier.weight(1f)) {
                Text(title, style = EscType.titleSmall, color = c.ink)
                Spacer(Modifier.height(2.dp))
                Text(detail, style = EscType.bodySmall, color = c.inkMuted)
                if (status != null) {
                    Spacer(Modifier.height(EscSpacing.xs))
                    Text(status.uppercase(), style = EscType.label, color = c.ink)
                }
            }
            Spacer(Modifier.width(EscSpacing.s))
            Icon(EscIcons.ChevronRight, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * The user's own reasons, one at a time. They rotate slowly by themselves unless motion is reduced
 * or a screen reader is exploring; "Next reason" moves on by hand and counts as using the tool.
 */
@Composable
internal fun ReasonsCard(reasons: List<String>, onUsed: () -> Unit, modifier: Modifier = Modifier) {
    if (reasons.isEmpty()) return
    val c = EscTheme.colors
    val context = LocalContext.current
    val reduced = EscMotion.reduced
    var index by rememberSaveable { mutableIntStateOf(0) }
    val shown = index % reasons.size
    val exploring = remember(context) {
        (context.getSystemService(AccessibilityManager::class.java))?.isTouchExplorationEnabled == true
    }
    if (reasons.size > 1 && !reduced && !exploring) {
        LaunchedEffect(index) {
            delay(REASON_ROTATE_MS)
            index++
        }
    }
    EscCard(modifier) {
        SectionLabel(if (reasons.size > 1) "Your reasons · ${shown + 1} of ${reasons.size}" else "You said")
        Spacer(Modifier.height(EscSpacing.s))
        AnimatedContent(
            targetState = shown,
            transitionSpec = { fadeIn(EscMotion.emphasized()) togetherWith fadeOut(EscMotion.standard()) },
            label = "reason"
        ) { i ->
            Text(reasons[i % reasons.size], style = EscType.userText.copy(fontSize = EscType.title.fontSize, lineHeight = EscType.title.lineHeight), color = c.ink)
        }
        if (reasons.size > 1) {
            Spacer(Modifier.height(EscSpacing.xs))
            TertiaryButton(
                "Next reason",
                onClick = {
                    index++
                    onUsed()
                },
                icon = EscIcons.ChevronRight,
                color = c.ink
            )
        }
    }
}

/** Swap moves as a checklist. Ticking any counts as using "Doing something else". */
@Composable
internal fun SwapList(done: Set<Int>, onToggle: (Int, Boolean) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EscSpacing.xs)) {
        SWAP_MOVES.forEachIndexed { i, move ->
            EscCheckboxRow(text = move, checked = i in done, onCheckedChange = { onToggle(i, it) })
        }
    }
}

/** "It passed", with the wait shown inside the button until the gate opens. */
@Composable
internal fun PassedButton(secondsIn: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val wait = (PASS_GATE_S - secondsIn).coerceAtLeast(0)
    PrimaryButton(
        text = if (wait > 0) "It passed · ${wait} s" else "It passed",
        onClick = onClick,
        enabled = wait == 0,
        icon = if (wait == 0) EscIcons.Check else null,
        modifier = modifier
            .fillMaxWidth()
            .semantics { if (wait > 0) stateDescription = "Ready in $wait seconds" }
    )
}

/**
 * The end of the flow: the win, a running total, and an optional "What helped?" answer that is
 * logged with the urge. [tools] are the choices worth offering.
 */
@Composable
internal fun DoneContent(
    total: Int,
    tools: List<UrgeTool>,
    helped: UrgeTool?,
    onHelped: (UrgeTool?) -> Unit
) {
    val c = EscTheme.colors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(EscSpacing.xl))
        Box(
            Modifier
                .size(88.dp)
                .clip(EscShapes.pill)
                .background(c.growthMuted),
            contentAlignment = Alignment.Center
        ) {
            Icon(EscIcons.Sprout, contentDescription = null, tint = c.growth, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(EscSpacing.xl))
        Text("You rode it out", style = EscType.display, color = c.ink, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(EscSpacing.s))
        MomentBody("That's one more time your brain learned it doesn't need this.", center = true)
        Spacer(Modifier.height(EscSpacing.l))
        Text(
            if (total <= 1) "Your first urge ridden out" else "$total urges ridden out so far",
            style = EscType.labelLarge,
            color = c.growth
        )
    }
    Spacer(Modifier.height(EscSpacing.xxl))
    Text("What helped most?", style = EscType.titleSmall, color = c.ink, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(2.dp))
    Text("Optional. esc uses this to show what works for you.", style = EscType.bodySmall, color = c.inkMuted)
    Spacer(Modifier.height(EscSpacing.m))
    ChipGroup(single = true) {
        tools.forEach { t ->
            ChoiceChip(t.label, selected = helped == t, single = true, onClick = { onHelped(if (helped == t) null else t) })
        }
    }
}
