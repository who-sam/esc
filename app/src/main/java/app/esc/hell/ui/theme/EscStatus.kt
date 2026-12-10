package app.esc.hell.ui.theme

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A state shown with icon + word + colour, never colour alone.
 * Screens map their domain states (health checks, verdicts) onto these.
 */
enum class StatusTone(val word: String) {
    OK("OK"),
    ATTENTION("Needs attention"),
    ALERT("Off"),
    OPTIONAL("Optional"),
    NEUTRAL("Info")
}

/** Colours and icon for a [StatusTone]. */
internal data class ToneStyle(val fg: Color, val container: Color, val glyphTint: Color, val icon: ImageVector)

@Composable
internal fun toneStyle(tone: StatusTone): ToneStyle {
    val c = EscTheme.colors
    return when (tone) {
        StatusTone.OK -> ToneStyle(c.ink, c.invertedBg, c.invertedText, EscIcons.Check)
        StatusTone.ATTENTION -> ToneStyle(c.attention, c.attentionContainer, c.attention, EscIcons.Attention)
        StatusTone.ALERT -> ToneStyle(c.alert, c.alertContainer, c.alert, EscIcons.Close)
        StatusTone.OPTIONAL -> ToneStyle(c.inkMuted, Color.Transparent, c.inkMuted, EscIcons.Optional)
        StatusTone.NEUTRAL -> ToneStyle(c.inkMuted, c.surfaceSunken, c.ink, EscIcons.Info)
    }
}

/**
 * A round status badge with a glyph inside (check, !, x, dashed ring). Decorative by itself: put it
 * in a row that also says the word, or pass [contentDescription].
 */
@Composable
fun StatusDot(
    tone: StatusTone,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    contentDescription: String? = null
) {
    val s = toneStyle(tone)
    val container by animateColorAsState(s.container, EscMotion.standardOrSnap(), label = "dot")
    Box(
        modifier = modifier
            .size(size)
            .clip(EscShapes.pill)
            .background(container)
            .then(
                if (contentDescription != null) Modifier.semantics { this.stateDescription = contentDescription } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        val glyph = if (tone == StatusTone.OPTIONAL) size else size * 0.55f
        Icon(s.icon, contentDescription = null, tint = s.glyphTint, modifier = Modifier.size(glyph))
    }
}

/**
 * A health checklist row: status badge, title, detail, the state word, and an optional fix action.
 * TalkBack reads it as one node ("Guard, Needs attention, Turn it back on") with the action as the
 * click when [onAction] is set.
 */
@Composable
fun HealthRow(
    title: String,
    tone: StatusTone,
    modifier: Modifier = Modifier,
    detail: String? = null,
    stateLabel: String = tone.word,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val c = EscTheme.colors
    val s = toneStyle(tone)
    val clickable = onAction != null
    // At large font sizes a pill beside the text squeezes it into a narrow column: stack it below.
    val stacked = LocalDensity.current.fontScale > STACK_FONT_SCALE
    val pill: (@Composable () -> Unit)? = if (actionLabel != null && clickable) {
        {
            Box(
                Modifier
                    .clip(EscShapes.pill)
                    .border(1.dp, if (tone == StatusTone.OK) c.hairline else s.fg.copy(alpha = 0.6f), EscShapes.pill)
                    .padding(horizontal = 14.dp, vertical = EscSpacing.s),
                contentAlignment = Alignment.Center
            ) {
                Text(actionLabel, style = EscType.button.copy(fontSize = EscType.bodySmall.fontSize), color = c.ink, textAlign = TextAlign.Center)
            }
        }
    } else null
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(onAction?.let { Modifier.clickable(role = Role.Button, onClickLabel = actionLabel, onClick = it) } ?: Modifier)
            .semantics(mergeDescendants = true) { stateDescription = stateLabel }
            .padding(vertical = EscSpacing.m),
        verticalAlignment = if (stacked) Alignment.Top else Alignment.CenterVertically
    ) {
        StatusDot(tone)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = EscType.titleSmall, color = c.ink)
            Spacer(Modifier.height(2.dp))
            Text(
                text = stateLabel.uppercase(),
                style = EscType.label,
                color = if (tone == StatusTone.OK || tone == StatusTone.NEUTRAL) c.inkMuted else s.fg
            )
            if (detail != null) {
                Spacer(Modifier.height(2.dp))
                Text(detail, style = EscType.bodySmall, color = c.inkMuted)
            }
            if (stacked && pill != null) {
                Spacer(Modifier.height(EscSpacing.s))
                pill()
            }
        }
        if (!stacked && pill != null) {
            Spacer(Modifier.width(EscSpacing.m))
            pill()
        }
    }
}

/** Above this font scale, row actions move under their text. */
private const val STACK_FONT_SCALE = 1.3f

/**
 * The big status shield at the top of the Protection tab. OK draws a calm ink shield with a check
 * and a slow halo; ATTENTION an amber shield with "!"; ALERT an outlined red shield with an x. The
 * glyph pops when the state changes. With reduced motion everything is static.
 */
