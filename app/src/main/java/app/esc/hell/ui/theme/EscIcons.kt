package app.esc.hell.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Thin-stroke monochrome icon set (24dp grid). Icons are tinted by [androidx.compose.material3.Icon],
 * so the black here is only a mask. Some icons add a small filled dot: the "escaping dot" of the
 * esc mark.
 */
object EscIcons {

    private fun icon(
        name: String,
        dots: List<Triple<Float, Float, Float>> = emptyList(),
        block: PathBuilder.() -> Unit
    ): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = block
            )
            dots.forEach { (cx, cy, r) ->
                path(fill = SolidColor(Color.Black)) { circle(cx, cy, r) }
            }
        }.build()

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcToRelative(r, r, 0f, true, true, 2 * r, 0f)
        arcToRelative(r, r, 0f, true, true, -2 * r, 0f)
        close()
    }

    private fun PathBuilder.roundRect(l: Float, t: Float, r: Float, b: Float, rad: Float) {
        moveTo(l + rad, t)
        lineTo(r - rad, t)
        arcToRelative(rad, rad, 0f, false, true, rad, rad)
        lineTo(r, b - rad)
        arcToRelative(rad, rad, 0f, false, true, -rad, rad)
        lineTo(l + rad, b)
        arcToRelative(rad, rad, 0f, false, true, -rad, -rad)
        lineTo(l, t + rad)
        arcToRelative(rad, rad, 0f, false, true, rad, -rad)
        close()
    }

    /** An eight-pointed star (khatam), for remembrance of Allah. */
    val Star = icon("star", dots = listOf(Triple(12f, 12f, 1.6f))) {
        moveTo(12.00f, 2.50f)
        lineTo(14.45f, 6.09f)
        lineTo(18.72f, 5.28f)
        lineTo(17.91f, 9.55f)
        lineTo(21.50f, 12.00f)
        lineTo(17.91f, 14.45f)
        lineTo(18.72f, 18.72f)
        lineTo(14.45f, 17.91f)
        lineTo(12.00f, 21.50f)
        lineTo(9.55f, 17.91f)
        lineTo(5.28f, 18.72f)
        lineTo(6.09f, 14.45f)
        lineTo(2.50f, 12.00f)
        lineTo(6.09f, 9.55f)
        lineTo(5.28f, 5.28f)
        lineTo(9.55f, 6.09f)
        close()
    }

    /** The esc mark: a broken loop with a dot that slipped out through the gap. */
    val Mark = icon("mark", dots = listOf(Triple(18.15f, 5.1f, 2.0f))) {
        // Same geometry as the launcher icon, scaled to 24: the gap sits at the upper right.
        moveTo(11.68f, 6.03f)
        arcTo(7.0f, 7.0f, 0f, true, false, 17.81f, 11.39f)
    }

    val Insights = icon("insights") {
        moveTo(5f, 20f); lineTo(5f, 13f)
        moveTo(10f, 20f); lineTo(10f, 6f)
        moveTo(15f, 20f); lineTo(15f, 10f)
        moveTo(20f, 20f); lineTo(20f, 4f)
    }

    val Settings = icon("settings") {
        moveTo(4f, 7f); lineTo(20f, 7f)
        moveTo(4f, 17f); lineTo(20f, 17f)
        circle(9f, 7f, 2.3f)
        circle(15f, 17f, 2.3f)
    }

    val Lock = icon("lock") {
        roundRect(5f, 10.5f, 19f, 20.5f, 2.5f)
        moveTo(8f, 10.5f); lineTo(8f, 7.5f)
        arcToRelative(4f, 4f, 0f, false, true, 8f, 0f)
        lineTo(16f, 10.5f)
    }

    val Shield = icon("shield") {
        moveTo(12f, 3f); lineTo(19.5f, 6f); lineTo(19.5f, 11.5f)
        curveTo(19.5f, 16f, 16.2f, 19.4f, 12f, 21f)
        curveTo(7.8f, 19.4f, 4.5f, 16f, 4.5f, 11.5f)
        lineTo(4.5f, 6f); close()
    }

    val ShieldCheck = icon("shield_check") {
        moveTo(12f, 3f); lineTo(19.5f, 6f); lineTo(19.5f, 11.5f)
        curveTo(19.5f, 16f, 16.2f, 19.4f, 12f, 21f)
        curveTo(7.8f, 19.4f, 4.5f, 16f, 4.5f, 11.5f)
        lineTo(4.5f, 6f); close()
        moveTo(8.8f, 12f); lineTo(11.1f, 14.3f); lineTo(15.4f, 9.6f)
    }

    val Check = icon("check") { moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f) }
    val Close = icon("close") { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) }
    val Back = icon("back") { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) }
    val ChevronRight = icon("chevron") { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) }
    val ChevronDown = icon("chevron_down") { moveTo(5f, 9f); lineTo(12f, 16f); lineTo(19f, 9f) }
    val Plus = icon("plus") { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) }

    val Warning = icon("warning") {
        moveTo(12f, 3.5f); lineTo(21f, 20f); lineTo(3f, 20f); close()
        moveTo(12f, 10f); lineTo(12f, 14f)
        moveTo(12f, 17f); lineTo(12f, 17.2f)
    }

    /** Circle with an exclamation mark: "needs attention". */
    val Attention = icon("attention") {
        circle(12f, 12f, 8.5f)
        moveTo(12f, 7.6f); lineTo(12f, 12.6f)
        moveTo(12f, 16f); lineTo(12f, 16.2f)
    }

    /** Circle with an i: information. */
    val Info = icon("info") {
        circle(12f, 12f, 8.5f)
        moveTo(12f, 11f); lineTo(12f, 16.2f)
        moveTo(12f, 7.8f); lineTo(12f, 8f)
    }

    /** Dashed circle: optional, not set up. */
    val Optional = icon("optional") {
        val r = 8.5f
        for (i in 0 until 8) {
            val a0 = Math.toRadians(i * 45.0 + 8.0)
            val a1 = Math.toRadians(i * 45.0 + 32.0)
            moveTo(12f + r * kotlin.math.cos(a0).toFloat(), 12f + r * kotlin.math.sin(a0).toFloat())
            lineTo(12f + r * kotlin.math.cos(a1).toFloat(), 12f + r * kotlin.math.sin(a1).toFloat())
        }
    }

    val Home = icon("home") {
        moveTo(4.5f, 10.5f); lineTo(12f, 4f); lineTo(19.5f, 10.5f)
        moveTo(6.5f, 9f); lineTo(6.5f, 19.5f); lineTo(17.5f, 19.5f); lineTo(17.5f, 9f)
        moveTo(10f, 19.5f); lineTo(10f, 14.5f); lineTo(14f, 14.5f); lineTo(14f, 19.5f)
    }

    /** A sprout: two leaves on a short stem. Used for growth and milestones. */
    val Sprout = icon("sprout") {
        moveTo(12f, 20.5f); lineTo(12f, 11f)
        moveTo(12f, 13f)
        curveTo(12f, 9f, 9.5f, 6.5f, 5f, 6.5f)
        curveTo(5f, 10.5f, 7.5f, 13f, 12f, 13f)
        moveTo(12f, 11f)
        curveTo(12f, 7f, 14.5f, 4.5f, 19f, 4.5f)
        curveTo(19f, 8.5f, 16.5f, 11f, 12f, 11f)
        moveTo(8f, 20.5f); lineTo(16f, 20.5f)
    }

    val Calendar = icon("calendar") {
        roundRect(4f, 5.5f, 20f, 20f, 2.5f)
        moveTo(4f, 10f); lineTo(20f, 10f)
        moveTo(8.5f, 3.5f); lineTo(8.5f, 7f)
        moveTo(15.5f, 3.5f); lineTo(15.5f, 7f)
    }

    val Timer = icon("timer") {
        circle(12f, 13.5f, 7f)
        moveTo(12f, 13.5f); lineTo(12f, 10f)
        moveTo(10f, 3.5f); lineTo(14f, 3.5f)
        moveTo(12f, 3.5f); lineTo(12f, 6.5f)
    }

    /** Three soft lines: breathing, wind. */
    val Breath = icon("breath") {
        moveTo(3.5f, 9f); lineTo(14f, 9f)
        curveTo(17.5f, 9f, 17.5f, 4.5f, 14.5f, 4.5f)
        moveTo(3.5f, 13f); lineTo(18f, 13f)
        curveTo(21.5f, 13f, 21.5f, 18f, 18f, 18f)
        moveTo(3.5f, 17f); lineTo(10f, 17f)
    }

    val Phone = icon("phone") {
        moveTo(6.5f, 3.5f); lineTo(9.5f, 3.5f); lineTo(11f, 8f); lineTo(8.8f, 9.5f)
        curveTo(9.8f, 11.8f, 12.2f, 14.2f, 14.5f, 15.2f)
        lineTo(16f, 13f); lineTo(20.5f, 14.5f); lineTo(20.5f, 17.5f)
        curveTo(20.5f, 19.2f, 19.2f, 20.5f, 17.5f, 20.5f)
        curveTo(10f, 20f, 4f, 14f, 3.5f, 6.5f)
        curveTo(3.5f, 4.8f, 4.8f, 3.5f, 6.5f, 3.5f)
        close()
    }

    val Copy = icon("copy") {
        roundRect(8.5f, 8.5f, 20f, 20f, 2.2f)
        moveTo(15.5f, 8.5f); lineTo(15.5f, 6f)
        arcToRelative(2f, 2f, 0f, false, false, -2f, -2f)
        lineTo(6f, 4f)
        arcToRelative(2f, 2f, 0f, false, false, -2f, 2f)
        lineTo(4f, 13.5f)
        arcToRelative(2f, 2f, 0f, false, false, 2f, 2f)
        lineTo(8.5f, 15.5f)
    }

    val Share = icon("share") {
        moveTo(12f, 15f); lineTo(12f, 3.5f)
        moveTo(8f, 7.5f); lineTo(12f, 3.5f); lineTo(16f, 7.5f)
        moveTo(8.5f, 11f); lineTo(6.5f, 11f); lineTo(6.5f, 20.5f); lineTo(17.5f, 20.5f); lineTo(17.5f, 11f); lineTo(15.5f, 11f)
    }

    val Bell = icon("bell") {
        moveTo(6f, 16.5f); lineTo(6f, 11f)
        arcToRelative(6f, 6f, 0f, false, true, 12f, 0f)
        lineTo(18f, 16.5f); lineTo(19.5f, 18f); lineTo(4.5f, 18f); close()
        moveTo(10f, 20.5f); lineTo(14f, 20.5f)
    }

    val Pen = icon("pen") {
        moveTo(4f, 20f); lineTo(5f, 15.5f); lineTo(15.5f, 5f); lineTo(19f, 8.5f); lineTo(8.5f, 19f); close()
        moveTo(13f, 7.5f); lineTo(16.5f, 11f)
    }

    /** Hand held up: stop. Used for the hard-stop entry. */
    val Stop = icon("stop") {
        moveTo(8.5f, 3f); lineTo(15.5f, 3f); lineTo(21f, 8.5f); lineTo(21f, 15.5f)
        lineTo(15.5f, 21f); lineTo(8.5f, 21f); lineTo(3f, 15.5f); lineTo(3f, 8.5f); close()
        moveTo(8.5f, 12f); lineTo(15.5f, 12f)
    }

    val Heart = icon("heart") {
        moveTo(12f, 19.5f)
        curveTo(5f, 15f, 3.5f, 11.5f, 3.5f, 8.8f)
        curveTo(3.5f, 6.2f, 5.5f, 4.5f, 7.8f, 4.5f)
        curveTo(9.6f, 4.5f, 11f, 5.5f, 12f, 7f)
        curveTo(13f, 5.5f, 14.4f, 4.5f, 16.2f, 4.5f)
        curveTo(18.5f, 4.5f, 20.5f, 6.2f, 20.5f, 8.8f)
        curveTo(20.5f, 11.5f, 19f, 15f, 12f, 19.5f)
        close()
    }

    val External = icon("external") {
        moveTo(13.5f, 4f); lineTo(20f, 4f); lineTo(20f, 10.5f)
        moveTo(20f, 4f); lineTo(11f, 13f)
        moveTo(17.5f, 14f); lineTo(17.5f, 19.5f); lineTo(4.5f, 19.5f); lineTo(4.5f, 6.5f); lineTo(10f, 6.5f)
    }
}
