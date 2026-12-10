package app.esc.hell.ui.moments

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.IconAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Writes that must finish even when the screen that asked for them has already gone (the user
 * saved, then closed). Runs on [Dispatchers.IO], never on the main thread.
 */
internal object BackgroundWrites {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun run(block: () -> Unit) {
        scope.launch { runCatching(block) }
    }
}

/** Haptics for the moment screens. They follow the system "touch feedback" setting. */
internal enum class EscHaptic { TICK, CONFIRM }

internal fun View.escHaptic(kind: EscHaptic) {
    val constant = when (kind) {
        EscHaptic.TICK -> HapticFeedbackConstants.CLOCK_TICK
        EscHaptic.CONFIRM ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.LONG_PRESS
    }
    performHapticFeedback(constant)
}

/**
 * Full-screen layout for the urge flow and the moments: an optional close button, scrolling
 * content, and actions pinned to the bottom. Keeps clear of system bars, cut-outs and the keyboard.
 */
@Composable
internal fun MomentScaffold(
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    closeLabel: String = "Close",
    closeIcon: ImageVector = EscIcons.Close,
    contentAlignment: Alignment.Horizontal = Alignment.Start,
    actions: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    val c = EscTheme.colors
    Column(
        modifier
            .fillMaxSize()
            .background(c.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = EscSpacing.touchTarget)
                .padding(horizontal = EscSpacing.xs, vertical = EscSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onClose != null) {
                IconAction(icon = closeIcon, contentDescription = closeLabel, onClick = onClose, tint = c.inkMuted)
            }
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = EscSpacing.screen)
                .padding(bottom = EscSpacing.l),
            horizontalAlignment = contentAlignment,
            content = content
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = EscSpacing.screen)
                .padding(top = EscSpacing.s, bottom = EscSpacing.l),
            verticalArrangement = Arrangement.spacedBy(EscSpacing.s),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = actions
        )
    }
}

/**
 * A pill-shaped choice. Selected chips are inverted and carry a check mark, so the state never
 * depends on colour. [single] makes it a radio choice (Role.RadioButton); otherwise a checkbox.
 */
@Composable
internal fun ChoiceChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    single: Boolean = false
) {
    val c = EscTheme.colors
    val bg by animateColorAsState(if (selected) c.invertedBg else Color.Transparent, EscMotion.standardOrSnap(), label = "chipBg")
    val fg = if (selected) c.invertedText else c.ink
    val interaction = if (single) {
        Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
    } else {
        Modifier.toggleable(value = selected, role = Role.Checkbox, onValueChange = { onClick() })
    }
    Row(
        modifier
            .heightIn(min = EscSpacing.touchTarget)
            .clip(EscShapes.pill)
            .background(bg)
            .border(1.dp, if (selected) c.invertedBg else c.strongLine.copy(alpha = 0.35f), EscShapes.pill)
            .then(interaction)
            .padding(horizontal = EscSpacing.l, vertical = EscSpacing.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Icon(EscIcons.Check, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = EscType.button.copy(fontSize = EscType.bodySmall.fontSize), color = fg)
    }
}

/** Wrapping rows of [ChoiceChip]s. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChipGroup(
    modifier: Modifier = Modifier,
    single: Boolean = false,
    content: @Composable () -> Unit
) {
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .then(if (single) Modifier.selectableGroup() else Modifier),
        horizontalArrangement = Arrangement.spacedBy(EscSpacing.s),
        verticalArrangement = Arrangement.spacedBy(EscSpacing.s)
    ) { content() }
}

/** A question above its answer controls, with an optional quiet hint. */
@Composable
internal fun Question(title: String, hint: String? = null, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    Column(modifier.fillMaxWidth()) {
        Text(title, style = EscType.titleSmall, color = c.ink, modifier = Modifier.semantics { heading() })
        if (hint != null) {
            Spacer(Modifier.height(2.dp))
            Text(hint, style = EscType.bodySmall, color = c.inkMuted)
        }
        Spacer(Modifier.height(EscSpacing.m))
    }
}

/** A number with a wrapping caption, for small stat rows. Read as one phrase. */
@Composable
internal fun MiniStat(value: String, caption: String, modifier: Modifier = Modifier, spoken: String? = null) {
    val c = EscTheme.colors
    Column(
        modifier.semantics(mergeDescendants = true) {
            if (spoken != null) contentDescription = spoken
        }
    ) {
        Text(value, style = EscType.number, color = c.ink)
        Spacer(Modifier.height(2.dp))
        Text(caption, style = EscType.bodySmall, color = c.inkMuted)
    }
}

/** A round badge holding an icon, used as the quiet visual anchor of a moment. */
@Composable
internal fun MomentBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    container: Color? = null,
    tint: Color? = null
) {
    val c = EscTheme.colors
    Box(
        modifier
            .size(64.dp)
            .clip(EscShapes.pill)
            .background(container ?: c.surfaceSunken),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint ?: c.ink, modifier = Modifier.size(28.dp))
    }
}

/** Centered body copy used under moment titles. */
@Composable
internal fun MomentBody(text: String, modifier: Modifier = Modifier, center: Boolean = false) {
    Text(
        text,
        style = EscType.body,
        color = EscTheme.colors.inkMuted,
        textAlign = if (center) TextAlign.Center else TextAlign.Start,
        modifier = modifier
    )
}
