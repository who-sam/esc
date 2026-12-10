package app.esc.hell.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------------------------------------
// Surfaces & text
// ---------------------------------------------------------------------------------------------

@Composable
fun EscCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    borderColor: Color? = null,
    containerColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(EscSpacing.card),
    content: @Composable ColumnScope.() -> Unit
) {
    val c = EscTheme.colors
    val shape = EscShapes.large
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor ?: c.surface)
            .border(1.dp, borderColor ?: c.hairline, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content
    )
}

/** Small caps section title. Marked as a heading so screen readers can jump between sections. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, color: Color? = null) {
    Text(
        text = text.uppercase(),
        // Wide tracking eats the line at large font sizes: halve it there.
        style = if (LocalDensity.current.fontScale > 1.3f) EscType.label.copy(letterSpacing = EscType.label.letterSpacing * 0.5f) else EscType.label,
        color = color ?: EscTheme.colors.inkMuted,
        modifier = modifier.semantics { heading() }
    )
}

@Composable
fun ScreenHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Text(text = title, style = EscType.headline, color = c.ink, modifier = Modifier.semantics { heading() })
        if (subtitle != null) {
            Spacer(Modifier.height(EscSpacing.xs))
            Text(text = subtitle, style = EscType.bodySmall, color = c.inkMuted)
        }
    }
}

/** The tone of a [Banner]. Each tone has its own icon, so it never relies on colour alone. */
enum class BannerTone { INFO, GROWTH, ATTENTION, ALERT }

@Composable
fun Banner(
    text: String,
    modifier: Modifier = Modifier,
    isAlert: Boolean = true,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) = Banner(
    text = text,
    tone = if (isAlert) BannerTone.ALERT else BannerTone.INFO,
    modifier = modifier,
    actionLabel = actionLabel,
    onAction = onAction
)

/**
 * A one-line-or-more notice. ALERT and ATTENTION banners are announced politely by screen
 * readers when they appear. The action is a full 48dp target.
 */
@Composable
fun Banner(
    text: String,
    tone: BannerTone,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    icon: ImageVector? = null
) {
    val c = EscTheme.colors
    val (container, accent, defaultIcon) = when (tone) {
        BannerTone.INFO -> Triple(c.surfaceSunken, c.ink, EscIcons.Info)
        BannerTone.GROWTH -> Triple(c.growthMuted, c.growth, EscIcons.Sprout)
        BannerTone.ATTENTION -> Triple(c.attentionContainer, c.attention, EscIcons.Attention)
        BannerTone.ALERT -> Triple(c.alertContainer, c.alert, EscIcons.Warning)
    }
    val announce = tone == BannerTone.ALERT || tone == BannerTone.ATTENTION
    val hasAction = actionLabel != null && onAction != null
    // At large font sizes the action moves under the text, so the text keeps the full width.
    val stacked = hasAction && LocalDensity.current.fontScale > BANNER_STACK_FONT_SCALE
    val action: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .heightIn(min = EscSpacing.touchTarget)
                .widthIn(min = EscSpacing.touchTarget)
                .clip(EscShapes.small)
                .clickable(role = Role.Button, onClick = { onAction?.invoke() })
                .padding(horizontal = EscSpacing.m),
            contentAlignment = Alignment.Center
        ) {
            Text(text = actionLabel.orEmpty(), style = EscType.button, color = accent, textAlign = TextAlign.Center)
        }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(EscShapes.medium)
            .background(container)
            .padding(start = EscSpacing.l, end = if (hasAction && !stacked) EscSpacing.xs else EscSpacing.l)
            .padding(vertical = EscSpacing.xs)
            .then(if (announce) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
        verticalAlignment = if (stacked) Alignment.Top else Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon ?: defaultIcon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier
                .then(if (stacked) Modifier.padding(top = EscSpacing.s + 2.dp) else Modifier)
                .size(20.dp)
        )
        Spacer(Modifier.width(EscSpacing.m))
        Column(Modifier.weight(1f)) {
            Text(
                text = text,
                style = EscType.bodySmall,
                color = c.ink,
                modifier = Modifier.padding(vertical = EscSpacing.s)
            )
            // Shifted left by its own padding so the label lines up with the text above it.
            if (stacked) Box(Modifier.offset(x = -EscSpacing.m)) { action() }
        }
        if (hasAction && !stacked) {
            Spacer(Modifier.width(EscSpacing.xs))
            action()
        }
    }
}

