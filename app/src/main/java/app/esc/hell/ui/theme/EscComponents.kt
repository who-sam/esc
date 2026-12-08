package app.esc.hell.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------
// Surfaces & text
// ---------------------------------------------------------------------------------------------

@Composable
fun EscCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    borderColor: Color? = null,
    containerColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val c = EscTheme.colors
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor ?: c.surface)
            .border(1.dp, borderColor ?: c.hairline, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, color: Color? = null) {
    Text(
        text = text.uppercase(),
        style = EscType.label,
        color = color ?: EscTheme.colors.inkMuted,
        modifier = modifier
    )
}

@Composable
fun ScreenHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Text(text = title, style = EscType.headline, color = c.ink)
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(text = subtitle, style = EscType.bodySmall, color = c.inkMuted)
        }
    }
}

@Composable
fun Banner(
    text: String,
    modifier: Modifier = Modifier,
    isAlert: Boolean = true,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val c = EscTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (isAlert) c.alertContainer else c.surfaceSunken)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isAlert) EscIcons.Warning else EscIcons.Shield,
            contentDescription = null,
            tint = if (isAlert) c.alert else c.ink,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(text = text, style = EscType.bodySmall, color = c.ink, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = actionLabel,
                style = EscType.button,
                color = if (isAlert) c.alert else c.ink,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Buttons & controls
// ---------------------------------------------------------------------------------------------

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
    val bg = when {
        !enabled -> c.surfaceSunken
        danger -> c.alert
        else -> c.invertedBg
    }
    val fg = when {
        !enabled -> c.inkFaint
        danger -> c.onAlert
        else -> c.invertedText
    }
    Row(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text = text, style = EscType.button, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            .heightIn(min = if (compact) 40.dp else 56.dp)
            .clip(CircleShape)
            .border(1.dp, if (enabled) c.strongLine.copy(alpha = 0.5f) else c.hairline, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) 16.dp else 24.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text = text, style = EscType.button, color = fg, maxLines = 1)
    }
}

@Composable
fun EscSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val c = EscTheme.colors
    val track by animateColorAsState(if (checked) c.invertedBg else Color.Transparent, tween(160), label = "track")
    val thumbColor by animateColorAsState(if (checked) c.invertedText else c.inkMuted, tween(160), label = "thumbColor")
    val thumbX by animateDpAsState(if (checked) 25.dp else 8.dp, tween(160), label = "thumb")
    val thumbSize by animateDpAsState(if (checked) 22.dp else 16.dp, tween(160), label = "thumbSize")
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.38f)
            .size(width = 52.dp, height = 32.dp)
            .clip(CircleShape)
            .background(track)
            .border(1.6.dp, if (checked) c.invertedBg else c.inkMuted, CircleShape)
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbX)
                .size(thumbSize)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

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
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(c.surfaceSunken)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { option ->
            val isSel = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(CircleShape)
                    .background(if (isSel) c.invertedBg else Color.Transparent)
                    .clickable(enabled = enabled, role = Role.RadioButton) { onSelect(option) },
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
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun EscChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = EscTheme.colors
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(CircleShape)
            .background(if (selected) c.invertedBg else Color.Transparent)
            .border(1.dp, if (selected) c.invertedBg else c.hairline, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = EscType.bodySmall,
            color = if (selected) c.invertedText else c.ink,
            maxLines = 1
        )
    }
}

@Composable
fun Tag(text: String, modifier: Modifier = Modifier, inverted: Boolean = false, alert: Boolean = false) {
    val c = EscTheme.colors
    val bg = when {
        alert -> c.alertContainer
        inverted -> c.invertedBg
        else -> c.surfaceSunken
    }
    val fg = when {
        alert -> c.alert
        inverted -> c.invertedText
        else -> c.ink
    }
    Text(
        text = text.uppercase(),
        style = EscType.label.copy(fontSize = EscType.label.fontSize * 0.92f),
        color = fg,
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        maxLines = 1
    )
}

/** A settings-style row: title + subtitle on the left, [trailing] on the right. */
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
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(14.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = EscType.titleSmall, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(text = subtitle, style = EscType.bodySmall, color = subtitleColor ?: c.inkMuted)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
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
fun AppIcon(
    bitmap: ImageBitmap?,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    grayscale: Boolean = false
) {
    val c = EscTheme.colors
    val filter = remember(grayscale) {
        if (grayscale) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f)),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (grayscale) 0.75f else 1f),
                colorFilter = filter
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(c.surfaceSunken),
                contentAlignment = Alignment.Center
            ) {
                Text(label.take(1).uppercase(), style = EscType.title, color = c.ink)
            }
        }
    }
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
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick, role = Role.Button),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint ?: EscTheme.colors.ink, modifier = Modifier.size(22.dp))
    }
}

// ---------------------------------------------------------------------------------------------
// Dial
// ---------------------------------------------------------------------------------------------

