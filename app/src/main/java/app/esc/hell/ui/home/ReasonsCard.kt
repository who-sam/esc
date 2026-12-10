package app.esc.hell.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import app.esc.hell.model.ProtectionState
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.IconAction
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.TertiaryButton

/** The why-note first, then the extra reasons, blanks dropped. */
internal fun reasonsOf(p: ProtectionState): List<String> =
    (listOf(p.whyNote) + p.reasons).map { it.trim() }.filter { it.isNotEmpty() }.distinct()

/**
 * The user's own reasons, one at a time. A different one is shown each time Home opens, and
 * "Next" moves on. It never rotates by itself, so it can be read at any pace. Tapping the card
 * opens the editor.
 */
@Composable
internal fun ReasonsCard(protection: ProtectionState, onEdit: () -> Unit, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    val reasons = reasonsOf(protection)
    var index by rememberSaveable { mutableIntStateOf(if (reasons.size > 1) (System.currentTimeMillis() / 1000 % reasons.size).toInt() else 0) }
    val shown = if (reasons.isEmpty()) -1 else index.mod(reasons.size)

    EscCard(modifier, onClick = onEdit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Why I'm quitting", Modifier.weight(1f))
            if (reasons.size > 1) {
                // Its own text, so at large font sizes it never wraps away from the label mid-phrase.
                Text(
                    "${shown + 1} of ${reasons.size}".uppercase(),
                    style = EscType.label,
                    color = c.inkMuted,
                    maxLines = 1,
                    modifier = Modifier.padding(start = EscSpacing.s)
                )
                IconAction(
                    icon = EscIcons.ChevronRight,
                    contentDescription = "Next reason",
                    onClick = { index = (shown + 1) % reasons.size },
                    tint = c.inkMuted
                )
            }
        }
        Spacer(Modifier.height(EscSpacing.s))
        if (shown < 0) {
            Text(
                "Write it down now, while your head is clear. You'll read it when it's hard.",
                style = EscType.body,
                color = c.inkMuted
            )
            Spacer(Modifier.height(EscSpacing.xs))
            TertiaryButton("Write my why", onClick = onEdit, icon = EscIcons.Pen, color = c.ink)
        } else {
            val spec = EscMotion.standardOrSnap<Float>()
            AnimatedContent(
                targetState = reasons[shown],
                transitionSpec = { fadeIn(spec) togetherWith fadeOut(spec) },
                label = "reason",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            ) { text ->
                Text(
                    text = text,
                    style = EscType.userText.copy(fontSize = 17.sp, lineHeight = 25.sp),
                    color = c.ink,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