private const val BANNER_STACK_FONT_SCALE = 1.3f

// ---------------------------------------------------------------------------------------------
// Buttons
// ---------------------------------------------------------------------------------------------

/** Max lines for button labels: two lines at large font sizes, then the button grows taller. */
private const val BUTTON_MAX_LINES = 2

@Composable
private fun ButtonLabel(text: String, color: Color, icon: ImageVector?, iconSize: Int, gap: Int) {
    if (icon != null) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(iconSize.dp))
        Spacer(Modifier.width(gap.dp))
    }
    Text(
        text = text,
        style = EscType.button,
        color = color,
        maxLines = BUTTON_MAX_LINES,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center
    )
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    icon: ImageVector? = null
) {
    val c = EscTheme.colors
    val bg by animateColorAsState(
        when {
            !enabled -> c.surfaceSunken
            danger -> c.alert
            else -> c.invertedBg
        },
        EscMotion.standardOrSnap(),
        label = "primaryBg"
    )
    val fg = when {
        !enabled -> c.inkFaint
        danger -> c.onAlert
        else -> c.invertedText
    }
    Row(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(EscShapes.pill)
            .background(bg)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = EscSpacing.xl, vertical = EscSpacing.m),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ButtonLabel(text, fg, icon, iconSize = 20, gap = 10)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    compact: Boolean = false
) {
    val c = EscTheme.colors
    val fg = if (enabled) c.ink else c.inkFaint
    Row(
        modifier = modifier
            // Compact buttons draw 40dp tall but still take a 48dp touch target.
            .minimumInteractiveComponentSize()
            .heightIn(min = if (compact) 40.dp else 56.dp)
            .clip(EscShapes.pill)
            .border(1.dp, if (enabled) c.strongLine.copy(alpha = 0.5f) else c.hairline, EscShapes.pill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) EscSpacing.l else EscSpacing.xl, vertical = EscSpacing.s),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ButtonLabel(text, fg, icon, iconSize = 18, gap = 8)
    }
}

/**
 * A quiet text-only button for low-emphasis actions ("I slipped", "Not now"). Still 48dp tall.
 * [color] defaults to muted ink.
 */
@Composable
fun TertiaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    color: Color? = null
) {
    val c = EscTheme.colors
    val fg = if (enabled) color ?: c.inkMuted else c.inkFaint
    Row(
        modifier = modifier
            .heightIn(min = EscSpacing.touchTarget)
            .clip(EscShapes.pill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = EscSpacing.l, vertical = EscSpacing.s),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ButtonLabel(text, fg, icon, iconSize = 18, gap = 8)
    }
}

/**
 * A caption that explains why the button above or below it is disabled. Announced politely when it
 * changes. Shows nothing when [reason] is null.
 */
@Composable
fun DisabledReason(reason: String?, modifier: Modifier = Modifier) {
    if (reason.isNullOrBlank()) return
    Text(
        text = reason,
        style = EscType.bodySmall,
        color = EscTheme.colors.inkMuted,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = EscSpacing.xs)
            .semantics { liveRegion = LiveRegionMode.Polite }
    )
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(EscTheme.colors.hairline)
    )
}

@Composable
fun IconAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color? = null
) {
    Box(
        modifier = modifier
            .size(EscSpacing.touchTarget)
            .clip(EscShapes.pill)
            .clickable(onClick = onClick, role = Role.Button),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint ?: EscTheme.colors.ink, modifier = Modifier.size(22.dp))
    }
}