/**
 * Tick ring. [progress] 0..1 lights ticks clockwise from 12 o'clock.
 * When [onDrag] is set, dragging around the ring reports *continuous* angle deltas (no jump
 * when crossing 12 o'clock) so the caller can accumulate and snap values.
 */
@Composable
fun TickDial(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 260.dp,
    tickCount: Int = 60,
    showHandle: Boolean = false,
    onDrag: ((deltaTurns: Float) -> Unit)? = null,
    onTapAt: ((turns: Float) -> Unit)? = null,
    center: @Composable BoxScope.() -> Unit
) {
    val c = EscTheme.colors
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), tween(220), label = "dial")
    val dragCb by rememberUpdatedState(onDrag)
    val tapCb by rememberUpdatedState(onTapAt)

    fun angleTurns(p: Offset, w: Float, h: Float): Float {
        var deg = Math.toDegrees(atan2((p.y - h / 2f).toDouble(), (p.x - w / 2f).toDouble())) + 90.0
        if (deg < 0) deg += 360.0
        return (deg / 360.0).toFloat()
    }

    val gestures = if (onDrag != null || onTapAt != null) {
        var lastTurns by remember { mutableFloatStateOf(0f) }
        Modifier
            .pointerInput(Unit) {
                detectTapGestures { pos -> tapCb?.invoke(angleTurns(pos, this.size.width.toFloat(), this.size.height.toFloat())) }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { pos -> lastTurns = angleTurns(pos, this.size.width.toFloat(), this.size.height.toFloat()) }
                ) { change, _ ->
                    change.consume()
                    val t = angleTurns(change.position, this.size.width.toFloat(), this.size.height.toFloat())
                    var d = t - lastTurns
                    if (d > 0.5f) d -= 1f
                    if (d < -0.5f) d += 1f
                    lastTurns = t
                    dragCb?.invoke(d)
                }
            }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .size(size)
            .then(gestures),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val ctr = Offset(this.size.width / 2f, this.size.height / 2f)
            val outer = this.size.minDimension / 2f - 6.dp.toPx()
            val major = 14.dp.toPx()
            val minor = 8.dp.toPx()
            val lit = (animated * tickCount).roundToInt()
            for (i in 0 until tickCount) {
                val a = ((i.toFloat() / tickCount) * 360f - 90f) * (PI / 180.0)
                val isMajor = i % 5 == 0
                val len = if (isMajor) major else minor
                val cosA = cos(a).toFloat()
                val sinA = sin(a).toFloat()
                val on = i < lit
                drawLine(
                    color = if (on) c.ink else c.hairline,
                    start = Offset(ctr.x + (outer - len) * cosA, ctr.y + (outer - len) * sinA),
                    end = Offset(ctr.x + outer * cosA, ctr.y + outer * sinA),
                    strokeWidth = if (on) 2.4.dp.toPx() else 1.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            val inner = outer - major - 12.dp.toPx()
            drawCircle(color = c.hairline, radius = inner, center = ctr, style = Stroke(1.dp.toPx()))
            if (showHandle || animated > 0f) {
                val a = (animated * 360f - 90f) * (PI / 180.0)
                val r = inner
                val dot = Offset(ctr.x + r * cos(a).toFloat(), ctr.y + r * sin(a).toFloat())
                drawCircle(color = c.background, radius = 9.dp.toPx(), center = dot)
                drawCircle(color = c.ink, radius = if (showHandle) 7.dp.toPx() else 4.5.dp.toPx(), center = dot)
            }
        }
        Box(contentAlignment = Alignment.Center, content = center)
    }
}

/** Duration picker built on [TickDial]: 1 full turn = [maxMinutes]. Haptic tick per step. */
@Composable
fun DurationDial(
    minutes: Int,
    onMinutesChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    minMinutes: Int = 5,
    maxMinutes: Int = 180,
    step: Int = 5,
    size: Dp = 260.dp,
    caption: String
) {
    val c = EscTheme.colors
    val haptics = LocalHapticFeedback.current
    val currentMinutes by rememberUpdatedState(minutes)
    var accumulated by remember { mutableFloatStateOf(minutes.toFloat()) }

    fun emit(raw: Float) {
        val snapped = ((raw / step).roundToInt() * step).coerceIn(minMinutes, maxMinutes)
        if (snapped != currentMinutes) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onMinutesChange(snapped)
        }
    }

    TickDial(
        progress = minutes / maxMinutes.toFloat(),
        modifier = modifier,
        size = size,
        showHandle = true,
        onDrag = { d ->
            if (kotlin.math.abs(accumulated - currentMinutes) > step) accumulated = currentMinutes.toFloat()
            accumulated = (accumulated + d * maxMinutes).coerceIn(minMinutes.toFloat(), maxMinutes.toFloat())
            emit(accumulated)
        },
        onTapAt = { t ->
            accumulated = (t * maxMinutes).coerceAtLeast(minMinutes.toFloat())
            emit(accumulated)
        }
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = formatMinutesLong(minutes), style = EscType.numberLarge, color = c.ink)
            Spacer(Modifier.height(4.dp))
            Text(text = caption, style = EscType.label, color = c.inkMuted)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// PIN
