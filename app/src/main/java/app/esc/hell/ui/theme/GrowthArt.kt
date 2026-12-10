package app.esc.hell.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The day counts at which the growth art moves to its next stage. */
object GrowthStages {
    val thresholds: List<Int> = listOf(1, 3, 7, 14, 30, 60, 90, 180, 365)

    /** 0 (a seed) to [MAX] (a small tree in bloom). */
    const val MAX = 9

    fun stageFor(days: Int): Int = thresholds.count { days >= it }

    private val names = listOf(
        "a seed", "a first shoot", "a seedling", "a sprout with its first leaves", "a young plant",
        "a plant with a bud", "a plant opening its first flower", "a plant in bloom",
        "a branching plant in bloom", "a small tree in full bloom"
    )

    fun describe(stage: Int): String = names[stage.coerceIn(0, MAX)]
}

/**
 * A line-art plant that grows with clean days: a seed at 0, a first shoot at 1 day, leaves, a bud
 * at 30, a flower at 90, branches at 180 and a small blooming tree at 365. The flower's centre is
 * the ink dot from the esc mark.
 *
 * It unfurls when first shown and sways gently. With reduced motion it is drawn still.
 * [contentDescription] defaults to a plain description of the stage; pass "" to hide it when the
 * surrounding text already says it.
 */
@Composable
fun GrowthArt(
    days: Int,
    modifier: Modifier = Modifier,
    size: Dp = 160.dp,
    contentDescription: String? = null
) {
    val c = EscTheme.colors
    val reduced = EscMotion.reduced
    val stage = GrowthStages.stageFor(days)
    val grow = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(stage, reduced) {
        if (reduced) grow.snapTo(1f) else {
            if (grow.value >= 1f) grow.snapTo(0.55f)
            grow.animateTo(1f, tween(1400, easing = EscMotion.emphasizedEasing))
        }
    }
    val sway: State<Float> = if (reduced) {
        remember { mutableFloatStateOf(0f) }
    } else {
        rememberInfiniteTransition(label = "sway")
            .animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Restart), label = "swayT")
    }
    val description = contentDescription
        ?: "Your plant: ${GrowthStages.describe(stage)}. Stage ${stage + 1} of ${GrowthStages.MAX + 1}."
    val palette = GrowthPalette(
        stem = c.growth, leaf = c.growth, petal = c.growthMuted, center = c.ink,
        backdrop = c.surfaceSunken, ground = c.inkMuted, vein = c.background
    )

    Canvas(
        modifier
            .size(size)
            .then(if (description.isNotEmpty()) Modifier.semantics { this.contentDescription = description } else Modifier)
    ) {
        // Values are read here, in the draw phase, so animation only redraws.
        drawPlant(stage, grow.value, if (reduced) 0f else sin(sway.value) * 1.6f, palette)
    }
}

private data class GrowthPalette(
    val stem: Color, val leaf: Color, val petal: Color, val center: Color,
    val backdrop: Color, val ground: Color, val vein: Color
)

// Per stage: stem height (in % of the canvas), leaves along the stem, side branches.
private val STEM = floatArrayOf(0f, 12f, 19f, 27f, 35f, 42f, 47f, 51f, 54f, 56f)
private val LEAVES = intArrayOf(0, 0, 0, 2, 3, 4, 4, 4, 3, 4)
private val BRANCHES = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 2, 2)

