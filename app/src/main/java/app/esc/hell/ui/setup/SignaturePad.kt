package app.esc.hell.ui.setup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.esc.hell.ui.theme.EscShapes
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType

/** The strokes drawn on a [SignaturePad]. Not saved across process death (only the pledge is). */
@Stable
internal class SignatureState {
    val strokes = mutableStateListOf<List<Offset>>()
    private var inkLength by mutableFloatStateOf(0f)

    val isEmpty: Boolean get() = strokes.isEmpty()

    /** Enough ink to count as a signature, not a stray tap. */
    val isSigned: Boolean get() = inkLength >= MIN_INK_PX

    fun start(at: Offset) {
        strokes.add(listOf(at))
    }

    fun extend(to: Offset) {
        if (strokes.isEmpty()) return
        val last = strokes.last()
        inkLength += (to - last.last()).getDistance()
        strokes[strokes.lastIndex] = last + to
    }

    fun clear() {
        strokes.clear()
        inkLength = 0f
    }

    private companion object {
        const val MIN_INK_PX = 160f
    }
}

@Composable
internal fun rememberSignatureState(): SignatureState = remember { SignatureState() }

/**
 * A pad to sign the pledge with one finger. Touches start drawing at once, so the page does not
 * scroll while signing. Screen-reader users are pointed to the Type option instead.
 */
@Composable
internal fun SignaturePad(state: SignatureState, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    Box(
        modifier
            .height(180.dp)
            .clip(EscShapes.medium)
            .background(c.surfaceSunken)
            .semantics {
                contentDescription = "Signature pad. Draw your signature with one finger, or choose Type to type the pledge."
                stateDescription = if (state.isSigned) "Signed" else "Empty"
            }
            .pointerInput(state) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    state.start(down.position)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        state.extend(change.position)
                        change.consume()
                    }
                }
            }
    ) {
        if (state.isEmpty) {
            Text(
                "Sign here",
                style = EscType.body,
                color = c.inkMuted,
                modifier = Modifier
                    .align(Alignment.Center)
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            // Baseline to sign on.
            val baseY = size.height * 0.74f
            val margin = 20.dp.toPx()
            drawLine(c.hairline, Offset(margin, baseY), Offset(size.width - margin, baseY), strokeWidth = 1.dp.toPx())
            val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            state.strokes.forEach { points ->
                if (points.size == 1) {
                    drawCircle(c.ink, radius = 1.6.dp.toPx(), center = points[0])
                } else {
                    drawPath(smoothPath(points), c.ink, style = stroke)
                }
            }
        }
        Text(
            "×",
            style = EscType.title,
            color = c.inkMuted,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = EscSpacing.l, bottom = 40.dp)
        )
    }
}

/** A path through [points] with quadratic curves between midpoints, so fast strokes look smooth. */
private fun smoothPath(points: List<Offset>): Path = Path().apply {
    moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size) {
        val prev = points[i - 1]
        val cur = points[i]
        val mid = Offset((prev.x + cur.x) / 2f, (prev.y + cur.y) / 2f)
        quadraticTo(prev.x, prev.y, mid.x, mid.y)
    }
    val last = points.last()
    lineTo(last.x, last.y)
}
