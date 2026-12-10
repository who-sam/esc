package app.esc.hell.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------------------------------------
// Switches & checkboxes
// ---------------------------------------------------------------------------------------------

/**
 * The esc switch. Pass `onCheckedChange = null` when the whole row around it is the toggle
 * (see [EscSwitchRow]): the switch then draws only and takes no touches of its own.
 */
@Composable
fun EscSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val c = EscTheme.colors
    val spec = EscMotion.standardOrSnap<Color>()
    val dpSpec = EscMotion.standardOrSnap<androidx.compose.ui.unit.Dp>()
    val track by animateColorAsState(if (checked) c.invertedBg else Color.Transparent, spec, label = "track")
    val thumbColor by animateColorAsState(if (checked) c.invertedText else c.inkMuted, spec, label = "thumbColor")
    val thumbX by animateDpAsState(if (checked) 25.dp else 8.dp, dpSpec, label = "thumb")
    val thumbSize by animateDpAsState(if (checked) 22.dp else 16.dp, dpSpec, label = "thumbSize")
    val interaction = if (onCheckedChange != null) {
        Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .then(interaction)
            .alpha(if (enabled) 1f else 0.38f)
            .size(width = 52.dp, height = 32.dp)
            .clip(EscShapes.pill)
            .background(track)
            .border(1.6.dp, if (checked) c.invertedBg else c.inkMuted, EscShapes.pill),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbX)
                .size(thumbSize)
                .clip(EscShapes.pill)
                .background(thumbColor)
        )
    }
}

/**
 * A settings row whose whole surface toggles [checked] (Role.Switch, one TalkBack node). When
 * [lockedReason] is set the row shows a lock and the reason under the subtitle, and taps still
 * reach [onCheckedChange] so the caller can explain or ask for the friend code.
 */
@Composable
fun EscSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    lockedReason: String? = null,
    leading: (@Composable () -> Unit)? = null
) {
    val c = EscTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = EscSpacing.m),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = EscType.titleSmall, color = if (enabled) c.ink else c.inkMuted)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = EscType.bodySmall, color = c.inkMuted)
            }
            if (lockedReason != null) {
                Spacer(Modifier.height(EscSpacing.xs))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(EscIcons.Lock, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(lockedReason, style = EscType.bodySmall, color = c.inkMuted)
                }
            }
        }
        Spacer(Modifier.width(EscSpacing.m))
        EscSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun EscCheckbox(checked: Boolean, enabled: Boolean) {
    val c = EscTheme.colors
    val bg by animateColorAsState(if (checked) c.invertedBg else Color.Transparent, EscMotion.standardOrSnap(), label = "checkBg")
    Box(
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.38f)
            .size(24.dp)
            .clip(EscShapes.extraSmall)
            .background(bg)
            .border(1.6.dp, if (checked) c.invertedBg else c.inkMuted, EscShapes.extraSmall),
        contentAlignment = Alignment.Center
    ) {
        if (checked) Icon(EscIcons.Check, contentDescription = null, tint = c.invertedText, modifier = Modifier.size(18.dp))
    }
}

