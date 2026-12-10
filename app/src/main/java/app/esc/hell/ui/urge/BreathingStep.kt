package app.esc.hell.ui.urge

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.ui.moments.EscHaptic
import app.esc.hell.ui.moments.MomentBody
import app.esc.hell.ui.moments.escHaptic
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscSwitchRow
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import kotlin.math.PI
import kotlin.math.cos

internal const val BREATH_TOTAL_MS = 60_000L
private const val IN_MS = 4_000L
private const val HOLD_MS = 4_000L
private const val OUT_MS = 6_000L
private const val CYCLE_MS = IN_MS + HOLD_MS + OUT_MS

private enum class BreathPhase(val word: String, val lengthMs: Long) {
    IN("Breathe in", IN_MS),
    HOLD("Hold", HOLD_MS),
    OUT("Breathe out", OUT_MS)
}

private data class BreathMoment(val phase: BreathPhase, val secondsLeftInPhase: Int)

private fun breathAt(elapsedMs: Long): BreathMoment {
    val t = elapsedMs % CYCLE_MS
    val (phase, into) = when {
        t < IN_MS -> BreathPhase.IN to t
        t < IN_MS + HOLD_MS -> BreathPhase.HOLD to t - IN_MS
        else -> BreathPhase.OUT to t - IN_MS - HOLD_MS
    }
    return BreathMoment(phase, ((phase.lengthMs - into + 999) / 1000).toInt())
}

/** Circle size, 0..1: grows on the in-breath, stays full on hold, shrinks on the out-breath. */
private fun breathScale(elapsedMs: Long): Float {
    val t = elapsedMs % CYCLE_MS
    fun ease(x: Float) = (0.5f - 0.5f * cos(PI * x).toFloat())
    return when {
        t < IN_MS -> ease(t / IN_MS.toFloat())
        t < IN_MS + HOLD_MS -> 1f
        else -> 1f - ease((t - IN_MS - HOLD_MS) / OUT_MS.toFloat())
    }
}

/**
 * A one-minute guided breath in 4-4-6 time. The circle follows the breath; with reduced motion it
 * stays still and only the words and count change. The phase word is announced politely, so it
 * works with eyes closed and TalkBack on. Time only runs while the screen is visible.
 *
 * Changing [runKey] starts a fresh minute ("Again"). [onFinished] runs once the minute is up.
 */
@Composable
internal fun BreathingGuide(
    runKey: Int,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = EscTheme.colors
    val view = LocalView.current
    val reduced = EscMotion.reduced
    var haptics by rememberSaveable { mutableStateOf(false) }

    // Frame-driven clock. Text reads it through derived state, the circle in the draw phase only.
    val clock = rememberSaveable(runKey) { mutableLongStateOf(0L) }
    val done by remember(clock) { derivedStateOf { clock.longValue >= BREATH_TOTAL_MS } }
    val finished by rememberUpdatedState(onFinished)
    LaunchedEffect(clock) {
        if (clock.longValue >= BREATH_TOTAL_MS) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (clock.longValue < BREATH_TOTAL_MS) {
            withFrameMillis { t ->
                // Cap each step so a long pause (screen off) doesn't skip ahead.
                clock.longValue = (clock.longValue + (t - last).coerceIn(0L, 100L)).coerceAtMost(BREATH_TOTAL_MS)
                last = t
            }
        }
        if (haptics) view.escHaptic(EscHaptic.CONFIRM)
        finished()
    }

    val moment by remember(clock) { derivedStateOf { breathAt(clock.longValue) } }
    val secondsLeft by remember(clock) { derivedStateOf { ((BREATH_TOTAL_MS - clock.longValue + 999) / 1000).toInt() } }

    LaunchedEffect(moment.phase) {
        if (haptics && !done && clock.longValue > 0L) view.escHaptic(EscHaptic.TICK)
    }

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
            val ring = c.hairline
            val fill = c.surfaceSunken
            val edge = c.ink
            Canvas(Modifier.size(260.dp).clearAndSetSemantics { }) {
                val maxR = size.minDimension / 2f - 2.dp.toPx()
                val minR = maxR * 0.5f
                drawCircle(ring, radius = maxR, style = Stroke(1.dp.toPx()))
                drawCircle(ring, radius = minR, style = Stroke(1.dp.toPx()))
                val k = if (reduced || done) 0.75f else breathScale(clock.longValue)
                val r = minR + (maxR - minR) * k
                drawCircle(fill, radius = r)
                drawCircle(edge, radius = r, style = Stroke(2.dp.toPx()))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (done) "Well done" else moment.phase.word,
                    style = EscType.headline,
                    color = c.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                if (!done) {
                    Spacer(Modifier.height(EscSpacing.xs))
                    Text(
                        "${moment.secondsLeftInPhase}",
                        style = EscType.number,
                        color = c.inkMuted,
                        modifier = Modifier.clearAndSetSemantics { }
                    )
                }
            }
        }
        Spacer(Modifier.height(EscSpacing.l))
        Text(
            if (done) "1 minute done" else formatSecondsLeft(secondsLeft),
            style = EscType.label,
            color = c.inkMuted,
            modifier = Modifier.semantics {
                contentDescription = if (done) "One minute done" else "$secondsLeft seconds left"
            }
        )
        Spacer(Modifier.height(EscSpacing.l))
        if (done) {
            MomentBody("Notice how you feel now. The wave is already lower than it was.", center = true)
        } else {
            MomentBody("In for 4, hold for 4, out for 6. Let the out-breath be slow.", center = true)
            Spacer(Modifier.height(EscSpacing.m))
            EscSwitchRow(
                title = "Vibrate on each change",
                subtitle = "So you can follow with your eyes closed",
                checked = haptics,
                onCheckedChange = { haptics = it }
            )
        }
    }
}

internal fun formatSecondsLeft(seconds: Int): String = "${seconds.coerceAtLeast(0)} s left"
