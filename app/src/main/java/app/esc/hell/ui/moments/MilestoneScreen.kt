package app.esc.hell.ui.moments

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.esc.hell.domain.Milestones
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.GrowthArt
import app.esc.hell.ui.theme.PrimaryButton
import app.esc.hell.ui.theme.SectionLabel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The one-time milestone celebration (S2-6) on the MILESTONE route. [days] is the milestone being
 * celebrated (one of `Milestones.DAYS`, or a yearly one). The shell marks it celebrated
 * (`repo.markMilestoneCelebrated(days)`); this screen only shows it and calls [onDone].
 *
 * The growth art for the new stage sits inside a ring of dots that blooms open once, with a single
 * confirm haptic. With reduced motion the ring is drawn already open.
 */
@Composable
fun MilestoneScreen(
    days: Int,
    onDone: () -> Unit,
    islamic: Boolean = false
) {
    val c = EscTheme.colors
    val view = LocalView.current
    BackHandler(onBack = onDone)

    // One haptic per celebration, not again after rotation.
    var buzzed by rememberSaveable(days) { mutableStateOf(false) }
    LaunchedEffect(days) {
        if (!buzzed) {
            buzzed = true
            view.escHaptic(EscHaptic.CONFIRM)
        }
    }

    val next = Milestones.nextMilestone(days)
    MomentScaffold(
        contentAlignment = Alignment.CenterHorizontally,
        actions = { PrimaryButton("Keep going", onClick = onDone, modifier = Modifier.fillMaxWidth()) }
    ) {
        Spacer(Modifier.height(EscSpacing.xl))
        Box(contentAlignment = Alignment.Center) {
            BloomRing(Modifier.size(260.dp))
            // The text below says what this is; the art stays decorative here.
            GrowthArt(days = days, size = 190.dp, contentDescription = "")
        }
        Spacer(Modifier.height(EscSpacing.xl))
        SectionLabel("Milestone", color = c.growth)
        Spacer(Modifier.height(EscSpacing.s))
        Text(
            "${Milestones.label(days)} clean",
            style = EscType.display,
            color = c.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(Modifier.height(EscSpacing.m))
        MomentBody(if (islamic) "Alhamdulillah. " + milestoneMessage(days) else milestoneMessage(days), center = true)
        Spacer(Modifier.height(EscSpacing.xl))
        if (islamic) {
            Spacer(Modifier.height(EscSpacing.xl))
            app.esc.hell.ui.theme.StarDivider()
            Spacer(Modifier.height(EscSpacing.m))
            app.esc.hell.ui.theme.VerseBlock(app.esc.hell.domain.Faith.STRENGTH[Math.floorMod(days, app.esc.hell.domain.Faith.STRENGTH.size)])
            Spacer(Modifier.height(EscSpacing.l))
        }
        Text(
            "Next: ${Milestones.label(next)}, ${if (next - days == 1) "1 more day" else "${next - days} more days"}.",
            style = EscType.bodySmall,
            color = c.inkMuted,
            textAlign = TextAlign.Center
        )
    }
}

/** A ring of growth-coloured dots that opens outward once. */
@Composable
private fun BloomRing(modifier: Modifier) {
    val c = EscTheme.colors
    val reduced = EscMotion.reduced
    val open = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) {
        if (reduced) open.snapTo(1f) else open.animateTo(1f, tween(1400, delayMillis = 250, easing = EscMotion.emphasizedEasing))
    }
    val dot = c.growth
    val soft = c.growthMuted
    Canvas(modifier) {
        val t = open.value
        val center = Offset(size.width / 2f, size.height / 2f)
        val outer = size.minDimension / 2f
        drawCircle(soft, radius = outer * (0.55f + 0.35f * t), center = center, alpha = 0.55f * t)
        val count = 16
        for (i in 0 until count) {
            val a = 2 * PI * i / count - PI / 2
            val r = outer * (0.6f + 0.36f * t) * (if (i % 2 == 0) 1f else 0.93f)
            val p = Offset(center.x + (r * cos(a)).toFloat(), center.y + (r * sin(a)).toFloat())
            drawCircle(dot, radius = (if (i % 2 == 0) 3.2f else 2.2f) * density, center = p, alpha = t)
        }
    }
}

/** A short, warm line for each milestone. Neutral: it talks about the person, not the habit. */
internal fun milestoneMessage(days: Int): String = when {
    days <= 1 -> "The first day is often the hardest one. You did it."
    days <= 3 -> "Three days in a row. The pull is already a little weaker."
    days <= 7 -> "A full week. A new normal is starting to take root."
    days <= 14 -> "Two weeks. Old routines are losing their grip."
    days <= 30 -> "A whole month. That is real change, and you made it."
    days <= 60 -> "Two months of choosing yourself, one day at a time."
    days <= 90 -> "Ninety days. Your brain has had real time to rewire. You earned this."
    days <= 180 -> "Half a year. This is simply how you live now."
    days < 730 -> "A whole year. Look how far you have grown."
    else -> "${days / 365} years. Steady roots, and still growing."
}