// ---------------------------------------------------------------------------------------------

@Composable
fun PinDots(length: Int, modifier: Modifier = Modifier, slots: Int = 4, error: Boolean = false) {
    val c = EscTheme.colors
    Row(
        modifier = modifier.height(20.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val count = maxOf(slots, length)
        repeat(count) { i ->
            val filled = i < length
            Box(
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(if (filled) (if (error) c.alert else c.ink) else Color.Transparent)
                    .border(1.4.dp, if (error) c.alert else c.ink.copy(alpha = if (filled) 1f else 0.45f), CircleShape)
            )
        }
    }
}

/**
 * Numeric keypad. Calls [onSubmit] from the check key (4–8 digits).
 * [message] shows under the dots (errors / lockout).
 */
@Composable
fun PinPad(
    pin: String,
    onPinChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    minLength: Int = 4,
    maxLength: Int = 8,
    keySize: Dp = 72.dp
) {
    val c = EscTheme.colors
    val haptics = LocalHapticFeedback.current
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        PinDots(length = pin.length, error = isError)
        Box(Modifier.height(36.dp), contentAlignment = Alignment.Center) {
            if (message != null) {
                Text(
                    text = message,
                    style = EscType.bodySmall,
                    color = if (isError) c.alert else c.inkMuted,
                    textAlign = TextAlign.Center
                )
            }
        }
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "DEL", "0", "OK")
        keys.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                row.forEach { key ->
                    val okReady = key == "OK" && pin.length >= minLength && enabled
                    val keyEnabled = enabled && when (key) {
                        "DEL" -> pin.isNotEmpty()
                        "OK" -> okReady
                        else -> pin.length < maxLength
                    }
                    Box(
                        modifier = Modifier
                            .padding(vertical = 5.dp)
                            .size(keySize)
                            .clip(CircleShape)
                            .background(
                                when {
                                    okReady -> c.invertedBg
                                    key == "OK" || key == "DEL" -> Color.Transparent
                                    else -> c.surfaceSunken
                                }
                            )
                            .clickable(
                                enabled = keyEnabled,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(bounded = true)
                            ) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                when (key) {
                                    "DEL" -> onPinChange(pin.dropLast(1))
                                    "OK" -> onSubmit(pin)
                                    else -> onPinChange(pin + key)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        when (key) {
                            "DEL" -> Icon(
                                EscIcons.Backspace, "Delete",
                                tint = if (keyEnabled) c.ink else c.inkFaint,
                                modifier = Modifier.size(24.dp)
                            )

                            "OK" -> Icon(
                                EscIcons.Check, "Confirm",
                                tint = if (okReady) c.invertedText else c.inkFaint,
                                modifier = Modifier.size(26.dp)
                            )

                            else -> Text(
                                text = key,
                                style = EscType.headline,
                                color = if (enabled) c.ink else c.inkFaint
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Charts
// ---------------------------------------------------------------------------------------------

@Composable
fun WeekBars(
    labels: List<String>,
    values: List<Int>,
    modifier: Modifier = Modifier,
    highlightIndex: Int = values.lastIndex,
    valueFormatter: (Int) -> String = { it.toString() }
) {
    val c = EscTheme.colors
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(170.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        values.forEachIndexed { i, v ->
            val frac by animateFloatAsState(v / max.toFloat(), tween(400), label = "bar$i")
            val hl = i == highlightIndex
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (v > 0) valueFormatter(v) else "",
                    style = EscType.label,
                    color = if (hl) c.ink else c.inkMuted,
                    maxLines = 1
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .width(14.dp)
                        .height(110.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(c.surfaceSunken)
                    )
                    if (v > 0) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(frac.coerceAtLeast(0.08f))
                                .clip(CircleShape)
                                .background(if (hl) c.ink else c.inkMuted)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = labels.getOrElse(i) { "" },
                    style = EscType.label,
                    color = if (hl) c.ink else c.inkMuted
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Formatting
// ---------------------------------------------------------------------------------------------

fun formatDurationTimer(remainingMs: Long): String {
    val totalSecs = ((remainingMs + 999) / 1000L).coerceAtLeast(0L)
    val hrs = totalSecs / 3600L
    val mins = (totalSecs % 3600L) / 60L
    val secs = totalSecs % 60L
    return if (hrs > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", hrs, mins, secs) else String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
}

fun formatMinutesLong(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> "${m}m"
        m == 0 -> "${h}h"
        else -> "${h}h ${m}m"
    }
}

fun formatMinuteOfDay(minuteOfDay: Int, is24h: Boolean = true): String {
    val clamped = minuteOfDay.coerceIn(0, 1439)
    val h = clamped / 60
    val m = clamped % 60
    if (is24h) return String.format(java.util.Locale.US, "%02d:%02d", h, m)
    val suffix = if (h < 12) "AM" else "PM"
    val h12 = if (h % 12 == 0) 12 else h % 12
    return String.format(java.util.Locale.US, "%d:%02d %s", h12, m, suffix)
}
