package app.esc.hell.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------
// Dial
// ---------------------------------------------------------------------------------------------

/**
 * Tick ring. [progress] 0..1 lights ticks clockwise from 12 o'clock.
 * When [onDrag] is set, dragging around the ring reports *continuous* angle deltas (no jump
 * when crossing 12 o'clock) so the caller can accumulate and snap values.
 *
 * Screen readers hear it as a progress bar with [stateDescription] (for example "45 seconds
 * left"). When [onTapAt] is set they can also set it directly.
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
    stateDescription: String? = null,
    litColor: Color? = null,
    center: @Composable BoxScope.() -> Unit
) {
    val c = EscTheme.colors
    val lit = litColor ?: c.ink
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), EscMotion.standardOrSnap(), label = "dial")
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
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f)
                if (stateDescription != null) this.stateDescription = stateDescription
                if (onTapAt != null) setProgress { v -> tapCb?.invoke(v.coerceIn(0f, 1f)); true }
            }
            .then(gestures),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val ctr = Offset(this.size.width / 2f, this.size.height / 2f)
            val outer = this.size.minDimension / 2f - 6.dp.toPx()
            val major = 14.dp.toPx()
            val minor = 8.dp.toPx()
            val litCount = (animated * tickCount).roundToInt()
            for (i in 0 until tickCount) {
                val a = ((i.toFloat() / tickCount) * 360f - 90f) * (PI / 180.0)
                val isMajor = i % 5 == 0
                val len = if (isMajor) major else minor
                val cosA = cos(a).toFloat()
                val sinA = sin(a).toFloat()
                val on = i < litCount
                drawLine(
                    color = if (on) lit else c.hairline,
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
                val dot = Offset(ctr.x + inner * cos(a).toFloat(), ctr.y + inner * sin(a).toFloat())
                drawCircle(color = c.background, radius = 9.dp.toPx(), center = dot)
                drawCircle(color = lit, radius = if (showHandle) 7.dp.toPx() else 4.5.dp.toPx(), center = dot)
            }
        }
        Box(contentAlignment = Alignment.Center, content = center)
    }
}

// ---------------------------------------------------------------------------------------------
// Progress ring
// ---------------------------------------------------------------------------------------------

/**
 * The esc loop as a progress ring: an arc in the growth colour that fills clockwise from 12
 * o'clock, with the "escaping dot" riding its head. [center] holds the number.
 * [contentDescription] should say what the ring measures ("7 days to the 30-day mark").
 */
@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 200.dp,
    strokeWidth: Dp = 10.dp,
    color: Color? = null,
    trackColor: Color? = null,
    contentDescription: String? = null,
    center: @Composable BoxScope.() -> Unit = {}
) {
    val c = EscTheme.colors
    val arc = color ?: c.growth
    val track = trackColor ?: c.growthMuted
    val reduced = EscMotion.reduced
    val target = progress.coerceIn(0f, 1f)
    // Fills from empty the first time it is shown, then follows changes.
    val anim = remember { Animatable(if (reduced) target else 0f) }
    LaunchedEffect(target, reduced) {
        if (reduced) anim.snapTo(target) else anim.animateTo(target, tween(EscMotion.SLOW_MS, easing = EscMotion.emphasizedEasing))
    }

    Box(
        modifier
            .size(size)
            .semantics(mergeDescendants = true) {
                progressBarRangeInfo = ProgressBarRangeInfo(target, 0f..1f)
                if (contentDescription != null) this.contentDescription = contentDescription
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = strokeWidth.toPx()
            val r = this.size.minDimension / 2f - sw
            val topLeft = Offset(this.size.width / 2f - r, this.size.height / 2f - r)
            val box = Size(r * 2, r * 2)
            drawArc(track, 0f, 360f, false, topLeft, box, style = Stroke(sw))
            val animated = anim.value // read while drawing: only redraws per frame
            if (animated > 0f) {
                val sweep = 360f * animated
                drawArc(arc, -90f, sweep, false, topLeft, box, style = Stroke(sw, cap = StrokeCap.Round))
                val a = (sweep - 90f) * (PI / 180.0)
                val head = Offset(this.center.x + r * cos(a).toFloat(), this.center.y + r * sin(a).toFloat())
                drawCircle(c.background, radius = sw * 0.95f, center = head)
                drawCircle(c.ink, radius = sw * 0.62f, center = head)
            }
        }
        Box(contentAlignment = Alignment.Center, content = center)
    }
}

// ---------------------------------------------------------------------------------------------
// Week bars
// ---------------------------------------------------------------------------------------------

/**
 * A 7-bar chart in the growth colour. Tap a bar (or select it with TalkBack) to read its value.
 * The whole chart has a summary for screen readers ([description], else built from the values).
 * When every value is zero, [emptyText] shows instead of empty bars.
 */
@Composable
fun WeekBars(
    labels: List<String>,
    values: List<Int>,
    modifier: Modifier = Modifier,
    highlightIndex: Int = values.lastIndex,
    valueFormatter: (Int) -> String = { it.toString() },
    description: String? = null,
    emptyText: String? = null,
    spokenLabels: List<String> = labels
) {
    val c = EscTheme.colors
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    var selected by rememberSaveable(values.size) { mutableIntStateOf(highlightIndex) }
    val summary = description ?: values.indices.joinToString(", ") { i ->
        "${spokenLabels.getOrElse(i) { "" }} ${valueFormatter(values[i])}"
    }
    if (emptyText != null && values.all { it == 0 }) {
        Box(
            modifier
                .fillMaxWidth()
                .height(120.dp)
                .clip(EscShapes.medium)
                .background(c.surfaceSunken),
            contentAlignment = Alignment.Center
        ) {
            Text(emptyText, style = EscType.body, color = c.inkMuted, textAlign = TextAlign.Center, modifier = Modifier.padding(EscSpacing.l))
        }
        return
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = summary },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        values.forEachIndexed { i, v ->
            val frac by animateFloatAsState(v / max.toFloat(), EscMotion.emphasizedOrSnap(), label = "bar$i")
            val hl = i == selected
            val spoken = "${spokenLabels.getOrElse(i) { "" }}: ${valueFormatter(v)}"
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(EscShapes.small)
                    .selectable(selected = hl, role = Role.Tab, onClick = { selected = i })
                    .semantics(mergeDescendants = true) { contentDescription = spoken }
                    .padding(vertical = EscSpacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (v > 0 || hl) valueFormatter(v) else "",
                    style = if (hl) EscType.label.copy(color = c.ink) else EscType.label,
                    color = if (hl) c.ink else c.inkMuted,
                    maxLines = 1
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .width(if (hl) 18.dp else 14.dp)
                        .height(110.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(EscShapes.pill)
                            .background(c.surfaceSunken)
                    )
                    if (v > 0) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(frac.coerceAtLeast(0.08f))
                                .clip(EscShapes.pill)
                                .background(if (hl) c.growth else c.growth.copy(alpha = 0.45f))
                        )
                    }
                }
                Spacer(Modifier.height(EscSpacing.s))
                Text(
                    text = labels.getOrElse(i) { "" },
                    style = EscType.label,
                    color = if (hl) c.ink else c.inkMuted,
                    maxLines = 1
                )
            }
        }
    }
}