/** A checkbox with its label; the whole row toggles (Role.Checkbox) and is read as one node. */
@Composable
fun EscCheckboxRow(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true
) {
    val c = EscTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = EscSpacing.touchTarget)
            .clip(EscShapes.small)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(vertical = EscSpacing.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        EscCheckbox(checked, enabled)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(text, style = EscType.body, color = if (enabled) c.ink else c.inkMuted)
            if (subtitle != null) Text(subtitle, style = EscType.bodySmall, color = c.inkMuted)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Segmented control & rows
// ---------------------------------------------------------------------------------------------

/**
 * A single choice from a few options, drawn as a pill of segments. At large font sizes, when a
 * label would have to break mid-word, the options stack vertically instead.
 */
@Composable
fun <T> SegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val c = EscTheme.colors
    val fontScale = LocalDensity.current.fontScale
    val stacked = fontScale > 1.3f && options.any { label(it).length > SEGMENT_STACK_LABEL_CHARS }
    val segment: @Composable (T, Modifier) -> Unit = { option, segModifier ->
        val isSel = option == selected
        val bg by animateColorAsState(if (isSel) c.invertedBg else Color.Transparent, EscMotion.standardOrSnap(), label = "seg")
        Box(
            modifier = segModifier
                .heightIn(min = 44.dp)
                .clip(if (stacked) EscShapes.small else EscShapes.pill)
                .background(bg)
                .selectable(selected = isSel, enabled = enabled, role = Role.RadioButton) { onSelect(option) }
                .padding(horizontal = EscSpacing.s, vertical = EscSpacing.s),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label(option),
                style = EscType.button.copy(fontSize = EscType.bodySmall.fontSize),
                color = when {
                    isSel -> c.invertedText
                    enabled -> c.ink
                    else -> c.inkFaint
                },
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
    }
    if (stacked) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(EscShapes.medium)
                .background(c.surfaceSunken)
                .padding(EscSpacing.xs)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(EscSpacing.xs)
        ) {
            options.forEach { option -> segment(option, Modifier.fillMaxWidth()) }
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clip(EscShapes.pill)
                .background(c.surfaceSunken)
                .padding(EscSpacing.xs)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(EscSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEach { option -> segment(option, Modifier.weight(1f)) }
        }
    }
}

/** Labels longer than this stack the segmented control at large font sizes. */
private const val SEGMENT_STACK_LABEL_CHARS = 9

/** A settings-style row: title + subtitle on the left, [trailing] on the right. Titles wrap. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitleColor: Color? = null,
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    val c = EscTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = EscSpacing.touchTarget)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = EscSpacing.m),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(14.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = EscType.titleSmall, color = c.ink)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(text = subtitle, style = EscType.bodySmall, color = subtitleColor ?: c.inkMuted)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(EscSpacing.m))
            trailing()
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Lists & codes
// ---------------------------------------------------------------------------------------------

/** A calm bullet list. */
@Composable
fun BulletList(items: List<String>, modifier: Modifier = Modifier, color: Color? = null) {
    val c = EscTheme.colors
    Column(modifier) {
        items.forEach { item ->
            Row(Modifier.padding(vertical = 6.dp)) {
                Box(
                    Modifier
                        .padding(top = 8.dp)
                        .size(6.dp)
                        .clip(EscShapes.pill)
                        .background(c.ink)
                )
                Spacer(Modifier.width(14.dp))
                Text(item, style = EscType.body, color = color ?: c.ink)
            }
        }
    }
}

/**
 * Shows a friend code (or a one-time code) in large mono groups, two groups per line. Screen
 * readers hear it spelled one character at a time, group by group.
 */
@Composable
fun FriendCodeDisplay(code: String, modifier: Modifier = Modifier, caption: String? = null) {
    val c = EscTheme.colors
    val groups = code.split('-').filter { it.isNotEmpty() }
    val spoken = groups.joinToString(", ") { g -> g.toCharArray().joinToString(" ") }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(EscShapes.medium)
            .background(c.surfaceSunken)
            .padding(vertical = EscSpacing.xl, horizontal = EscSpacing.m)
            .clearAndSetSemantics { contentDescription = listOfNotNull(spoken, caption).joinToString(". ") },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        groups.chunked(2).forEach { line ->
            Text(
                line.joinToString("-"),
                style = EscType.numberLarge.copy(fontSize = 26.sp, lineHeight = 38.sp),
                color = c.ink,
                textAlign = TextAlign.Center
            )
        }
        if (caption != null) {
            Spacer(Modifier.height(EscSpacing.s))
            Text(caption, style = EscType.bodySmall, color = c.inkMuted, textAlign = TextAlign.Center)
        }
    }
}