@Composable
fun HealthHero(
    tone: StatusTone,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    shieldSize: Dp = 112.dp
) {
    val c = EscTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clip(EscShapes.large).clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {
                stateDescription = tone.word
                liveRegion = LiveRegionMode.Polite
            }
            .padding(vertical = EscSpacing.l),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AnimatedShield(tone, shieldSize)
        Spacer(Modifier.height(EscSpacing.l))
        Text(title, style = EscType.headline, color = c.ink, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        if (subtitle != null) {
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = EscType.body, color = c.inkMuted, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun AnimatedShield(tone: StatusTone, size: Dp) {
    val c = EscTheme.colors
    val reduced = EscMotion.reduced
    val s = toneStyle(tone)
    val fill by animateColorAsState(
        when (tone) {
            StatusTone.OK -> c.invertedBg
            StatusTone.ATTENTION -> c.attentionContainer
            StatusTone.ALERT -> c.alertContainer
            else -> c.surfaceSunken
        },
        EscMotion.emphasizedOrSnap(), label = "shieldFill"
    )
    val outline by animateColorAsState(if (tone == StatusTone.OK) c.invertedBg else s.fg, EscMotion.emphasizedOrSnap(), label = "shieldLine")
    val halo = if (reduced || tone == StatusTone.ALERT) {
        0f
    } else {
        val t = rememberInfiniteTransition(label = "halo")
        val v by t.animateFloat(0f, 1f, infiniteRepeatable(tween(if (tone == StatusTone.OK) 4200 else 2200, easing = LinearEasing), RepeatMode.Restart), label = "haloT")
        v
    }
    val haloColor = if (tone == StatusTone.OK) c.ink else c.attention

    Box(Modifier.size(size * 1.5f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val shieldW = size.toPx()
            val origin = Offset((this.size.width - shieldW) / 2f, (this.size.height - shieldW) / 2f)
            if (!reduced && tone != StatusTone.ALERT) {
                // Two soft rings drifting out from the shield, offset by half a cycle.
                for (k in 0..1) {
                    val p = (halo + k * 0.5f) % 1f
                    drawCircle(
                        color = haloColor.copy(alpha = 0.10f * (1f - p)),
                        radius = shieldW * (0.52f + 0.22f * p),
                        style = Stroke(1.5.dp.toPx())
                    )
                }
            } else if (tone != StatusTone.ALERT) {
                drawCircle(haloColor.copy(alpha = 0.08f), radius = shieldW * 0.62f, style = Stroke(1.5.dp.toPx()))
            }
            translate(origin.x, origin.y) {
                scale(shieldW / 24f, pivot = Offset.Zero) {
                    val path = shieldPath()
                    drawPath(path, fill)
                    drawPath(path, outline, style = Stroke(width = 1.2f, join = StrokeJoin.Round))
                }
            }
        }
        AnimatedContent(
            targetState = tone,
            transitionSpec = {
                if (reduced) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                else (scaleIn(EscMotion.emphasized(), initialScale = 0.6f) + fadeIn(EscMotion.standard())) togetherWith fadeOut(EscMotion.standard())
            },
            label = "shieldGlyph"
        ) { t ->
            val st = toneStyle(t)
            Canvas(Modifier.size(size * 0.36f)) { drawGlyph(t, if (t == StatusTone.OK) c.invertedText else st.fg) }
        }
    }
}

/** Shield outline on a 24-unit grid (matches [EscIcons.Shield]). */
private fun shieldPath() = Path().apply {
    moveTo(12f, 2.2f); lineTo(20.2f, 5.4f); lineTo(20.2f, 11.4f)
    cubicTo(20.2f, 16.3f, 16.6f, 20.1f, 12f, 21.8f)
    cubicTo(7.4f, 20.1f, 3.8f, 16.3f, 3.8f, 11.4f)
    lineTo(3.8f, 5.4f); close()
}

private fun DrawScope.drawGlyph(tone: StatusTone, color: Color) {
    val w = size.width
    val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (tone) {
        StatusTone.OK -> drawPath(Path().apply {
            moveTo(w * 0.18f, w * 0.52f); lineTo(w * 0.42f, w * 0.75f); lineTo(w * 0.84f, w * 0.27f)
        }, color, style = stroke)
        StatusTone.ATTENTION -> {
            drawLine(color, Offset(w / 2, w * 0.14f), Offset(w / 2, w * 0.6f), stroke.width, StrokeCap.Round)
            drawCircle(color, radius = stroke.width * 0.7f, center = Offset(w / 2, w * 0.86f))
        }
        StatusTone.ALERT -> {
            drawLine(color, Offset(w * 0.22f, w * 0.22f), Offset(w * 0.78f, w * 0.78f), stroke.width, StrokeCap.Round)
            drawLine(color, Offset(w * 0.78f, w * 0.22f), Offset(w * 0.22f, w * 0.78f), stroke.width, StrokeCap.Round)
        }
        else -> drawCircle(color, radius = w * 0.3f, style = stroke)
    }
}

/** A small pill with icon + word, e.g. for the top bar ("PROTECTED"). */
@Composable
fun StatusPill(
    tone: StatusTone,
    text: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null
) {
    val c = EscTheme.colors
    val s = toneStyle(tone)
    val bg = when (tone) {
        StatusTone.OK, StatusTone.NEUTRAL, StatusTone.OPTIONAL -> c.surfaceSunken
        else -> s.container
    }
    Row(
        modifier = modifier
            .then(if (onClick != null) Modifier.minimumInteractiveComponentSize() else Modifier)
            .heightIn(min = 36.dp)
            .clip(EscShapes.pill)
            .background(bg)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) { stateDescription = tone.word }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            if (tone == StatusTone.OK) EscIcons.ShieldCheck else s.icon,
            contentDescription = null,
            tint = if (tone == StatusTone.OK) c.ink else s.fg,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(EscSpacing.s))
        Text(text.uppercase(), style = EscType.labelLarge, color = if (tone == StatusTone.OK) c.ink else s.fg, maxLines = 1)
    }
}