private fun smooth(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

private fun DrawScope.drawPlant(stage: Int, grow: Float, swayDeg: Float, p: GrowthPalette) {
    val u = size.minDimension / 100f
    val groundY = 80f * u
    val base = Offset(size.width / 2f, groundY)

    // Backdrop disc and ground.
    drawCircle(p.backdrop, radius = 40f * u, center = Offset(base.x, 50f * u))
    drawLine(p.ground.copy(alpha = 0.55f), Offset(base.x - 22f * u, groundY), Offset(base.x + 22f * u, groundY), 1.6f * u, StrokeCap.Round)
    drawLine(p.ground.copy(alpha = 0.3f), Offset(base.x - 12f * u, groundY + 4f * u), Offset(base.x + 9f * u, groundY + 4f * u), 1.2f * u, StrokeCap.Round)

    if (stage == 0) {
        // The esc mark lying on the soil: a broken loop, and the dot that rolled out of its gap.
        val r = 11f * u
        val loopCenter = Offset(base.x - 5f * u, groundY - r - 2.4f * u)
        drawArc(
            p.ground.copy(alpha = 0.7f * grow), startAngle = 75f, sweepAngle = 300f, useCenter = false,
            topLeft = Offset(loopCenter.x - r, loopCenter.y - r), size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
            style = Stroke(1.8f * u, cap = StrokeCap.Round)
        )
        drawCircle(p.center, radius = 3.2f * u, center = Offset(base.x + 9f * u + 4f * u * grow, groundY - 3.4f * u))
        return
    }

    val stemW = (1.4f + stage * 0.22f) * u
    val height = STEM[stage] * u * smooth(grow / 0.7f)
    rotate(swayDeg, pivot = base) {
        // Stem: a gentle S-curve.
        val top = Offset(base.x + 1.5f * u, base.y - height)
        val stem = Path().apply {
            moveTo(base.x, base.y)
            cubicTo(base.x - 3f * u, base.y - height * 0.35f, base.x + 4f * u, base.y - height * 0.7f, top.x, top.y)
        }
        drawPath(stem, p.stem, style = Stroke(stemW, cap = StrokeCap.Round))
        fun stemAt(t: Float): Offset {
            // Point on the cubic above.
            val mt = 1 - t
            val x = mt * mt * mt * base.x + 3 * mt * mt * t * (base.x - 3f * u) + 3 * mt * t * t * (base.x + 4f * u) + t * t * t * top.x
            val y = mt * mt * mt * base.y + 3 * mt * mt * t * (base.y - height * 0.35f) + 3 * mt * t * t * (base.y - height * 0.7f) + t * t * t * top.y
            return Offset(x, y)
        }

        // Side branches (180+ days).
        val branches = BRANCHES[stage]
        for (b in 0 until branches) {
            val t = 0.42f + 0.16f * (b / 2)
            val side = if (b % 2 == 0) -1f else 1f
            val appear = smooth((grow - 0.45f - 0.08f * b) / 0.35f)
            if (appear <= 0f) continue
            val from = stemAt(t)
            val len = (16f - 3f * (b / 2)) * u * appear
            val ang = (-90f + side * (42f - 6f * (b / 2))) * (PI / 180f).toFloat()
            val tip = Offset(from.x + cos(ang) * len, from.y + sin(ang) * len)
            drawLine(p.stem, from, tip, stemW * 0.75f, StrokeCap.Round)
            drawLeaf(Offset((from.x + tip.x) / 2, (from.y + tip.y) / 2), -90f + side * 85f, 7f * u * appear, p)
            if (stage >= 9) drawBloom(tip, 3.4f * u * appear, p) else drawLeaf(tip, -90f + side * 30f, 6f * u * appear, p)
        }

        // Leaves along the stem, alternating sides, smaller toward the top.
        val leaves = LEAVES[stage]
        for (k in 0 until leaves) {
            val t = 0.28f + 0.5f * (k + 0.5f) / leaves
            val appear = smooth((grow - 0.25f - 0.1f * k) / 0.4f)
            if (appear <= 0f) continue
            val side = if (k % 2 == 0) -1f else 1f
            val len = (12f - k * 1.1f + stage * 0.35f) * u * appear
            drawLeaf(stemAt(t), -90f + side * 58f, len, p)
        }

        // The crown: seed leaves while young, then a bud, then a flower.
        val crown = smooth((grow - 0.55f) / 0.45f)
        when {
            stage <= 4 -> {
                val len = (5f + stage * 1.6f) * u * smooth(grow / 0.8f)
                drawLeaf(top, -90f - 48f, len, p)
                drawLeaf(top, -90f + 48f, len, p)
            }
            stage == 5 -> drawBud(top, 4.4f * u * crown, p)
            stage == 6 -> drawBloom(top, 4.4f * u * crown, p, open = 0.4f)
            else -> drawBloom(top, (5.2f + (stage - 7) * 0.4f) * u * crown, p)
        }
    }
}

/** A leaf from [at] pointing at [angleDeg] (0 = right, -90 = up), [len] long, with a vein. */
private fun DrawScope.drawLeaf(at: Offset, angleDeg: Float, len: Float, p: GrowthPalette) {
    if (len <= 0.5f) return
    rotate(angleDeg + 90f, pivot = at) {
        // Drawn pointing up from [at], then rotated into place.
        val w = len * 0.42f
        val leaf = Path().apply {
            moveTo(at.x, at.y)
            quadraticTo(at.x - w, at.y - len * 0.45f, at.x, at.y - len)
            quadraticTo(at.x + w, at.y - len * 0.45f, at.x, at.y)
            close()
        }
        drawPath(leaf, p.leaf)
        drawLine(p.vein.copy(alpha = 0.55f), Offset(at.x, at.y - len * 0.12f), Offset(at.x, at.y - len * 0.78f), len * 0.06f, StrokeCap.Round)
    }
}

private fun DrawScope.drawBud(at: Offset, r: Float, p: GrowthPalette) {
    if (r <= 0.5f) return
    val bud = Path().apply {
        moveTo(at.x, at.y + r * 0.3f)
        cubicTo(at.x - r * 1.1f, at.y - r * 0.2f, at.x - r * 0.4f, at.y - r * 1.5f, at.x, at.y - r * 2f)
        cubicTo(at.x + r * 0.4f, at.y - r * 1.5f, at.x + r * 1.1f, at.y - r * 0.2f, at.x, at.y + r * 0.3f)
        close()
    }
    drawPath(bud, p.petal)
    drawPath(bud, p.stem, style = Stroke(r * 0.22f))
}

/** Five pointed petals around the ink dot. [open] < 1 draws them shorter and closer, half opened. */
private fun DrawScope.drawBloom(at: Offset, r: Float, p: GrowthPalette, open: Float = 1f) {
    if (r <= 0.5f) return
    val len = r * (1.1f + 0.5f * open)
    for (i in 0 until 5) {
        val angle = -90f + i * 72f
        rotate(angle + 90f, pivot = at) {
            val w = len * (0.34f + 0.12f * open)
            val petal = Path().apply {
                moveTo(at.x, at.y)
                cubicTo(at.x - w, at.y - len * 0.3f, at.x - w * 0.8f, at.y - len * 0.85f, at.x, at.y - len)
                cubicTo(at.x + w * 0.8f, at.y - len * 0.85f, at.x + w, at.y - len * 0.3f, at.x, at.y)
                close()
            }
            drawPath(petal, p.petal)
            drawPath(petal, p.stem, style = Stroke(r * 0.1f))
        }
    }
    drawCircle(p.vein, radius = r * 0.5f, center = at)
    drawCircle(p.center, radius = r * 0.38f, center = at)
}
